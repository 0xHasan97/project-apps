# Downloads the Media3 (ExoPlayer) and support artifacts this project needs into libs/,
# so build.ps1 can compile and dex them without Gradle or a Maven cache.
# Every file is checked against a pinned SHA-256 before it is kept.
#
# Usage (PowerShell):
#   ./fetch-libs.ps1

param(
    [string]$ProjectDir = $PSScriptRoot,
    [string]$Version = "1.11.1"
)

$ErrorActionPreference = "Stop"
$env:no_proxy = "*"

$libDir = Join-Path $ProjectDir "libs"
New-Item -ItemType Directory -Force -Path $libDir | Out-Null

$pins = @{
    "annotation-jvm-1.11.0.jar" = "a83b827cc17fd6b41c7bf5e7a2a2b40a0895b00b3e30fdfdb820b49dc7b667f3"
    "collection-jvm-1.7.0.jar" = "3f53cacff8421a11cd659a0ca5e914ae605cafe6ad72970633b986a152476649"
    "core-1.20.0.aar" = "b1444c654bc768db71461ec5a9e7665911cf17e3c6818ca4a225057a497f27a7"
    "exifinterface-1.4.2.aar" = "6bb2b68682a2023c55f35f941444ffea0157947b061e4fd7606ba935e2e77425"
    "media3-common-1.11.1.aar" = "50813cf219c7c93ed8a32a750891ca6d1280729ecf7a90c49567adacd67ef31b"
    "media3-container-1.11.1.aar" = "930fca2f018f06f1d08c12599f8c97f31eddbd728edee5de06eb53a882f8fc54"
    "media3-database-1.11.1.aar" = "520e6f814e42a7d428db187ac073b453c0fcba0f4f5f4edd1cf33fafd2cfb740"
    "media3-datasource-1.11.1.aar" = "490fd23c7562a6a1183d63bf854b291ae3a77dce5a151450aa1937148c80c60b"
    "media3-decoder-1.11.1.aar" = "c3bcd704959026e0d644b0260f9e682a2e26e7357c2cf82d990bcb323f800d49"
    "media3-exoplayer-1.11.1.aar" = "588592baec110837c33ce0c82bb76464203e6b0621177bbe5d88779001a6f1ed"
    "media3-extractor-1.11.1.aar" = "6b2d58d23a0c53425249d8b7c945600019d61a8b404c8fb8cd9ca860c5738508"
    "media3-ui-1.11.1.aar" = "bbd94f6d0e504931235d87275c3c5bf4f0a48e0008d8d12efc79f96fc8a3011f"
    "smart-exception-common-0.2.1.jar" = "1cad0fb4dfa01755a014331b5ed199281d2c3fab5aca5c9d7abd0b41d0ec3f7b"
    "smart-exception-java-0.2.1.jar" = "5b96aaa5f191dedbef72fb0c38f1a2b01807920afc0d92a75a2acd6e0cc7703c"
    "guava-33.8.0-android.jar" = "c88b3bd93382316b00a387b629d2cc2620119e16c46554b07fa14e9aa07f990e"
    "tunnel-1.0.20230706.aar" = "df8f5358d3a350d707b5614a493fc3e4dbd0e60a8aae9d9a0cd3fe10d94a2f64"
    # RAR and 7z extraction (junrar + commons-compress) used by the in-app file viewer.
    "junrar-8.1.2.jar" = "6f8204a7fa257af3fb127d0d71176bc5f55d9a572fc576d02d67bf79def19b15"
    "slf4j-api-2.0.17.jar" = "7b751d952061954d5abfed7181c1f645d336091b679891591d63329c622eb832"
    "slf4j-nop-2.0.17.jar" = "3716f83649ec66161a2edefd4f49df34d1dd1c51cdcf941996c6987260f0a829"
    "commons-compress-1.28.0.jar" = "e1522945218456f3649a39bc4afd70ce4bd466221519dba7d378f2141a4642ca"
    "commons-io-2.22.0.jar" = "2b9a7b1f726fb86216dbd2c8321eabe0221dbd5b1be81c18e1cb53811b104758"
    "commons-lang3-3.22.0.jar" = "2ea88052c8662bf51874f4159467ba24b040b22dfd54d2596e11936896c76192"
    "commons-codec-1.19.0.jar" = "5c3881e4f556855e9c532927ee0c9dfde94cc66760d5805c031a59887070af5f"
    "xz-1.13.jar" = "f70ae2e4063c125d2eba65752e166445239162ba8f0cdc60230a08c1b6902e2c"
    # PdfBox-Android reads text, forms, passwords and page boxes in PDFs (Apache 2.0).
    "pdfbox-android-2.0.27.0.aar" = "30277f879cfd571db2a137582c95516a0d4ea6778e945519bc58ca93d57d88c7"
    # bundletool builds the .aab for Google Play (build.ps1 -AppBundle). It lives in
    # tools/ rather than libs/ so it never lands in the app's class path.
    "bundletool-all-1.18.1.jar" = "675786493983787ffa11550bdb7c0715679a44e1643f3ff980a529e9c822595c"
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
    @{ path = "androidx/annotation/annotation-jvm/1.11.0/annotation-jvm-1.11.0.jar" },
    @{ path = "androidx/collection/collection-jvm/1.7.0/collection-jvm-1.7.0.jar" },
    @{ path = "androidx/exifinterface/exifinterface/1.4.2/exifinterface-1.4.2.aar" },
    @{ path = "androidx/core/core/1.20.0/core-1.20.0.aar" }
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
    "com/google/guava/guava/33.8.0-android/guava-33.8.0-android.jar",
    "com/wireguard/android/tunnel/1.0.20230706/tunnel-1.0.20230706.aar",
    "com/github/junrar/junrar/8.1.2/junrar-8.1.2.jar",
    "org/slf4j/slf4j-api/2.0.17/slf4j-api-2.0.17.jar",
    "org/slf4j/slf4j-nop/2.0.17/slf4j-nop-2.0.17.jar",
    "org/apache/commons/commons-compress/1.28.0/commons-compress-1.28.0.jar",
    "commons-io/commons-io/2.22.0/commons-io-2.22.0.jar",
    "org/apache/commons/commons-lang3/3.22.0/commons-lang3-3.22.0.jar",
    "commons-codec/commons-codec/1.19.0/commons-codec-1.19.0.jar",
    "org/tukaani/xz/1.13/xz-1.13.jar",
    "com/tom-roush/pdfbox-android/2.0.27.0/pdfbox-android-2.0.27.0.aar"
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
# bundletool for the App Bundle, checked against the same pins table.
$toolsDir = Join-Path $ProjectDir "tools"
New-Item -ItemType Directory -Force -Path $toolsDir | Out-Null
$bundletool = Join-Path $toolsDir "bundletool-all-1.18.1.jar"
$bundletoolPin = $pins["bundletool-all-1.18.1.jar"]
if (Test-Path $bundletool) {
    Assert-Hash $bundletool $bundletoolPin
    Write-Host "have  bundletool-all-1.18.1.jar"
} else {
    Write-Host "fetch bundletool-all-1.18.1.jar"
    Invoke-WebRequest -Uri "https://github.com/google/bundletool/releases/download/1.18.1/bundletool-all-1.18.1.jar" `
        -OutFile $bundletool -UseBasicParsing -TimeoutSec 600
    Assert-Hash $bundletool $bundletoolPin
}
Write-Host "Libraries ready in $libDir"
