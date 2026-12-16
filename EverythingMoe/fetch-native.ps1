# Copies the FFmpeg native libraries the app uses for sound files the phone cannot
# decode itself (Dolby E-AC-3 / AC-3, DTS, TrueHD) into lib/arm64-v8a, where build.ps1
# packs them into the APK. The source AAR and every extracted .so are hash-pinned.
#
#   ./fetch-native.ps1                       # defaults to ..\..\ffmpeg-android
#   ./fetch-native.ps1 -Source "D:\path\ffmpeg-android"
#
# Only the arm64-v8a libraries are shipped: every phone this app targets is 64-bit ARM.
# Source: dev.ffmpegkit-maintained:ffmpeg-kit-full:8.1.7 (FFmpeg n8.1.2, minSdk 24).
param(
    [string]$Source = "D:\1. Ai\chat\ffmpeg-android",
    [string]$Abi = "arm64-v8a"
)

$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.IO.Compression.FileSystem

$target = Join-Path $PSScriptRoot "lib"
$out = Join-Path $target $Abi
New-Item -ItemType Directory -Force -Path $out | Out-Null

$aar = Join-Path $Source "ffmpeg-kit-full-8.1.7.aar"
$aarSha256 = "c3cbc81d498175fd2aa69ee2dfe7dafbf519052a96283c2568fe5b3b16618456"
$hashes = @{
    "libavcodec.so" = "9e481707d5fadd0e18f3245215170b68c5047334999fd489d383bc87a037dc92"
    "libavformat.so" = "cfbb8acb373c44eadb2c846cc84308fba9aef5d9b07a17b6ed98444b394c4bb6"
    "libavutil.so" = "267ac0c8318af8884eebf0e73af8af93ac19c6af0f72db0022cb172e2efe0f70"
    "libswresample.so" = "3c3afcd1147280376de4f7d8eeadb6aeffbd9555e428c6f26c97ffa6f2b658b5"
    "libffmpegkit.so" = "4e730f5faff7a7a3e1a39d5f973cf3aebdb3a228e1e5e92909a4667d89fceef8"
    "libffmpegkit_abidetect.so" = "030c021a9bf4320403b63d53d3706dfb86bf299a63ea6f5a779909cf9670294c"
    "libc++_shared.so" = "f9992c4ba6b7c5a716e3a202fceb1ce029d6a2b0605838ac6b3219f489dd7970"
}
$wanted = @("libavcodec.so", "libavformat.so", "libavutil.so", "libswresample.so",
    "libffmpegkit.so", "libffmpegkit_abidetect.so", "libc++_shared.so")

function Assert-Hash([string]$Path, [string]$Expected) {
    $actual = (Get-FileHash -Algorithm SHA256 -Path $Path).Hash.ToLowerInvariant()
    if ($actual -ne $Expected) {
        throw "Checksum mismatch for $(Split-Path $Path -Leaf): expected $Expected, got $actual"
    }
}

if (Test-Path $aar) {
    Assert-Hash $aar $aarSha256
    $zip = [System.IO.Compression.ZipFile]::OpenRead($aar)
    try {
        foreach ($entry in $zip.Entries) {
            $leaf = [System.IO.Path]::GetFileName($entry.FullName)
            if ($entry.FullName -ne "jni/$Abi/$leaf") { continue }
            if ($wanted -notcontains $leaf) { continue }
            $dest = Join-Path $out $leaf
            [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $dest, $true)
            Assert-Hash $dest $hashes[$leaf]
            Write-Host "extracted $leaf ($([math]::Round($entry.Length / 1MB, 1)) MB)"
        }
    } finally {
        $zip.Dispose()
    }
} else {
    $extracted = Join-Path $Source $Abi
    if (-not (Test-Path $extracted)) { throw "Neither $aar nor $extracted exists" }
    foreach ($leaf in $wanted) {
        $from = Join-Path $extracted $leaf
        if (Test-Path $from) {
            Assert-Hash $from $hashes[$leaf]
            Copy-Item $from (Join-Path $out $leaf) -Force
            Write-Host "copied $leaf"
        }
    }
}

# The licences travel with the code they cover.
foreach ($licence in @("README.md")) {
    $from = Join-Path $Source $licence
    if (Test-Path $from) { Copy-Item $from (Join-Path $target "FFMPEG-KIT-$licence") -Force }
}

$total = (Get-ChildItem $out | Measure-Object Length -Sum).Sum
Write-Host ""
Write-Host "Native libraries ready in $out ($([math]::Round($total / 1MB, 1)) MB)"
