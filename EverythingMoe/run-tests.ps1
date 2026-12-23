# Plain-Java tests for the app logic that does not need an Android device.
# Compiles the tested classes with javac against android.jar (types only) and the
# small shims under tests/shims, then runs com.everythingmoe.app.Tests on the JVM.
#
# Usage:
#   ./EverythingMoe/run-tests.ps1
#
# check.ps1 calls this script, so a failed test fails the checks too.

param(
    [string]$ProjectDir = $PSScriptRoot
)

$ErrorActionPreference = "Stop"
$root = (Resolve-Path $ProjectDir).Path
$tests = Join-Path $root "tests"

function Find-JdkTool([string]$Name) {
    if ($env:JAVA_HOME) {
        $candidate = Join-Path $env:JAVA_HOME "bin/$Name.exe"
        if (Test-Path $candidate) { return $candidate }
        $plain = Join-Path $env:JAVA_HOME "bin/$Name"
        if (Test-Path $plain) { return $plain }
    }
    $cmd = Get-Command $Name -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    throw "Could not find $Name. Set JAVA_HOME to a JDK 17 folder."
}

function Find-AndroidJar {
    $roots = @()
    if ($env:ANDROID_HOME) { $roots += $env:ANDROID_HOME }
    if ($env:ANDROID_SDK_ROOT) { $roots += $env:ANDROID_SDK_ROOT }
    if ($env:LOCALAPPDATA) { $roots += (Join-Path $env:LOCALAPPDATA "Android/Sdk") }
    $roots += "C:/tools/androidbuild/sdk"
    foreach ($sdk in $roots) {
        $platforms = Join-Path $sdk "platforms"
        if (-not (Test-Path $platforms)) { continue }
        $preferred = Join-Path $platforms "android-36/android.jar"
        if (Test-Path $preferred) { return $preferred }
        $any = Get-ChildItem $platforms -Filter "android.jar" -Recurse -ErrorAction SilentlyContinue |
            Sort-Object FullName -Descending | Select-Object -First 1
        if ($any) { return $any.FullName }
    }
    throw "Could not find android.jar. Set ANDROID_HOME to an Android SDK with platform 36."
}

$javac = Find-JdkTool "javac"
$java = Find-JdkTool "java"
$androidJar = Find-AndroidJar

