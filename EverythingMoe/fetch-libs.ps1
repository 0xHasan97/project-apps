# Downloads the Media3 (ExoPlayer) artifacts this project needs into libs/,
# so build.ps1 can compile and dex them without Gradle or a Maven cache.
#
# Usage (PowerShell):
#   ./fetch-libs.ps1

param(
    [string]$ProjectDir = $PSScriptRoot,
    [string]$Version = "1.7.0"
)

$ErrorActionPreference = "Stop"
$env:no_proxy = "*"

$libDir = Join-Path $ProjectDir "libs"
New-Item -ItemType Directory -Force -Path $libDir | Out-Null

$media3 = @("media3-common", "media3-container", "media3-datasource", "media3-decoder",
    "media3-extractor", "media3-database", "media3-exoplayer", "media3-ui")
$others = @(
    @{ path = "androidx/annotation/annotation-jvm/1.6.0/annotation-jvm-1.6.0.jar" },
    @{ path = "androidx/collection/collection/1.2.0/collection-1.2.0.jar" },
    @{ path = "androidx/exifinterface/exifinterface/1.3.6/exifinterface-1.3.6.aar" },
    @{ path = "androidx/core/core/1.8.0/core-1.8.0.aar" }
)

$files = @()
foreach ($a in $media3) { $files += "androidx/media3/$a/$Version/$a-$Version.aar" }
foreach ($o in $others) { $files += $o.path }

foreach ($file in $files) {
    $name = Split-Path $file -Leaf
    $target = Join-Path $libDir $name
    if (Test-Path $target) {
        Write-Host "have  $name"
        continue
    }
    Write-Host "fetch $name"
    Invoke-WebRequest -Uri "https://dl.google.com/dl/android/maven2/$file" -OutFile $target `
        -UseBasicParsing -TimeoutSec 300
}
# FFmpegKit's Java API needs Smart Exception (its stack-trace helper) at runtime.
$maven = @(
    "com/arthenica/smart-exception-common/0.2.1/smart-exception-common-0.2.1.jar",
    "com/arthenica/smart-exception-java/0.2.1/smart-exception-java-0.2.1.jar",
    "com/wireguard/android/tunnel/1.0.20230706/tunnel-1.0.20230706.aar"
)
foreach ($file in $maven) {
    $name = Split-Path $file -Leaf
    $target = Join-Path $libDir $name
    if (Test-Path $target) {
        Write-Host "have  $name"
        continue
    }
    Write-Host "fetch $name"
    Invoke-WebRequest -Uri "https://repo1.maven.org/maven2/$file" -OutFile $target `
        -UseBasicParsing -TimeoutSec 300
}
Write-Host "Libraries ready in $libDir"
