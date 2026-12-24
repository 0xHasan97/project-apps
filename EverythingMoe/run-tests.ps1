# Plain-Java tests for the helpers that do not need Android. Runs under Windows PowerShell
# and PowerShell 7: every external command gets one splat array, never a comma list.
#
# Usage:
#   ./EverythingMoe/run-tests.ps1

param(
    [string]$ProjectDir = $PSScriptRoot
)

$ErrorActionPreference = "Stop"
$root = (Resolve-Path $ProjectDir).Path
$app = Join-Path $root "src/com/everythingmoe/app"
$tests = Join-Path $root "tests/com/everythingmoe/app"
$out = Join-Path $root "tests/build"

$javaCmd = Get-Command java -ErrorAction SilentlyContinue
$javacCmd = Get-Command javac -ErrorAction SilentlyContinue
if (-not $javaCmd -or -not $javacCmd) {
    throw "java and javac must be on PATH (or set JAVA_HOME)"
}

if (Test-Path $out) {
    Remove-Item -Recurse -Force $out
}
New-Item -ItemType Directory -Force -Path $out | Out-Null

$sources = @(
    (Join-Path $app "MyFilesUtil.java"),
    (Join-Path $app "MediaFile.java"),
    (Join-Path $app "RequireDigest.java"),
    (Join-Path $app "UpdateNotes.java"),
    (Join-Path $app "CsvTable.java"),
    (Join-Path $tests "MediaFiles.java"),
    (Join-Path $tests "TestMain.java")
)
$compileArgs = @("-d", $out) + $sources
& $javacCmd.Source @compileArgs
if ($LASTEXITCODE -ne 0) {
    throw "tests did not compile"
}
$runArgs = @("-cp", $out, "com.everythingmoe.app.TestMain")
& $javaCmd.Source @runArgs
if ($LASTEXITCODE -ne 0) {
    throw "tests failed"
}
Write-Host "All tests passed" -ForegroundColor Green