$work = Join-Path ([System.IO.Path]::GetTempPath()) ("everythingmoe-tests-" + [Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Force -Path $work | Out-Null
try {
    $shimsDir = Join-Path $work "shims"
    $shimsBin = Join-Path $work "shims-bin"
    $genDir = Join-Path $work "gen"
    $binDir = Join-Path $work "bin"
    $libDir = Join-Path $work "libs"
    New-Item -ItemType Directory -Force -Path $shimsBin, $genDir, $binDir, $libDir | Out-Null

    # 1. Test shims: android.util.Base64 and org.json. They come before android.jar on
    # every classpath, so the tests get working code where android.jar only stubs.
    $shimSources = @(Get-ChildItem (Join-Path $tests "shims") -Recurse -Filter *.java | ForEach-Object { $_.FullName })
    $shimArgs = @("--release", "8", "-nowarn", "-d", $shimsBin) + $shimSources
    & $javac $shimArgs
    if ($LASTEXITCODE -ne 0) { throw "javac failed on the test shims" }

    # 2. Stub R.java: only the field names the app sources use. Their values do not
    # matter on the JVM; they only give javac the symbols aapt2 would generate.
    $rFields = @{ string = New-Object System.Collections.Generic.HashSet[string]; drawable = New-Object System.Collections.Generic.HashSet[string]; mipmap = New-Object System.Collections.Generic.HashSet[string]; style = New-Object System.Collections.Generic.HashSet[string]; attr = New-Object System.Collections.Generic.HashSet[string] }
    $srcText = (Get-ChildItem (Join-Path $root "src") -Recurse -Filter *.java | ForEach-Object { [System.IO.File]::ReadAllText($_.FullName) }) -join "`n"
    foreach ($m in [regex]::Matches($srcText, '\bR\.(string|drawable|mipmap|style|attr)\.([A-Za-z0-9_]+)')) {
        [void]$rFields[$m.Groups[1].Value].Add($m.Groups[2].Value)
    }
    $rPath = Join-Path $genDir "com/everythingmoe/app"
    New-Item -ItemType Directory -Force -Path $rPath | Out-Null
    $r = New-Object System.Text.StringBuilder
    [void]$r.AppendLine("package com.everythingmoe.app;")
    [void]$r.AppendLine("public final class R {")
    $id = 0x7f010000
    foreach ($kind in @("attr", "drawable", "mipmap", "string", "style")) {
        [void]$r.AppendLine("    public static final class $kind {")
        foreach ($name in ($rFields[$kind] | Sort-Object)) {
            [void]$r.AppendLine("        public static final int $name = $id;")
            $id++
        }
        [void]$r.AppendLine("    }")
    }
    [void]$r.AppendLine("}")
    [System.IO.File]::WriteAllText((Join-Path $rPath "R.java"), $r.ToString(), (New-Object System.Text.UTF8Encoding($false)))

    # 3. Library jars: android.jar types plus the plain jars and unpacked AAR classes.jar.
    $libCp = @($androidJar)
    $libsPath = Join-Path $root "libs"
    if (Test-Path $libsPath) {
        foreach ($jar in Get-ChildItem $libsPath -Filter *.jar) { $libCp += $jar.FullName }
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        foreach ($aar in Get-ChildItem $libsPath -Filter *.aar) {
            $out = Join-Path $libDir $aar.BaseName
            New-Item -ItemType Directory -Force -Path $out | Out-Null
            try {
                $zip = [System.IO.Compression.ZipFile]::OpenRead($aar.FullName)
                try {
                    foreach ($entry in $zip.Entries) {
                        if ($entry.FullName -ne "classes.jar") { continue }
                        $target = Join-Path $out "classes.jar"
                        [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $target, $true)
                        $libCp += $target
                    }
                } finally {
                    $zip.Dispose()
                }
            } catch {
                throw "Could not unpack $($aar.Name): $($_.Exception.Message)"
            }
        }
    }
    # Compile against the real android.jar API (its org.json and android.util.Base64
    # are only stubs at run time); the shims are not on the compile classpath.
    $cpText = [string]::Join(";", $libCp)

    # 4. Compile the app sources the same way build.ps1 does for the lite build
    # (shared sources plus the lite flavour folder, with the stub R.java), then the
    # tests. javac needs every source present because some classes live inside
    # another class's file (for example ZoomPhoto in PhotoViewerActivity.java).
    $appSources = @(Get-ChildItem (Join-Path $root "src") -Recurse -Filter *.java |
        Where-Object { $_.FullName -notmatch '\\app\\(lite|full)\\' } |
        ForEach-Object { $_.FullName })
    $appSources += @(Get-ChildItem (Join-Path $root "src/com/everythingmoe/app/lite") -Recurse -Filter *.java |
        ForEach-Object { $_.FullName })
    $appSources += @(Get-ChildItem $genDir -Recurse -Filter *.java | ForEach-Object { $_.FullName })
    $testSources = @(Get-ChildItem $tests -Filter *.java | ForEach-Object { $_.FullName })
    $testArgs = @("--release", "8", "-nowarn", "-classpath", $cpText, "-d", $binDir) + $appSources + $testSources
    & $javac $testArgs
    if ($LASTEXITCODE -ne 0) { throw "javac failed on the tests" }

    # 5. Run them. android.jar stays on the classpath only so types load; the JVM
    # fails a test the moment it calls a stub that should not be reachable.
    $runCp = [string]::Join(";", @($binDir, $shimsBin, $androidJar) + ($libCp | Select-Object -Skip 1))
    & $java "-cp", $runCp, "com.everythingmoe.app.Tests"
    if ($LASTEXITCODE -ne 0) { throw "plain-Java tests failed" }
} finally {
    Remove-Item -Recurse -Force $work -ErrorAction SilentlyContinue
}
