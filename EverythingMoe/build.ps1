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

Write-Host "[1/6] aapt2 compile + link"
Invoke-Tool $aapt2 @("compile", "--dir", (Join-Path $ProjectDir "res"), "-o", $resZip) | Out-Null
Invoke-Tool $aapt2 @("link", "-o", $baseApk, "-I", $androidJar,
    "--manifest", $manifestPath,
    "--min-sdk-version", "23", "--target-sdk-version", "36",
    "--version-code", $VersionCode, "--version-name", $VersionName,
    "--java", $genDir,
    "--auto-add-overlay", "-A", (Join-Path $ProjectDir "assets"), $resZip) | Out-Null

Write-Host "[2/6] javac"
$sources = @((Get-ChildItem (Join-Path $ProjectDir "src") -Recurse -Filter *.java).FullName)
$sources += @((Get-ChildItem $genDir -Recurse -Filter *.java).FullName)
$javacArgs = @("--release", "8", "-nowarn", "-classpath", $androidJar, "-d", $classesDir) + $sources
Invoke-Tool $javac $javacArgs | Out-Null

Write-Host "[3/6] d8"
# One jar instead of a thousand paths: Windows caps a command line at 8191 characters,
# which a growing class list overruns on the CI runner.
Invoke-Tool $jar @("cf", $classesJar, "-C", $classesDir, ".") | Out-Null
$d8Args = @("--release", "--min-api", "23", "--lib", $androidJar, "--output", $OutDir, $classesJar)
Invoke-Tool $d8 $d8Args | Out-Null

Write-Host "[4/6] inject classes.dex"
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

Write-Host "[5/6] zipalign"
Invoke-Tool $zipalign @("-f", "-p", "4", $baseApk, $alignedApk) | Out-Null

Write-Host "[6/6] apksigner"
Invoke-Tool $apksigner @("sign", "--ks", $Keystore, "--ks-pass", "pass:$StorePass",
    "--key-pass", "pass:$KeyPass", "--ks-key-alias", $KeyAlias,
    "--out", $OutputApk, $alignedApk) | Out-Null
Invoke-Tool $apksigner @("verify", $OutputApk) | Out-Null

$size = [math]::Round((Get-Item $OutputApk).Length / 1KB, 1)
Write-Host ""
Write-Host "Built $OutputApk ($size KB, version $VersionName / code $VersionCode)"