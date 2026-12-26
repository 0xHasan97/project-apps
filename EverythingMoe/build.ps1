# Builds the EverythingMoe APK without Gradle, using only the Android SDK build tools.
#
#   AndroidManifest.xml + src/ + res/ + assets/
#     -> javac -> d8 -> aapt2 compile/link -> classes.dex -> zipalign -> apksigner
#
# Two builds from one source, installable side by side:
#   lite (default)  EverythingMoe Lite, com.everythingmoe.lite,  ~7 MB, Media3 + WARP VPN
#   full            EverythingMoe,      com.everythingmoe.app,   ~38 MB, also FFmpeg
# Flavour-specific sources live in src/com/everythingmoe/app/lite and .../full and
# supply the same class names (Sounds; full also has FFmpegScreen and Packed), so both
# are built the same way.
# full needs the FFmpegKit AAR at ffmpeg-android/ffmpeg-kit-full-8.1.7.aar.
#
# Usage (PowerShell):
#   ./build.ps1
#   ./build.ps1 -AppFlavor full
#   ./build.ps1 -VersionName 1.4 -VersionCode 5

param(
    [string]$ProjectDir = $PSScriptRoot,
    [string]$OutDir = (Join-Path $PSScriptRoot "build"),
    [ValidateSet("lite", "full")]
    [string]$AppFlavor = "lite",
    [string]$VersionName = "",
    [string]$VersionCode = "",
    [string]$OutputApk = "",
    [string]$Keystore = "",
    [string]$KeyAlias = "everythingmoe",
    [string]$StorePass = "",
    [string]$KeyPass = "",
    # One APK per native ABI instead of one universal APK (lite has arm64-v8a and
    # armeabi-v7a; full has arm64-v8a only). Names get the ABI before .apk.
    [switch]$SplitAbi,
    # Also write an Android App Bundle (.aab) next to the APK, for Google Play.
    [switch]$AppBundle
)

$ErrorActionPreference = "Stop"

# Fail early on a bad manifest, pin, script, keystore leak or mixed-content regression.
& (Join-Path $PSScriptRoot "check.ps1") -ProjectDir $PSScriptRoot
if ($LASTEXITCODE -ne 0) { throw "Project checks failed" }

if ([string]::IsNullOrWhiteSpace($Keystore)) {
    $Keystore = $env:EVERYTHINGMOE_KEYSTORE
}
if ([string]::IsNullOrWhiteSpace($Keystore)) {
    $Keystore = Join-Path $PSScriptRoot "keystore/everythingmoe.jks"
}
if ([string]::IsNullOrWhiteSpace($StorePass)) { $StorePass = $env:EVERYTHINGMOE_STORE_PASS }
if ([string]::IsNullOrWhiteSpace($KeyPass)) { $KeyPass = $env:EVERYTHINGMOE_KEY_PASS }
if ([string]::IsNullOrWhiteSpace($StorePass) -or [string]::IsNullOrWhiteSpace($KeyPass)) {
    if ($env:GITHUB_ACTIONS -eq "true" -and -not (Test-Path $Keystore)) {
        # Hosted CI without signing secrets: throwaway key for compile checks only.
        $Keystore = Join-Path ([System.IO.Path]::GetTempPath()) "everythingmoe-ci.jks"
        $ciPass = [Guid]::NewGuid().ToString("N")
        $keytool = Join-Path $env:JAVA_HOME "bin/keytool.exe"
        if (-not (Test-Path $keytool)) { $keytool = "keytool" }
        & $keytool -genkeypair -keystore $Keystore -alias $KeyAlias -keyalg RSA `
            -keysize 2048 -validity 30 -storepass $ciPass -keypass $ciPass `
            -dname "CN=CI" -noprompt | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "keytool failed while preparing the CI signing key" }
        $StorePass = $ciPass
        $KeyPass = $ciPass
    } else {
        throw "Signing passwords are required. Set EVERYTHINGMOE_STORE_PASS and EVERYTHINGMOE_KEY_PASS (or pass -StorePass/-KeyPass)."
    }
}
if (-not (Test-Path $Keystore)) {
    throw "Signing keystore not found: $Keystore. Set EVERYTHINGMOE_KEYSTORE or pass -Keystore."
}
Add-Type -AssemblyName System.IO.Compression.FileSystem

# Runs a native tool without letting its stderr notes abort the script.
function Invoke-Tool {
    param([string]$FilePath, [string[]]$Arguments)
    $saved = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    $output = & $FilePath @Arguments 2>&1
    $code = $LASTEXITCODE
    $ErrorActionPreference = $saved
    if ($code -ne 0) {
        $output | ForEach-Object { Write-Host $_ }
        throw "$FilePath exited with code $code"
    }
    return $output
}

