# Checks the pinned library files on disk against the SHA-256 pins in fetch-libs.ps1
# and fetch-native.ps1. Missing files are fine (CI fetches them); a file that exists
# with a different hash fails the check.
#
# Usage:
#   ./check-libs.ps1
#   ./check-libs.ps1 -NativeSource "D:\path\ffmpeg-android"

param(
    [string]$ProjectDir = $PSScriptRoot,
    [string]$NativeSource = "D:\1. Ai\chat\ffmpeg-android"
)

$ErrorActionPreference = "Stop"
$root = (Resolve-Path $ProjectDir).Path
$script:bad = 0
$script:checked = 0
$script:missing = 0

function Check-File([string]$Path, [string]$Expected, [string]$Label) {
    if (-not (Test-Path -LiteralPath $Path)) {
        Write-Host "missing $Label"
        $script:missing++
        return
    }
    $actual = (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
    $script:checked++
    if ($actual -ne $Expected.ToLowerInvariant()) {
        Write-Host "MISMATCH $Label"
        $script:bad++
    } else {
        Write-Host "ok $Label"
    }
}

# 1. Pins table in fetch-libs.ps1: "name.jar" = "sha256" and "name.aar" = "sha256".
$libsText = Get-Content (Join-Path $root "fetch-libs.ps1") -Raw
$pins = @{}
foreach ($m in [regex]::Matches($libsText, '"([A-Za-z0-9._-]+\.(?:jar|aar))"\s*=\s*"([0-9a-fA-F]{64})"')) {
    $pins[$m.Groups[1].Value] = $m.Groups[2].Value
}
if ($pins.Count -lt 20) {
    throw "Could not read the pins table from fetch-libs.ps1 (found $($pins.Count) pins)"
}
$libDir = Join-Path $root "libs"
$toolsDir = Join-Path $root "tools"
foreach ($name in ($pins.Keys | Sort-Object)) {
    if ($name -like "bundletool-*") {
        Check-File (Join-Path $toolsDir $name) $pins[$name] $name
    } else {
        Check-File (Join-Path $libDir $name) $pins[$name] $name
    }
}

# 2. Pins in fetch-native.ps1: $hashes map for the .so files and $aarSha256 for the AAR.
$nativePath = Join-Path $root "fetch-native.ps1"
if (Test-Path $nativePath) {
    $nativeText = Get-Content $nativePath -Raw
    $soPins = @{}
    foreach ($m in [regex]::Matches($nativeText, '"(lib[A-Za-z0-9_+.-]+\.so)"\s*=\s*"([0-9a-fA-F]{64})"')) {
        $soPins[$m.Groups[1].Value] = $m.Groups[2].Value
    }
    $abi = "arm64-v8a"
    $abiMatch = [regex]::Match($nativeText, '\$Abi\s*=\s*"([^"]+)"')
    if ($abiMatch.Success) {
        $abi = $abiMatch.Groups[1].Value
    }
    foreach ($name in ($soPins.Keys | Sort-Object)) {
        Check-File (Join-Path $root "lib/$abi/$name") $soPins[$name] $name
    }
    $aarMatch = [regex]::Match($nativeText, '\$aarSha256\s*=\s*"([0-9a-fA-F]{64})"')
    $aarNameMatch = [regex]::Match($nativeText, '\$aar\s*=\s*Join-Path \$Source\s+"([^"]+)"')
    if ($aarMatch.Success -and $aarNameMatch.Success) {
        $aarName = $aarNameMatch.Groups[1].Value
        Check-File (Join-Path $NativeSource $aarName) $aarMatch.Groups[1].Value $aarName
    }
}

Write-Host "checked $script:checked file(s), $script:missing missing, $script:bad mismatch(es)"
if ($script:bad -gt 0) {
    Write-Host "Library hash check failed" -ForegroundColor Red
    exit 1
}
Write-Host "All library hashes match" -ForegroundColor Green
