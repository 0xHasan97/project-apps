# Copies the FFmpeg native libraries the app uses for sound files the phone cannot
# decode itself (Dolby E-AC-3 / AC-3, DTS, TrueHD) into lib/arm64-v8a, where build.ps1
# packs them into the APK.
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
$wanted = @("libavcodec.so", "libavformat.so", "libavutil.so", "libswresample.so",
    "libffmpegkit.so", "libffmpegkit_abidetect.so", "libc++_shared.so")

if (Test-Path $aar) {
    $zip = [System.IO.Compression.ZipFile]::OpenRead($aar)
    try {
        foreach ($entry in $zip.Entries) {
            $leaf = [System.IO.Path]::GetFileName($entry.FullName)
            if ($entry.FullName -ne "jni/$Abi/$leaf") { continue }
            if ($wanted -notcontains $leaf) { continue }
            [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $out $leaf), $true)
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