# aapt2 on Windows writes nested asset paths with backslashes; Android's AssetManager wants
# forward slashes (PdfBox looks up its font resources by such a path), so rewrite them.
function Repair-ApkAssetNames([string]$ApkPath) {
    $tmp = "$ApkPath.assetsfix"
    if (Test-Path $tmp) { Remove-Item -Force $tmp }
    $src = [System.IO.Compression.ZipFile]::OpenRead($ApkPath)
    $dstStream = [System.IO.File]::Open($tmp, [System.IO.FileMode]::Create)
    $dst = New-Object System.IO.Compression.ZipArchive($dstStream, [System.IO.Compression.ZipArchiveMode]::Create)
    $fixed = 0
    try {
        foreach ($entry in $src.Entries) {
            $name = $entry.FullName.Replace('\', '/')
            if ($name -ne $entry.FullName) { $fixed++ }
            $copy = $dst.CreateEntry($name, [System.IO.Compression.CompressionLevel]::Optimal)
            $copy.LastWriteTime = $entry.LastWriteTime
            $in = $entry.Open()
            $out = $copy.Open()
            try {
                $in.CopyTo($out)
            } finally {
                $in.Dispose()
                $out.Dispose()
            }
        }
    } finally {
        $src.Dispose()
        $dst.Dispose()
        $dstStream.Dispose()
    }
    Move-Item -Force $tmp $ApkPath
    if ($fixed -gt 0) { Write-Host "    fixed $fixed nested asset path(s)" }
}

if (-not ("BuildZip" -as [type])) {
    $code = @"
using System;
using System.IO;
using System.IO.Compression;
using System.Collections.Generic;
using System.Reflection;
using System.Text;

public static class BuildZip
{
    // Rewrites the linked package as itself plus the .so files of nativeDir, given as
    // <nativeDir>/lib/<abi>/lib*.so. Every entry of the linked package is carried over
    // byte for byte (aapt2 already decided how each is compressed); the libraries are
    // added stored, because Android refuses to map a compressed .so.
    public static void PackNative(string from, string to, string[] libs, string nativeDir)
    {
        if (File.Exists(to)) { File.Delete(to); }
        byte[] archive = File.ReadAllBytes(from);
        int count = BitConverter.ToUInt16(archive, archive.Length - 12);
        int directorySize = (int)BitConverter.ToUInt32(archive, archive.Length - 10);
        int directoryStart = (int)BitConverter.ToUInt32(archive, archive.Length - 6);
        List<byte[]> records = new List<byte[]>();
        FileStream output = new FileStream(to, FileMode.Create, FileAccess.Write);
        try
        {
            int at = directoryStart;
            for (int i = 0; i < count; i++)
            {
                int start = at;
                int nameLength = archive[at + 28] | (archive[at + 29] << 8);
                int extraLength = archive[at + 30] | (archive[at + 31] << 8);
                int commentLength = archive[at + 32] | (archive[at + 33] << 8);
                byte[] record = new byte[46 + nameLength + extraLength + commentLength];
                Array.Copy(archive, at, record, 0, record.Length);
                records.Add(record);
                at += record.Length;
            }
            // Every local header together with its data, in central directory order.
            List<KeyValuePair<int, byte[]>> blocks = new List<KeyValuePair<int, byte[]>>();
            foreach (byte[] record in records)
            {
                int offset = (int)BitConverter.ToUInt32(record, 42);
                int nameLength = archive[offset + 26] | (archive[offset + 27] << 8);
                int extraLength = archive[offset + 28] | (archive[offset + 29] << 8);
                int compressed = (int)BitConverter.ToUInt32(record, 20);
                byte[] block = new byte[30 + nameLength + extraLength + compressed];
                Array.Copy(archive, offset, block, 0, block.Length);
                blocks.Add(new KeyValuePair<int, byte[]>(offset, block));
            }
            // Write in the archive's own order and note where each one landed.
            blocks.Sort((a, b) => a.Key.CompareTo(b.Key));
            Dictionary<int, int> moved = new Dictionary<int, int>();
            foreach (KeyValuePair<int, byte[]> block in blocks)
            {
                moved[block.Key] = (int)output.Position;
                output.Write(block.Value, 0, block.Value.Length);
            }
            // The central directory points at the new positions.
            foreach (byte[] record in records)
            {
                int was = (int)BitConverter.ToUInt32(record, 42);
                byte[] now = BitConverter.GetBytes(moved[was]);
                Array.Copy(now, 0, record, 42, 4);
            }
            DateTime now2 = DateTime.Now;
            foreach (string so in libs)
            {
                string dir = Path.GetDirectoryName(so);
                string abi = dir == null ? "arm64-v8a" : Path.GetFileName(dir);
                string name = "lib/" + abi + "/" + Path.GetFileName(so);
                byte[] data = File.ReadAllBytes(so);
                records.Add(WriteEntryStored(output, name, data, now2));
            }
            long startDirectory = output.Position;
            foreach (byte[] record in records) { output.Write(record, 0, record.Length); }
            long sizeDirectory = output.Position - startDirectory;
            WriteInt(output, 0x06054b50);
            WriteShort(output, 0); WriteShort(output, 0);
            WriteShort(output, (short)records.Count); WriteShort(output, (short)records.Count);
            WriteInt(output, (int)sizeDirectory);
            WriteInt(output, (int)startDirectory);
            WriteShort(output, 0);
        }
        finally
        {
            output.Dispose();
        }
    }
    // A stored entry (method 0) with its sizes in a data descriptor after the data,
    // which is the layout the Android signing tool accepts. zipalign cannot place such
    // data on an aligned offset, so callers skip zipalign when this is used.
    private static byte[] WriteEntryStored(Stream output, string name, byte[] data, DateTime when)
    {
        byte[] bytes = Encoding.UTF8.GetBytes(name);
        uint crc = Crc32(data);
        uint time = DosTime(when);
        long offset = output.Position;
        WriteInt(output, 0x04034b50);
        WriteShort(output, 20);
        WriteShort(output, 0x0808);
        WriteShort(output, 0);
        WriteInt(output, (int)time);
        WriteInt(output, 0);
        WriteInt(output, 0);
        WriteInt(output, 0);
        WriteShort(output, (short)bytes.Length);
        WriteShort(output, 0);
        output.Write(bytes, 0, bytes.Length);
        output.Write(data, 0, data.Length);
        WriteInt(output, 0x08074b50);
        WriteInt(output, (int)crc);
        WriteInt(output, data.Length);
        WriteInt(output, data.Length);

        MemoryStream record = new MemoryStream();
        WriteInt(record, 0x02014b50);
        WriteShort(record, 20); WriteShort(record, 20);
        WriteShort(record, 0x0808);
        WriteShort(record, 0);
        WriteInt(record, (int)time);
        WriteInt(record, (int)crc);
        WriteInt(record, data.Length);
        WriteInt(record, data.Length);
        WriteShort(record, (short)bytes.Length);
        WriteShort(record, 0); WriteShort(record, 0);
        WriteShort(record, 0); WriteShort(record, 0);
        WriteInt(record, 0);
        WriteInt(record, (int)offset);
        record.Write(bytes, 0, bytes.Length);
        return record.ToArray();
    }
    private static uint DosTime(DateTime when)
    {
        if (when.Year < 1980) { when = new DateTime(1980, 1, 1); }
        uint time = (uint)(when.Hour << 11 | when.Minute << 5 | when.Second / 2);
        uint date = (uint)((when.Year - 1980) << 9 | when.Month << 5 | when.Day);
        return time << 16 | date;
    }

    private static uint Crc32(byte[] data)
    {
        uint crc = 0xFFFFFFFF;
        foreach (byte b in data)
        {
            crc ^= b;
            for (int k = 0; k < 8; k++)
            {
                crc = (crc & 1) != 0 ? (crc >> 1) ^ 0xEDB88320 : crc >> 1;
            }
        }
        return ~crc;
    }

    private static void WriteShort(Stream output, short value)
    {
        output.WriteByte((byte)(value & 0xFF));
        output.WriteByte((byte)((value >> 8) & 0xFF));
    }

    private static void WriteInt(Stream output, int value)
    {
        output.WriteByte((byte)(value & 0xFF));
        output.WriteByte((byte)((value >> 8) & 0xFF));
        output.WriteByte((byte)((value >> 16) & 0xFF));
        output.WriteByte((byte)((value >> 24) & 0xFF));
    }
}
"@
    Add-Type -ReferencedAssemblies System.IO.Compression, System.IO.Compression.FileSystem, System.Collections -TypeDefinition $code
}

if (-not $env:ANDROID_HOME) {
    if (Test-Path "C:\tools\androidbuild\sdk") { $env:ANDROID_HOME = "C:\tools\androidbuild\sdk" }
}
if (-not $env:ANDROID_HOME) { throw "Set ANDROID_HOME to your Android SDK root." }

$sdkRoot = $env:ANDROID_HOME
$buildTools = Join-Path $sdkRoot "build-tools/36.0.0"
$androidJar = Join-Path $sdkRoot "platforms/android-36/android.jar"
if (-not (Test-Path $buildTools)) { throw "Missing build-tools 36.0.0 in $sdkRoot" }
if (-not (Test-Path $androidJar)) { throw "Missing platforms/android-36 in $sdkRoot" }

if (-not $env:JAVA_HOME) {
    $candidate = Get-ChildItem "C:\tools\androidbuild\jdk" -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($candidate) { $env:JAVA_HOME = $candidate.FullName }
}
if (-not $env:JAVA_HOME) { throw "Set JAVA_HOME to a JDK 17 install." }

$javac = Join-Path $env:JAVA_HOME "bin/javac.exe"
$jar = Join-Path $env:JAVA_HOME "bin/jar.exe"
$d8 = if (Test-Path (Join-Path $buildTools "d8.bat")) { Join-Path $buildTools "d8.bat" } else { Join-Path $buildTools "d8" }
$aapt2 = Join-Path $buildTools "aapt2.exe"
$zipalign = Join-Path $buildTools "zipalign.exe"
$apksigner = Join-Path $buildTools "apksigner.bat"
$env:PATH = (Join-Path $env:JAVA_HOME "bin") + ";" + $buildTools + ";" + $env:PATH

$classesDir = Join-Path $OutDir "classes"
$resZip = Join-Path $OutDir "res.zip"
$baseApk = Join-Path $OutDir "base.apk"
$alignedApk = Join-Path $OutDir "aligned.apk"
$dexFile = Join-Path $OutDir "classes.dex"

# Version defaults come from the manifest so the APK can never drift from it.
$manifestPath = Join-Path $ProjectDir "AndroidManifest.xml"
if (-not $VersionCode -or -not $VersionName) {
    $manifestText = Get-Content $manifestPath -Raw
    if (-not $VersionCode) {
        $VersionCode = [regex]::Match($manifestText, 'android:versionCode="(\d+)"').Groups[1].Value
    }
    if (-not $VersionName) {
        $VersionName = [regex]::Match($manifestText, 'android:versionName="([^"]+)"').Groups[1].Value
    }
}
if (-not $VersionCode -or -not $VersionName) { throw "versionCode/versionName missing from $manifestPath" }

# Two packages from one source. Lite is EverythingMoe Lite (com.everythingmoe.lite) with
# the Media3 player only; full is EverythingMoe (com.everythingmoe.app) and also carries
# FFmpegKit inside the package, so the two install side by side. Both keep the same
# version. The flavour is decided here rather than by the manifest text, so a wrong
# package name or a leftover download route cannot slip into a build.
$ENHANCED = $AppFlavor -eq "full"
$PACKAGE = if ($ENHANCED) { "com.everythingmoe.app" } else { "com.everythingmoe.lite" }
$APP_LABEL = if ($ENHANCED) { "EverythingMoe" } else { "EverythingMoe Lite" }
$FLAVOR_ASSETS = if ($ENHANCED) { "app" } else { "lite" }
# The flavour folder (src/lite or src/full) supplies this build's answer for the names
# shared code calls; nothing is excluded by name.
$BUNDLED_AAR = Join-Path $ProjectDir "ffmpeg-android/ffmpeg-kit-full-8.1.7.aar"
$WIREGUARD_AAR = Join-Path $ProjectDir "libs/tunnel-1.0.20230706.aar"
$BUNDLED_ABI = "arm64-v8a"
if ($ENHANCED -and -not (Test-Path $BUNDLED_AAR)) {
    throw "$AppFlavor needs $BUNDLED_AAR"
}
if (-not (Test-Path $WIREGUARD_AAR)) {
    Write-Host "Libraries missing; fetching pinned artifacts"
    & (Join-Path $PSScriptRoot "fetch-libs.ps1") -ProjectDir $PSScriptRoot
}
if (-not (Test-Path $WIREGUARD_AAR)) {
    throw "$AppFlavor needs $WIREGUARD_AAR (run fetch-libs.ps1)"
}
$archiveJars = @("junrar-8.1.2.jar", "slf4j-api-2.0.17.jar", "slf4j-nop-2.0.17.jar",
    "commons-compress-1.28.0.jar", "commons-io-2.22.0.jar", "commons-lang3-3.22.0.jar",
    "commons-codec-1.19.0.jar", "xz-1.13.jar")
$missingArchive = @($archiveJars | Where-Object {
    -not (Test-Path (Join-Path $ProjectDir "libs/$_")) })
if ($missingArchive.Count -gt 0) {
    Write-Host "Archive libraries missing; fetching pinned artifacts"
    & (Join-Path $PSScriptRoot "fetch-libs.ps1") -ProjectDir $PSScriptRoot
}
if (-not $OutputApk) {
    $OutputApk = Join-Path $ProjectDir $(if ($ENHANCED) { "EverythingMoe.apk" } else { "EverythingMoeLite.apk" })
}
Write-Host "flavour $AppFlavor -> package $PACKAGE, label $APP_LABEL, assets/$FLAVOR_ASSETS"

# aapt2 links the app's own manifest, so the flavour writes the copy it links.
$appManifest = Join-Path $OutDir "AndroidManifest.xml"
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$manifestText = [System.IO.File]::ReadAllText($manifestPath)
$manifestText = [regex]::Replace($manifestText, 'package="[^"]*"', "package=`"$PACKAGE`"", 1)
# The update provider's authority carries the package name, so two packages can live side
# by; aapt2 leaves ${package} alone (only Gradle substitutes it), so it is written here.
$manifestText = $manifestText.Replace("com.everythingmoe.app.updates", "$PACKAGE.updates")
$manifestText = $manifestText.Replace("com.everythingmoe.app.files", "$PACKAGE.files")
# Every activity label that carries the app name uses the flavour's app_name resource.
$manifestText = $manifestText.Replace('android:label="EverythingMoe"', 'android:label="@string/app_name"')
# Lite carries no FFmpeg at all, so its window is not even declared in that package.
if (-not $ENHANCED) {
    $manifestText = [regex]::Replace($manifestText,
        '(?s)\s*<activity\s+android:name="com\.everythingmoe\.app\.FFmpegScreen"[^>]*?/>', '')
}
[System.IO.File]::WriteAllText($appManifest, $manifestText, (New-Object System.Text.UTF8Encoding($false)))
$manifestPath = $appManifest
# R8 keep rules for the components the framework starts by class name. The list comes
# from the manifest that was just written for this flavour, so lite does not list
# FFmpegScreen and both flavours carry their real package name. The application class
# (MoeApp) is kept in proguard-rules.pro.
$componentRules = New-Object System.Collections.Generic.List[string]
$componentRules.Add("# Generated by build.ps1 from the linked manifest; do not edit.")
$seenComponents = New-Object System.Collections.Generic.HashSet[string]
[xml]$linkedManifest = [System.IO.File]::ReadAllText($appManifest)
$androidNs = "http://schemas.android.com/apk/res/android"
foreach ($node in $linkedManifest.SelectNodes("//*")) {
    if (@("activity", "activity-alias", "service", "receiver", "provider") -notcontains $node.LocalName) { continue }
    foreach ($attr in @("name", "targetActivity")) {
        $value = $node.GetAttribute($attr, $androidNs)
        if (-not $value -or -not $value.StartsWith("com.everythingmoe.app.")) { continue }
        if (-not $seenComponents.Add($value)) { continue }
        $componentRules.Add("-keep class $value { <init>(); }")
    }
}
if ($seenComponents.Count -eq 0) { throw "No manifest component classes found for R8 keeps" }
[System.IO.File]::WriteAllLines((Join-Path $OutDir "manifest-rules.pro"), $componentRules,
    (New-Object System.Text.UTF8Encoding($false)))
Write-Host "    manifest keeps: $($seenComponents.Count) component classes"

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$classesJar = Join-Path $OutDir "classes.jar"
Remove-Item -Recurse -Force $classesDir -ErrorAction SilentlyContinue
Remove-Item -Force $resZip, $baseApk, $alignedApk, $dexFile, $classesJar, $OutputApk -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $classesDir | Out-Null

$genDir = Join-Path $OutDir "gen"
Remove-Item -Recurse -Force $genDir -ErrorAction SilentlyContinue

Write-Host "[1/8] unpack libraries"
# Libraries live in libs/ as .aar or .jar (Media3 and its AndroidX dependencies,
# fetched by fetch-libs.ps1). Each aar's classes.jar is unpacked so javac and d8 can
# read it, and its res/ is merged under the app's own res/ before aapt2 compiles.
$libDir = Join-Path $ProjectDir "libs"
$libExpand = Join-Path $OutDir "libs"
Remove-Item -Recurse -Force $libExpand -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $libExpand | Out-Null
$libClasspath = @($androidJar)
$libDex = @()
$libAars = @()
$nativeStage = Join-Path $OutDir "native"
Remove-Item -Recurse -Force $nativeStage -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $nativeStage | Out-Null
# Lite carries no native code at all: its player is Media3, whose codecs are Java and the
# platform's own. Full takes the FFmpegKit AAR's classes and arm64 libraries, which land
# as stored lib/<abi> entries, so Android trusts them as part of the installed package.
$nativeDirs = @(Join-Path $ProjectDir "lib")
if ($ENHANCED) {
    $libAars += Get-Item $BUNDLED_AAR
}
$mergedRes = Join-Path $OutDir "res-merged"
Remove-Item -Recurse -Force $mergedRes -ErrorAction SilentlyContinue
Copy-Item (Join-Path $ProjectDir "res") $mergedRes -Recurse -Force
if (Test-Path $libDir) {
    $libAars = @(Get-ChildItem $libDir -Filter *.aar) + $libAars
    foreach ($aar in $libAars) {
        $isBundled = $aar.FullName -eq $BUNDLED_AAR
        # The WireGuard AAR only supplies libwg-go.so for the Cloudflare WARP tunnel.
        # Full packs arm64 only (its FFmpeg libraries are arm64), while lite packs arm64
        # and armeabi-v7a so the lite APK installs on both 64-bit and 32-bit ARM phones.
        # Its Java sources are compiled from the shared src/com/wireguard tree (patched
        # for Java 8 / older Android), so skip classes.jar.
        $isWireGuard = $aar.Name -like "tunnel-*.aar"
        $wireAbis = if ($ENHANCED) { @("arm64-v8a") } else { @("arm64-v8a", "armeabi-v7a") }
        $name = [System.IO.Path]::GetFileNameWithoutExtension($aar.Name)
        $out = Join-Path $libExpand $name
        New-Item -ItemType Directory -Force -Path $out | Out-Null
        $zip = [System.IO.Compression.ZipFile]::OpenRead($aar.FullName)
        try {
            foreach ($entry in $zip.Entries) {
                $isClasses = $entry.FullName -eq "classes.jar"
                $isRes = $entry.FullName.StartsWith("res/") -and -not $entry.FullName.EndsWith("/")
                # Library assets (PdfBox font and character-map resources) are merged into
                # the app's assets folder, so the library finds them at runtime.
                $isAsset = $entry.FullName.StartsWith("assets/") -and -not $entry.FullName.EndsWith("/")
                # Native code is copied verbatim into the APK.
                $isNative = $entry.FullName -match '^jni/[^/]+/lib[^/]+\.so$'
                if ($isWireGuard) {
                    if ($isNative) {
                        foreach ($abi in $wireAbis) {
                            if ($entry.FullName -eq "jni/$abi/$(Split-Path $entry.FullName -Leaf)" -and
                                    $entry.FullName -match '^jni/[^/]+/libwg-go\.so$') {
                                $libTarget = Join-Path $nativeStage "lib/$abi/$(Split-Path $entry.FullName -Leaf)"
                                New-Item -ItemType Directory -Force -Path (Split-Path $libTarget -Parent) | Out-Null
                                [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $libTarget, $true)
                            }
                        }
                    }
                    continue
                }
                if ($isBundled) {
                    # Java (FFmpegKit, FFprobeKit) and this flavour's abi only. Its res/
                    # (license texts) belongs to another package name, so it is left out.
                    if (-not ($isClasses -or ($isNative -and $entry.FullName -match "^jni/$BUNDLED_ABI/"))) { continue }
                    if ($isNative) {
                        $libTarget = Join-Path $nativeStage "lib/$BUNDLED_ABI/$(Split-Path $entry.FullName -Leaf)"
                        New-Item -ItemType Directory -Force -Path (Split-Path $libTarget -Parent) | Out-Null
                        [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $libTarget, $true)
                        continue
                    }
                }
                if (-not ($isClasses -or $isRes -or $isNative -or $isAsset)) { continue }
                if (-not $ENHANCED -and $isNative) { continue }
                if ($isAsset) {
                    $target = Join-Path (Join-Path $out "aar-assets") $entry.FullName.Substring("assets/".Length)
                } else {
                    $target = Join-Path $out $entry.FullName
                }
                New-Item -ItemType Directory -Force -Path (Split-Path $target -Parent) | Out-Null
                [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $target, $true)
            }
        } finally {
            $zip.Dispose()
        }
        $classes = Join-Path $out "classes.jar"
        if (Test-Path $classes) {
            $libClasspath += $classes
            $libDex += $classes
        }
        $libRes = Join-Path $out "res"
        if ((Test-Path $libRes) -and -not $isBundled) {
            $into = Join-Path $mergedRes ([System.IO.Path]::GetFileName($name))
            Move-Item $libRes $into
        }
    }
    foreach ($plainJar in @(Get-ChildItem $libDir -Filter *.jar)) {
        # Smart Exception is FFmpegKit's own stack-trace dependency; lite carries no
        # FFmpeg classes, so those jars stay out of it too.
        if (-not $ENHANCED -and $plainJar.Name -like "smart-exception-*") { continue }
        $libClasspath += $plainJar.FullName
        $libDex += $plainJar.FullName
    }
}
# The lite build gets its own launcher label through the app_name string resource.
$stringsPath = Join-Path $mergedRes "values/strings.xml"
if (Test-Path $stringsPath) {
    $stringsText = [System.IO.File]::ReadAllText($stringsPath)
    $stringsText = [regex]::Replace($stringsText, '(<string name="app_name">)[^<]*(</string>)', ('${1}' + $APP_LABEL + '${2}'))
    [System.IO.File]::WriteAllText($stringsPath, $stringsText, (New-Object System.Text.UTF8Encoding($false)))
}
# Home screen shortcuts launch the app's own package name, which differs in lite.
$shortcutsPath = Join-Path $mergedRes "xml/shortcuts.xml"
if (Test-Path $shortcutsPath) {
    $shortcutsText = [System.IO.File]::ReadAllText($shortcutsPath)
    $shortcutsText = $shortcutsText.Replace('android:targetPackage="com.everythingmoe.app"', "android:targetPackage=`"$PACKAGE`"")
    [System.IO.File]::WriteAllText($shortcutsPath, $shortcutsText, (New-Object System.Text.UTF8Encoding($false)))
}
$usedRes = $mergedRes

Write-Host "[2/8] aapt2 compile + link"
# Delivery assets: both flavours carry the icons and site catalog; the generated native
# pack (old downloads of the old route) is left out, and the flavour's own file decides
# what the app is told it can decode.
$assetsStage = Join-Path $OutDir "assets"
Remove-Item -Recurse -Force $assetsStage -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $assetsStage | Out-Null
Get-ChildItem (Join-Path $ProjectDir "assets") | Where-Object { $_.Name -notmatch '\.zip$' } |
    ForEach-Object { Copy-Item $_.FullName $assetsStage -Recurse -Force }
if (Test-Path $libExpand) {
    Get-ChildItem $libExpand -Directory | ForEach-Object {
        $extraAssets = Join-Path $_.FullName "aar-assets"
        if (Test-Path $extraAssets) {
            Get-ChildItem $extraAssets | ForEach-Object {
                Copy-Item $_.FullName $assetsStage -Recurse -Force
            }
        }
    }
}
[System.IO.File]::WriteAllText((Join-Path $assetsStage "flavor.properties"),
    "flavor=$AppFlavor`npackage=$PACKAGE`n", (New-Object System.Text.UTF8Encoding($false)))
Invoke-Tool $aapt2 @("compile", "--dir", $usedRes, "-o", $resZip) | Out-Null
Invoke-Tool $aapt2 @("link", "-o", $baseApk, "-I", $androidJar,
    "--manifest", $manifestPath,
    # The generated R lives in the Java package of the sources, not the package name:
    # the full build's package name is different and its R would be unreadable there
    # (and a sibling class lite was seen as, which made ContextThemeWrapper ambiguous).
    "--custom-package", "com.everythingmoe.app",
    "--min-sdk-version", "23", "--target-sdk-version", "36",
    "--version-code", $VersionCode, "--version-name", $VersionName,
    "--java", $genDir,
    "--auto-add-overlay", "-A", $assetsStage, $resZip) | Out-Null
Repair-ApkAssetNames $baseApk

Write-Host "[3/8] javac"
# Shared sources plus this flavour's screens; the same name in the other flavour holds
# that flavour's answer to the same calls.
# Every source under src/, plus one flavour folder: src/com/everythingmoe/app/lite or
# .../full holds that build's answer for the same class names (Sounds, FFmpegScreen),
# so shared code calls the same names in both and only the folder differs.
$flavorSrc = if ($ENHANCED) { "full" } else { "lite" }
$sources = @((Get-ChildItem (Join-Path $ProjectDir "src") -Recurse -Filter *.java) |
    Where-Object { $_.FullName -notmatch '\\app\\(lite|full)\\' } |
    ForEach-Object { $_.FullName })
$sources += @((Get-ChildItem (Join-Path $ProjectDir "src\com\everythingmoe\app\$flavorSrc") -Recurse -Filter *.java).FullName)
$sources += @((Get-ChildItem $genDir -Recurse -Filter *.java).FullName)
$classpathText = [string]::Join(";", $libClasspath)
$javacArgs = @("--release", "8", "-classpath", $classpathText, "-d", $classesDir) + $sources
Invoke-Tool $javac $javacArgs | Out-Null

Write-Host "[4/8] r8"
# One jar instead of a thousand paths: Windows caps a command line at 8191 characters,
# which a growing class list overruns on the CI runner.
Invoke-Tool $jar @("cf", $classesJar, "-C", $classesDir, ".") | Out-Null
# R8 shrinks app and library code: proguard-rules.pro keeps the application class,
# the WebView bridges, enums and the bundled libraries, and manifest-rules.pro (written
# above from the linked manifest) keeps every manifest component. Fall back to d8 only
# if R8 is missing.
$r8Jar = $null
$cmdline = Join-Path $sdkRoot "cmdline-tools"
if (Test-Path $cmdline) {
    $foundR8 = Get-ChildItem $cmdline -Recurse -Filter r8.jar -ErrorAction SilentlyContinue |
        Select-Object -First 1
    if ($foundR8) { $r8Jar = $foundR8.FullName }
}
$r8Out = Join-Path $OutDir "r8"
if ($r8Jar) {
    Remove-Item -Recurse -Force $r8Out -ErrorAction SilentlyContinue
    New-Item -ItemType Directory -Force -Path $r8Out | Out-Null
    $javaExe = Join-Path $env:JAVA_HOME "bin/java.exe"
    if (-not (Test-Path $javaExe)) { $javaExe = "java" }
    $r8Args = @("-cp", $r8Jar, "com.android.tools.r8.R8", "--release",
        "--min-api", "23", "--lib", $androidJar,
        "--pg-conf", (Join-Path $ProjectDir "proguard-rules.pro"),
        "--pg-conf", (Join-Path $OutDir "manifest-rules.pro"),
        "--pg-map-output", (Join-Path $OutDir "mapping.txt"),
        "--output", $r8Out, $classesJar) + $libDex
    Invoke-Tool $javaExe $r8Args | Out-Null
    $dexFile = Join-Path $r8Out "classes.dex"
    Write-Host "    R8 shrink complete"
} else {
    Write-Host "    r8.jar not found; using d8 without shrinking"
    $d8Args = @("--release", "--min-api", "23", "--lib", $androidJar,
        "--output", $OutDir, $classesJar) + $libDex
    Invoke-Tool $d8 $d8Args | Out-Null
    $dexFile = Join-Path $OutDir "classes.dex"
}

Write-Host "[5/8] inject classes.dex"
$zip = [System.IO.Compression.ZipFile]::Open($baseApk, "Update")
try {
    $entry = $zip.CreateEntry("classes.dex", [System.IO.Compression.CompressionLevel]::Optimal)
    $stream = $entry.Open()
    $bytes = [System.IO.File]::ReadAllBytes($dexFile)
    $stream.Write($bytes, 0, $bytes.Length)
    $stream.Close()
} finally {
    $zip.Dispose()
}

Write-Host "[6/8] native libraries"
# lib/<abi>/*.so is written into the package as stored entries: aapt2 deflates what it
# links, and Android cannot map a compressed .so. .NET's own Edit/Extract paths have no
# way to store an entry, so the package is rewritten by PackNative below. Lite has none.
$allNative = @(Get-ChildItem $nativeStage -Recurse -Filter *.so -ErrorAction SilentlyContinue)
$abiList = @("")
if ($SplitAbi) {
    $abiList = @(Get-ChildItem (Join-Path $nativeStage "lib") -Directory -ErrorAction SilentlyContinue |
        ForEach-Object { $_.Name } | Sort-Object)
    if ($abiList.Count -eq 0) { $abiList = @("") }
}
$built = @()
foreach ($abi in $abiList) {
    $nativeFiles = $allNative
    if ($abi.Length -gt 0) {
        $nativeFiles = @($allNative | Where-Object { $_.Directory.Name -eq $abi })
    }
    $targetApk = $OutputApk
    if ($SplitAbi -and $abi.Length -gt 0) {
        $stem = [System.IO.Path]::GetFileNameWithoutExtension($OutputApk)
        $targetApk = Join-Path (Split-Path $OutputApk -Parent) "$stem-$abi.apk"
    }
    Remove-Item -Force $targetApk -ErrorAction SilentlyContinue
    $packedApk = $baseApk
    if ($nativeFiles.Count -gt 0) {
        $packedApk = Join-Path $OutDir "packed.apk"
        Remove-Item -Force $packedApk -ErrorAction SilentlyContinue
        [BuildZip]::PackNative($baseApk, $packedApk, @($nativeFiles | ForEach-Object { $_.FullName }), $nativeStage)
        Write-Host "    added $($nativeFiles.Count) native libraries$(if ($abi) { " for $abi" })"
    }
    Write-Host "[7/8] zipalign"
    # zipalign writes headers with explicit sizes. Pass with native libraries as written
    # (it would deflate stored .so files); otherwise align as usual.
    if ($packedApk -eq $baseApk) {
        Invoke-Tool $zipalign @("-f", "-p", "4", $packedApk, $alignedApk) | Out-Null
    } else {
        Write-Host "    stored native libraries: using the package as written"
        Copy-Item $packedApk $alignedApk -Force
    }
    Write-Host "[8/8] apksigner"
    Invoke-Tool $apksigner @("sign", "--ks", $Keystore, "--ks-pass", "pass:$StorePass",
        "--key-pass", "pass:$KeyPass", "--ks-key-alias", $KeyAlias,
        "--out", $targetApk, $alignedApk) | Out-Null
    Invoke-Tool $apksigner @("verify", $targetApk) | Out-Null
    $built += $targetApk
}

if ($AppBundle) {
    Write-Host "[bundle] Android App Bundle"
    $bundletool = Join-Path $ProjectDir "tools/bundletool-all-1.18.1.jar"
    if (-not (Test-Path $bundletool)) {
        Write-Host "    bundletool missing; fetching pinned artifacts"
        & (Join-Path $PSScriptRoot "fetch-libs.ps1") -ProjectDir $PSScriptRoot
    }
    if (-not (Test-Path $bundletool)) { throw "AppBundle needs $bundletool (run fetch-libs.ps1)" }
    $bundleJava = Join-Path $env:JAVA_HOME "bin/java.exe"
    if (-not (Test-Path $bundleJava)) { $bundleJava = "java" }
    $protoApk = Join-Path $OutDir "proto.apk"
    $protoZip = Join-Path $OutDir "proto.zip"
    $bundleStage = Join-Path $OutDir "bundle-stage"
    $baseZip = Join-Path $OutDir "base.zip"
    Remove-Item -Force $protoApk, $protoZip, $baseZip -ErrorAction SilentlyContinue
    Remove-Item -Recurse -Force $bundleStage -ErrorAction SilentlyContinue
    # A proto-format link keeps the manifest and resources as protobuf, the layout
    # bundletool expects for a base module.
    Invoke-Tool $aapt2 @("link", "-o", $protoApk, "-I", $androidJar,
        "--manifest", $manifestPath, "--custom-package", "com.everythingmoe.app",
        "--min-sdk-version", "23", "--target-sdk-version", "36",
        "--version-code", $VersionCode, "--version-name", $VersionName,
        "--proto-format", "--auto-add-overlay", "-A", $assetsStage, $resZip) | Out-Null
    Repair-ApkAssetNames $protoApk
    Copy-Item $protoApk $protoZip -Force
    New-Item -ItemType Directory -Force -Path $bundleStage | Out-Null
    Expand-Archive -Path $protoZip -DestinationPath $bundleStage -Force
    New-Item -ItemType Directory -Force -Path (Join-Path $bundleStage "manifest"),
        (Join-Path $bundleStage "dex"), (Join-Path $bundleStage "lib") | Out-Null
    Move-Item (Join-Path $bundleStage "AndroidManifest.xml") (Join-Path $bundleStage "manifest/AndroidManifest.xml") -Force
    Copy-Item $dexFile (Join-Path $bundleStage "dex/classes.dex") -Force
    foreach ($so in $allNative) {
        $abiDir = Join-Path $bundleStage ("lib/" + $so.Directory.Name)
        New-Item -ItemType Directory -Force -Path $abiDir | Out-Null
        Copy-Item $so.FullName (Join-Path $abiDir $so.Name) -Force
    }
    $bundleZip = [System.IO.Compression.ZipFile]::Open($baseZip, "Create")
    try {
        foreach ($file in Get-ChildItem $bundleStage -Recurse -File) {
            $rel = $file.FullName.Substring($bundleStage.Length + 1).Replace('\', '/')
            [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                $bundleZip, $file.FullName, $rel) | Out-Null
        }
    } finally {
        $bundleZip.Dispose()
    }
    $bundleOut = [System.IO.Path]::ChangeExtension($OutputApk, ".aab")
    Remove-Item -Force $bundleOut -ErrorAction SilentlyContinue
    Invoke-Tool $bundleJava @("-jar", $bundletool, "build-bundle", "--modules=$baseZip",
        "--output=$bundleOut", "--overwrite") | Out-Null
    Invoke-Tool $bundleJava @("-jar", $bundletool, "validate", "--bundle=$bundleOut") | Out-Null
    $bundleSize = [math]::Round((Get-Item $bundleOut).Length / 1KB, 1)
    Write-Host "Built $bundleOut ($bundleSize KB, version $VersionName / code $VersionCode)"
}

Write-Host ""
foreach ($apk in $built) {
    $size = [math]::Round((Get-Item $apk).Length / 1KB, 1)
    Write-Host "Built $apk ($size KB, version $VersionName / code $VersionCode)"
}
