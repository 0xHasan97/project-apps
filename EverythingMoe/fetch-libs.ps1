# Downloads the Media3 (ExoPlayer) and support artifacts this project needs into libs/,
# so build.ps1 can compile and dex them without Gradle or a Maven cache.
# Every file is checked against a pinned SHA-256 before it is kept.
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

$pins = @{
    "annotation-jvm-1.6.0.jar" = "60b10b5ef5769b79570172e015b8159405c92f034ba88b9391a977589c9deb4e"
    "collection-1.2.0.jar" = "16d77e8c443fa55fe9a6074d00445d520ca5c9f913cefdbf4828356255214e42"
    "core-1.8.0.aar" = "48c64a15ec3eb11bfb33339e5ceb70ec7f821bd2dfa2eb8675ebd5353317e792"
    "exifinterface-1.3.6.aar" = "1804105e9e05fdd8f760413bad5de498c381aa329f4f9d94c851bc891ac654c6"
    "media3-common-1.7.0.aar" = "1c8cae899eb12257dbf0e4b317edef98b3a61135e15108a5e9be729089c20d96"
    "media3-container-1.7.0.aar" = "a0bc38bf90821157d1dd5cc8d1fb951c0a3cd94d9463b48a0c0f89f286fbdcdc"
    "media3-database-1.7.0.aar" = "c830254f4e6fd5a8dfa40c764b8fc5b02f1e67400ab23a4c0f4f03e23924d90b"
    "media3-datasource-1.7.0.aar" = "fee1ad71f91e94d91253c4a7e402abf194eb57f2586533dc6df3dac91a60a932"
    "media3-decoder-1.7.0.aar" = "0877be4ff4fa8655c48d71e779a009f5c52efa871471fa67d12e7c971ecffb83"
    "media3-exoplayer-1.7.0.aar" = "bf4f313a7233bf393624b8bc1ea1812a8f309888ba58c7a7888834b5bb56750e"
    "media3-extractor-1.7.0.aar" = "b4d2ddaa6567a79fa6edd4dc44ad0bb7a2b67ad487e71464fa5ccc68be7957bd"
    "media3-ui-1.7.0.aar" = "2c27164c8bff0b5c5a39c0f50b950a77e14dfcfe9e84385d0c507988b5916edb"
    "smart-exception-common-0.2.1.jar" = "1cad0fb4dfa01755a014331b5ed199281d2c3fab5aca5c9d7abd0b41d0ec3f7b"
    "smart-exception-java-0.2.1.jar" = "5b96aaa5f191dedbef72fb0c38f1a2b01807920afc0d92a75a2acd6e0cc7703c"
    "guava-33.3.1-android.jar" = "2c3e41d1b380f2044d257947a3aa82dabf3ae4b978622745254aa18b6cf89ab0"
    "tunnel-1.0.20230706.aar" = "df8f5358d3a350d707b5614a493fc3e4dbd0e60a8aae9d9a0cd3fe10d94a2f64"
}

function Assert-Hash([string]$Path, [string]$Expected) {
    $actual = (Get-FileHash -Algorithm SHA256 -Path $Path).Hash.ToLowerInvariant()
    if ($actual -ne $Expected) {
        Remove-Item -Force -ErrorAction SilentlyContinue $Path
        throw "Checksum mismatch for $(Split-Path $Path -Leaf): expected $Expected, got $actual"
    }
}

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
    $expected = $pins[$name]
    if (-not $expected) { throw "No pinned checksum for $name" }
    if (Test-Path $target) {
        Assert-Hash $target $expected
        Write-Host "have  $name"
        continue
    }
    Write-Host "fetch $name"
    Invoke-WebRequest -Uri "https://dl.google.com/dl/android/maven2/$file" -OutFile $target `
        -UseBasicParsing -TimeoutSec 300
    Assert-Hash $target $expected
}
# FFmpegKit's Java API needs Smart Exception (its stack-trace helper) at runtime.
$maven = @(
    "com/arthenica/smart-exception-common/0.2.1/smart-exception-common-0.2.1.jar",
    "com/arthenica/smart-exception-java/0.2.1/smart-exception-java-0.2.1.jar",
    "com/google/guava/guava/33.3.1-android/guava-33.3.1-android.jar",
    "com/wireguard/android/tunnel/1.0.20230706/tunnel-1.0.20230706.aar"
)
foreach ($file in $maven) {
    $name = Split-Path $file -Leaf
    $target = Join-Path $libDir $name
    $expected = $pins[$name]
    if (-not $expected) { throw "No pinned checksum for $name" }
    if (Test-Path $target) {
        Assert-Hash $target $expected
        Write-Host "have  $name"
        continue
    }
    Write-Host "fetch $name"
    Invoke-WebRequest -Uri "https://repo1.maven.org/maven2/$file" -OutFile $target `
        -UseBasicParsing -TimeoutSec 300
    Assert-Hash $target $expected
}
Write-Host "Libraries ready in $libDir"
