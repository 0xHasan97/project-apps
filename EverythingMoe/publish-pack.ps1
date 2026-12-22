# Writes a pack manifest for a zip and, with -Upload, puts the zip and the manifest on a GitHub release.
#   ./publish-pack.ps1 -Zip packs/lists.zip -Version 378 -Url https://github.com/0xHasan97/project-apps/releases/download/packs-1/lists.zip
#   ./publish-pack.ps1 -Zip packs/lists.zip -Version 378 -Url ... -Upload
# A toolbox zip must hold index.html and assets/; a list pack must hold ads.txt, trackers.txt and cosmetic.css.
param(
    [Parameter(Mandatory = $true)][string]$Zip,
    [Parameter(Mandatory = $true)][int]$Version,
    [Parameter(Mandatory = $true)][string]$Url,
    [string]$Manifest = "",
    [string]$Repo = "0xHasan97/project-apps",
    [switch]$Upload
)

$ErrorActionPreference = "Stop"
if ($Version -lt 1) { throw "Version must be 1 or higher" }
if (-not (Test-Path $Zip)) { throw "Zip not found: $Zip" }
if ($Url -notmatch '^https://github\.com/[^/]+/[^/]+/releases/download/[^/]+/[^/]+$') {
    throw "Url must be a release asset link: https://github.com/<owner>/<repo>/releases/download/<tag>/<file>"
}
$fullZip = (Resolve-Path $Zip).Path
if ($Manifest.Length -eq 0) {
    $name = [IO.Path]::GetFileName($fullZip).ToLowerInvariant()
    if ($name.StartsWith("toolbox")) {
        $Manifest = Join-Path ([IO.Path]::GetDirectoryName($fullZip)) "toolbox-manifest.json"
    } elseif ($name.StartsWith("lists")) {
        $Manifest = Join-Path ([IO.Path]::GetDirectoryName($fullZip)) "lists-manifest.json"
    } else {
        throw "Pass -Manifest for a zip that is not toolbox-*.zip or lists-*.zip"
    }
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [IO.Compression.ZipFile]::OpenRead($fullZip)
try {
    $entries = @($archive.Entries | Where-Object {
        $_.Name -ne "" -and -not $_.FullName.StartsWith("__MACOSX/") })
} finally {
    $archive.Dispose()
}
$names = @($entries | ForEach-Object { $_.FullName })
$files = $entries.Count
$unpacked = [long](($entries | Measure-Object -Property Length -Sum).Sum)
if ($files -lt 1) { throw "The zip has no files" }
$isLists = ($names -contains "ads.txt") -and ($names -contains "trackers.txt")
if ($isLists) {
    foreach ($required in @("ads.txt", "trackers.txt", "cosmetic.css")) {
        if ($names -notcontains $required) { throw "List pack is missing $required" }
    }
} else {
    if ($names -notcontains "index.html") { throw "Toolbox zip is missing index.html" }
    $hasAssets = @($names | Where-Object { $_.StartsWith("assets/") }).Count -gt 0
    if (-not $hasAssets) { throw "Toolbox zip is missing the assets folder" }
}
$hash = (Get-FileHash -Algorithm SHA256 -Path $fullZip).Hash.ToLowerInvariant()
$bytes = (Get-Item $fullZip).Length
$json = '{"schema":1,"version":' + $Version + ',"bytes":' + $bytes + ',"sha256":"' + $hash +
    '","url":"' + $Url + '","files":' + $files + ',"unpacked":' + $unpacked + '}'
[IO.File]::WriteAllText($Manifest, $json, (New-Object System.Text.UTF8Encoding($false)))
Write-Host $json
if ($Upload) {
    $tag = ($Url -split "/releases/download/")[1].Split("/")[0]
    if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw "The GitHub CLI (gh) is needed for -Upload" }
    & gh release upload $tag $fullZip $Manifest --repo $Repo --clobber
    if ($LASTEXITCODE -ne 0) { throw "gh release upload failed" }
    Write-Host "Uploaded to release $tag"
}
