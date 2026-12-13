# Builds EverythingMoe.apk without Gradle, using only the Android SDK build tools.
#
#   AndroidManifest.xml + src/ + res/ + assets/
#     -> javac -> d8 -> aapt2 compile/link -> classes.dex -> zipalign -> apksigner
#
# Usage (PowerShell):
#   ./build.ps1
#   ./build.ps1 -VersionName 1.4 -VersionCode 5

param(
    [string]$ProjectDir = $PSScriptRoot,
    [string]$OutDir = (Join-Path $PSScriptRoot "build"),
    [string]$VersionName = "",
    [string]$VersionCode = "",
    [string]$OutputApk = (Join-Path $PSScriptRoot "EverythingMoe.apk"),
    [string]$Keystore = (Join-Path $PSScriptRoot "keystore/everythingmoe.jks"),
    [string]$KeyAlias = "androiddebugkey",
    [string]$StorePass = "android",
    [string]$KeyPass = "android"
)

$ErrorActionPreference = "Stop"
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

if (-not ("BuildZip" -as [type])) {
    $code = @"
using System;
using System.IO;
using System.IO.Compression;
using System.Collections.Generic;
using System.Text;

public static class BuildZip
{
    // Copies the linked package to the target file and adds every .so under nativeDir
    // as a stored lib/<abi>/ entry. Stored means deflate method 0 in the local header:
    // ZipArchive cannot do that on .NET Framework, so the few headers are written here.
    public static void PackNative(string from, string to, string[] libs, string nativeDir)
    {
        if (File.Exists(to)) { File.Delete(to); }
        List<byte[]> names = new List<byte[]>();
        List<byte[]> records = new List<byte[]>();
        FileStream output = new FileStream(to, FileMode.Create, FileAccess.Write);
        try
        {
            using (ZipArchive src = ZipFile.OpenRead(from))
            {
                foreach (ZipArchiveEntry entry in src.Entries)
                {
                    byte[] data = ReadAll(entry);
                    names.Add(Encoding.UTF8.GetBytes(entry.FullName));
                    records.Add(WriteEntry(output, entry.FullName, data, entry.LastWriteTime.DateTime));
                }
            }
            DateTime now = DateTime.Now;
            foreach (string so in libs)
            {
                string rel = so.Substring(nativeDir.Length).TrimStart('\\', '/').Replace('\\', '/');
                byte[] data = File.ReadAllBytes(so);
                names.Add(Encoding.UTF8.GetBytes("lib/" + rel));
                records.Add(WriteEntryStored(output, "lib/" + rel, data, now));
            }
            long directoryStart = output.Position;
            foreach (byte[] record in records) { output.Write(record, 0, record.Length); }
            long directorySize = output.Position - directoryStart;
            WriteInt(output, 0x06054b50);
            WriteShort(output, 0); WriteShort(output, 0);
            WriteShort(output, (short)records.Count); WriteShort(output, (short)records.Count);
            WriteInt(output, (int)directorySize);
            WriteInt(output, (int)directoryStart);
            WriteShort(output, 0);
        }
        finally
        {
            output.Dispose();
        }
    }

    private static byte[] ReadAll(ZipArchiveEntry entry)
    {
        using (Stream input = entry.Open())
        using (MemoryStream buffer = new MemoryStream())
        {
            input.CopyTo(buffer);
            return buffer.ToArray();
        }
    }

    // Writes one local header, its data, and returns the central directory record.
    private static byte[] WriteEntry(Stream output, string name, byte[] data, DateTime when)
    {
        byte[] bytes = Encoding.UTF8.GetBytes(name);
        uint crc = Crc32(data);
        uint time = DosTime(when);
        long offset = output.Position;
        WriteInt(output, 0x04034b50);
        WriteShort(output, 20);
        WriteShort(output, 0x0800);
        WriteShort(output, 8);                // deflate
        WriteInt(output, (int)time);
        WriteInt(output, (int)crc);
        WriteInt(output, data.Length);        // sizes up front: no data descriptor
        WriteInt(output, data.Length);
        WriteShort(output, (short)bytes.Length);
        WriteShort(output, 0);
        output.Write(bytes, 0, bytes.Length);
        output.Write(data, 0, data.Length);

        MemoryStream record = new MemoryStream();
        WriteInt(record, 0x02014b50);
        WriteShort(record, 20); WriteShort(record, 20);
        WriteShort(record, 0x0800);
        WriteShort(record, 8);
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
    Add-Type -ReferencedAssemblies System.IO.Compression, System.IO.Compression.FileSystem -TypeDefinition $code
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
$mergedRes = Join-Path $OutDir "res-merged"
if (Test-Path $libDir) {
    Remove-Item -Recurse -Force $mergedRes -ErrorAction SilentlyContinue
    $libAars = @(Get-ChildItem $libDir -Filter *.aar)
    if ($libAars.Count -gt 0) {
        Copy-Item (Join-Path $ProjectDir "res") $mergedRes -Recurse -Force
    }
    foreach ($aar in $libAars) {
        $name = [System.IO.Path]::GetFileNameWithoutExtension($aar.Name)
        $out = Join-Path $libExpand $name
        New-Item -ItemType Directory -Force -Path $out | Out-Null
        $zip = [System.IO.Compression.ZipFile]::OpenRead($aar.FullName)
        try {
            foreach ($entry in $zip.Entries) {
                $isClasses = $entry.FullName -eq "classes.jar"
                $isRes = $entry.FullName.StartsWith("res/") -and -not $entry.FullName.EndsWith("/")
                # Native code (FFmpeg for Dolby sound) is copied verbatim into the APK.
                $isNative = $entry.FullName -match '^jni/[^/]+/lib[^/]+\.so$'
                if (-not ($isClasses -or $isRes -or $isNative)) { continue }
                $target = Join-Path $out $entry.FullName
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
        if (Test-Path $libRes) {
            $into = Join-Path $mergedRes ([System.IO.Path]::GetFileName($name))
            Move-Item $libRes $into
        }
    }
    foreach ($plainJar in @(Get-ChildItem $libDir -Filter *.jar)) {
        $libClasspath += $plainJar.FullName
        $libDex += $plainJar.FullName
    }
}
$usedRes = if (Test-Path $mergedRes) { $mergedRes } else { Join-Path $ProjectDir "res" }

Write-Host "[2/8] aapt2 compile + link"
Invoke-Tool $aapt2 @("compile", "--dir", $usedRes, "-o", $resZip) | Out-Null
Invoke-Tool $aapt2 @("link", "-o", $baseApk, "-I", $androidJar,
    "--manifest", $manifestPath,
    "--min-sdk-version", "23", "--target-sdk-version", "36",
    "--version-code", $VersionCode, "--version-name", $VersionName,
    "--java", $genDir,
    "--auto-add-overlay", "-A", (Join-Path $ProjectDir "assets"), $resZip) | Out-Null

Write-Host "[3/8] javac"
$sources = @((Get-ChildItem (Join-Path $ProjectDir "src") -Recurse -Filter *.java).FullName)
$sources += @((Get-ChildItem $genDir -Recurse -Filter *.java).FullName)
$classpathText = [string]::Join(";", $libClasspath)
$javacArgs = @("--release", "8", "-nowarn", "-classpath", $classpathText, "-d", $classesDir) + $sources
Invoke-Tool $javac $javacArgs | Out-Null

Write-Host "[4/8] d8"
# One jar instead of a thousand paths: Windows caps a command line at 8191 characters,
# which a growing class list overruns on the CI runner.
Invoke-Tool $jar @("cf", $classesJar, "-C", $classesDir, ".") | Out-Null
# d8 reads every library jar as program input, so it needs no class path of its own.
# min-api 24: the desugared library d8 needs is vendored in libs/. Leaving it out lets
# d8 write 8-byte zip headers into classes.jar, which breaks the APK it is packaged into.
$d8Args = @("--release", "--min-api", "24", "--lib", $androidJar,
    "--output", $OutDir, $classesJar) + $libDex
Invoke-Tool $d8 $d8Args | Out-Null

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
# lib/<abi>/*.so (staged by fetch-native.ps1) is written into the package as stored
# entries: aapt2 deflates what it links, and Android cannot map a compressed .so.
# .NET's own Edit/Extract paths have no way to store an entry, so the package is
# rewritten by PackNative below.
$nativeDir = Join-Path $ProjectDir "lib"
$packedApk = $baseApk
$nativeFiles = @()
if (Test-Path $nativeDir) { $nativeFiles = @(Get-ChildItem $nativeDir -Recurse -Filter *.so) }
if ($nativeFiles.Count -gt 0) {
    $packedApk = Join-Path $OutDir "packed.apk"
    Remove-Item -Force $packedApk -ErrorAction SilentlyContinue
    [BuildZip]::PackNative($baseApk, $packedApk, @($nativeFiles | ForEach-Object { $_.FullName }), $nativeDir)
    Write-Host "    added $($nativeFiles.Count) native libraries"
}

Write-Host "[7/8] zipalign"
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
    "--out", $OutputApk, $alignedApk) | Out-Null
Invoke-Tool $apksigner @("verify", $OutputApk) | Out-Null

$size = [math]::Round((Get-Item $OutputApk).Length / 1KB, 1)
Write-Host ""
Write-Host "Built $OutputApk ($size KB, version $VersionName / code $VersionCode)"
