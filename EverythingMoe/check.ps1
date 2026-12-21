# Fast project checks that do not need an Android device. Runs in CI before the build.
#
# Usage:
#   ./EverythingMoe/check.ps1

param(
    [string]$ProjectDir = $PSScriptRoot
)

$ErrorActionPreference = "Stop"
$root = (Resolve-Path $ProjectDir).Path
$repo = Split-Path $root -Parent
$app = Join-Path $root "src/com/everythingmoe/app"
$failed = 0

function Fail([string]$Message) {
    Write-Host "FAIL  $Message" -ForegroundColor Red
    $script:failed++
}

function Pass([string]$Message) {
    Write-Host "ok    $Message"
}

function Assert-True([bool]$Condition, [string]$Message) {
    if ($Condition) { Pass $Message } else { Fail $Message }
}

# 1. PowerShell scripts parse cleanly.
foreach ($script in @("build.ps1", "fetch-libs.ps1", "fetch-native.ps1", "check.ps1")) {
    $path = Join-Path $root $script
    $tokens = $null
    $errors = $null
    [System.Management.Automation.Language.Parser]::ParseFile($path, [ref]$tokens, [ref]$errors) | Out-Null
    Assert-True ($errors.Count -eq 0) "$script parses"
}

# 2. Manifest and XML resources are valid and keep the hardening switches.
$manifestPath = Join-Path $root "AndroidManifest.xml"
[xml]$manifest = Get-Content $manifestPath -Raw
$xml = Get-Content $manifestPath -Raw
Assert-True ($xml -match 'usesCleartextTraffic="false"') "manifest blocks cleartext traffic"
Assert-True ($xml -notmatch 'RECEIVE_BOOT_COMPLETED') "manifest has no unused boot receiver permission"
Assert-True ($xml -match 'fullBackupContent="@xml/backup_rules"') "manifest excludes prefs from full backup"
Assert-True ($xml -match 'dataExtractionRules="@xml/data_extraction_rules"') "manifest excludes prefs from data extraction"
foreach ($res in @("res/xml/backup_rules.xml", "res/xml/data_extraction_rules.xml")) {
    try {
        [xml](Get-Content (Join-Path $root $res) -Raw) | Out-Null
        Pass "$res is valid XML"
    } catch {
        Fail "$res is not valid XML: $($_.Exception.Message)"
    }
}
$backupText = Get-Content (Join-Path $root "res/xml/backup_rules.xml") -Raw
foreach ($dom in @("sharedpref", "file", "database", "external")) {
    Assert-True ($backupText -match "domain=`"$dom`"\s+path=`"\.`"") "backup_rules.xml excludes $dom"
}
$extractionText = Get-Content (Join-Path $root "res/xml/data_extraction_rules.xml") -Raw
$cloudPart = [regex]::Match($extractionText, '(?s)<cloud-backup>(.*?)</cloud-backup>').Groups[1].Value
$transferPart = [regex]::Match($extractionText, '(?s)<device-transfer>(.*?)</device-transfer>').Groups[1].Value
foreach ($dom in @("sharedpref", "file", "database", "external")) {
    Assert-True ($cloudPart -match "domain=`"$dom`"\s+path=`"\.`"") "cloud backup excludes $dom"
    Assert-True ($transferPart -match "domain=`"$dom`"\s+path=`"\.`"") "device transfer excludes $dom"
}
if ($xml -match 'android:enableOnBackInvokedCallback="true"') {
    $bars = Get-Content (Join-Path $app "SystemBars.java") -Raw
    Assert-True ($bars -match 'installBack') "SystemBars bridges predictive back to onBackPressed"
}

# 3. No mixed content or cleartext left in WebView code.
$alwaysMixed = Get-ChildItem $app -Filter *.java |
    Select-String -Pattern 'MIXED_CONTENT_ALWAYS_ALLOW' -SimpleMatch
Assert-True ($alwaysMixed.Count -eq 0) "no WebView allows mixed content"
$userscripts = Get-Content (Join-Path $app "Userscripts.java") -Raw
Assert-True (-not ($userscripts -match 'EMApp\.download')) "userscripts do not call the EMApp download bridge"
Assert-True ($userscripts -match 'allowedRequireUrl') "userscript @require hosts are allowlisted"

# 4. Built-in userscript pins match the files shipped in the APK.
$builtinSource = Get-Content (Join-Path $app "BuiltinScripts.java") -Raw
$pairs = [regex]::Matches($builtinSource, '(?s)new Builtin\("[^"]+",\s*"([^"]+)",.*?"([0-9a-f]{64})"\)')
Assert-True ($pairs.Count -eq 6) "six built-in script hashes are pinned (found $($pairs.Count))"
foreach ($match in $pairs) {
    $asset = $match.Groups[1].Value
    $expected = $match.Groups[2].Value.ToLowerInvariant()
    $assetPath = Join-Path $root "assets/$asset"
    if (-not (Test-Path $assetPath)) {
        Fail "missing built-in script asset $asset"
        continue
    }
    $actual = (Get-FileHash -Algorithm SHA256 -Path $assetPath).Hash.ToLowerInvariant()
    Assert-True ($actual -eq $expected) "built-in hash matches $asset"
}

# 5. Library and native pins in the fetch scripts match their files.
$fetchLibs = Get-Content (Join-Path $root "fetch-libs.ps1") -Raw
$pins = [regex]::Matches($fetchLibs, '"([A-Za-z0-9_.\-]+\.(?:jar|aar))"\s*=\s*"([0-9a-f]{64})"')
Assert-True ($pins.Count -ge 15) "fetch-libs.ps1 pins every artifact (found $($pins.Count))"
foreach ($match in $pins) {
    $name = $match.Groups[1].Value
    $expected = $match.Groups[2].Value.ToLowerInvariant()
    $path = Join-Path $root "libs/$name"
    if (Test-Path $path) {
        $actual = (Get-FileHash -Algorithm SHA256 -Path $path).Hash.ToLowerInvariant()
        Assert-True ($actual -eq $expected) "library hash matches $name"
    }
}
$fetchNative = Get-Content (Join-Path $root "fetch-native.ps1") -Raw
Assert-True ($fetchNative -match 'aarSha256\s*=\s*"[0-9a-f]{64}"') "fetch-native.ps1 pins the FFmpeg AAR"
Assert-True ($fetchNative -match 'Assert-Hash') "fetch-native.ps1 verifies hashes"

# 6. Toolbox manifest and marker support are present.
$toolbox = Get-Content (Join-Path $app "OfflineToolbox.java") -Raw
Assert-True ($toolbox -match 'toolbox-manifest\.json') "toolbox reads a version/hash manifest"
Assert-True ($toolbox -match 'installedMarker') "toolbox reads its .installed marker"
Assert-True ($toolbox -match 'webViewMajor') "toolbox checks the WebView Chromium version"
Assert-True ($toolbox -match 'freeBytes') "toolbox checks free space before download"

# 7. JSON assets parse.
try {
    Get-Content (Join-Path $root "assets/sites.json") -Raw | ConvertFrom-Json | Out-Null
    Pass "assets/sites.json parses"
} catch {
    Fail "assets/sites.json is invalid: $($_.Exception.Message)"
}

# 8. The signing keystore is not tracked by git.
if (Test-Path (Join-Path $repo ".git")) {
    $tracked = & git -C $repo ls-files "EverythingMoe/keystore/*.jks" 2>$null
    Assert-True ([string]::IsNullOrWhiteSpace(($tracked -join ""))) "no keystore is committed"
}

# 9. Shrinker, shared resources and the opt-in broad-storage gate.
$proguard = Join-Path $root "proguard-rules.pro"
Assert-True (Test-Path $proguard) "proguard-rules.pro exists"
if (Test-Path $proguard) {
    $rules = Get-Content $proguard -Raw
    foreach ($keep in @("com.everythingmoe.app.**", "com.wireguard.**", "com.arthenica.**", "androidx.media3.**")) {
        Assert-True ($rules.Contains($keep)) "proguard rules keep $keep"
    }
}
$buildText = Get-Content (Join-Path $root "build.ps1") -Raw
Assert-True ($buildText -match 'com\.android\.tools\.r8\.R8') "build.ps1 runs R8"
Assert-True ($buildText -match 'proguard-rules\.pro') "build.ps1 passes proguard-rules.pro to R8"

$stringsPath = Join-Path $root "res/values/strings.xml"
Assert-True (Test-Path $stringsPath) "res/values/strings.xml exists"
if (Test-Path $stringsPath) {
    [xml]$strings = Get-Content $stringsPath -Raw
    $names = @($strings.resources.string | ForEach-Object { $_.name })
    Assert-True ($names -contains "app_name") "strings.xml defines app_name"
    $uiText = Get-Content (Join-Path $app "Ui.java") -Raw
    $used = [regex]::Matches($uiText, 'R\.string\.([A-Za-z0-9_]+)') | ForEach-Object { $_.Groups[1].Value } | Select-Object -Unique
    $missing = @($used | Where-Object { $names -notcontains $_ })
    Assert-True ($missing.Count -eq 0) "every R.string key used by Ui.java exists (missing: $($missing -join ', '))"
    $allUsed = Get-ChildItem $app -Recurse -Filter *.java |
        Select-String -Pattern 'R\.string\.([A-Za-z0-9_]+)' -AllMatches |
        ForEach-Object { $_.Matches } | ForEach-Object { $_.Groups[1].Value } | Select-Object -Unique
    $allMissing = @($allUsed | Where-Object { $names -notcontains $_ })
    Assert-True ($allMissing.Count -eq 0) "every R.string key used in Java exists (missing: $($allMissing -join ', '))"
    $bnPath = Join-Path $root "res/values-bn/strings.xml"
    if (Test-Path $bnPath) {
        try {
            [xml]$bn = Get-Content $bnPath -Raw
            $bnNames = @($bn.resources.string | ForEach-Object { $_.name })
            $bnMissing = @($bnNames | Where-Object { $names -notcontains $_ })
            Assert-True ($bnMissing.Count -eq 0) "every Bangla string key exists in the default file (extra: $($bnMissing -join ', '))"
            Pass "res/values-bn/strings.xml has $($bnNames.Count) Bangla strings"
        } catch {
            Fail "values-bn/strings.xml is not valid XML: $($_.Exception.Message)"
        }
    }
}
Assert-True ($xml -match 'android:label="@string/app_name"') "manifest uses the app_name resource"
Assert-True ($xml -match 'android:supportsRtl="true"') "manifest declares RTL support"

# Raw worker threads stay in one factory so every worker is a named daemon.
$rawThreads = Get-ChildItem $app -Recurse -Filter *.java |
    Where-Object { $_.Name -ne "Bg.java" } |
    Select-String -Pattern 'new\s+Thread\s*\('
Assert-True ($rawThreads.Count -eq 0) "no raw new Thread() outside Bg.java (found $($rawThreads.Count))"
# All-files access is off by default and the folder screens respect the setting.
$extrasText = Get-Content (Join-Path $app "Extras.java") -Raw
Assert-True ($extrasText -match 'getBoolean\("allFilesEnabled",\s*false\)') "all-files browser defaults to off"
$folderText = Get-Content (Join-Path $app "FolderBrowser.java") -Raw
Assert-True ($folderText -match 'allFilesEnabled\(') "FolderBrowser respects the all-files setting"
$mediaFilesText = Get-Content (Join-Path $app "MediaFilesActivity.java") -Raw
Assert-True ($mediaFilesText -match 'allFilesEnabled\(') "MediaFilesActivity respects the all-files setting"
Assert-True ($mediaFilesText -match 'ACTION_OPEN_DOCUMENT_TREE') "MediaFilesActivity offers the system folder picker"

# 10. Updater: a missing digest blocks the update, versionName is compared, key change has a screen.
$updater = Get-Content (Join-Path $app "AppUpdater.java") -Raw
Assert-True ($updater -match 'VERIFY_DIGEST_MISSING') "updater blocks a release without a SHA-256 digest"
Assert-True ($updater -notmatch 'release\.digest != null && release\.digest\.startsWith') "updater does not skip a missing digest"
Assert-True ($updater -match 'archive\.versionName') "updater compares the APK versionName with the release"
Assert-True ($updater -match 'VERIFY_SIGNER' -and $updater -match 'showKeyChanged') "updater has a signer-change screen"
Assert-True ($updater -match 'releases/tag/v') "signer-change screen can open the release page"
Assert-True ($updater -match 'maybeShowKeyNotice' -and $updater -match 'OLD_KEY_LAST_CODE = 152') "one-time key notice applies to builds up to 1.152 only"
$homeText = Get-Content (Join-Path $app "HomeActivity.java") -Raw
Assert-True ($homeText -match 'maybeShowKeyNotice') "home screen shows the one-time key notice"

# 11. Shared Bg pools, byte-capped Icons caches, ETag + single-flight icon fetch, no WebSQL flag.
$bgText = Get-Content (Join-Path $app "Bg.java") -Raw
foreach ($pool in @("IO", "IMAGE", "SINGLE_IO", "COMPUTE")) {
    Assert-True ($bgText -match "ExecutorService $pool\b") "Bg.java defines the $pool pool"
}
Assert-True ($bgText -match 'setDaemon\(true\)') "Bg.java threads are daemons"
Assert-True ($bgText -match 'static void io\(' -and $bgText -match 'static void image\(') "Bg.java exposes io() and image() helpers"
$strayExecutors = Get-ChildItem $app -Recurse -Filter *.java |
    Where-Object { $_.Name -ne "Bg.java" -and $_.Name -ne "DnsVpnService.java" } |
    Select-String -Pattern 'Executors\.new'
Assert-True ($strayExecutors.Count -eq 0) "no Executors.new outside Bg.java and DnsVpnService.java (found $($strayExecutors.Count))"
$iconsText = Get-Content (Join-Path $app "Icons.java") -Raw
$sizeOfCount = [regex]::Matches($iconsText, 'protected int sizeOf\(').Count
Assert-True ($sizeOfCount -ge 3) "Icons caches are capped by bytes (sizeOf overrides: $sizeOfCount)"
Assert-True ($iconsText -notmatch 'LruCache<String, Bitmap>\(\d+\)') "no Icons cache is sized by entry count"
Assert-True ($iconsText -match 'If-None-Match' -and $iconsText -match 'If-Modified-Since') "icon fetch sends conditional headers"
Assert-True ($iconsText -match 'putIfAbsent' -and $iconsText -match 'status == 304') "icon fetch has single-flight and 304 reuse"
Assert-True ($iconsText -notmatch 'Executors\.') "Icons.java uses the shared Bg pools"
$webSetupText = Get-Content (Join-Path $app "WebSetup.java") -Raw
Assert-True ($webSetupText -notmatch 'setDatabaseEnabled') "WebSetup.java has no dead WebSQL flag"

# 12. Shared Scan helper, off-thread scans, debounced search, catalog warm, deferred sync.
$scanPath = Join-Path $app "Scan.java"
Assert-True (Test-Path $scanPath) "Scan.java exists"
if (Test-Path $scanPath) {
    $scanText = Get-Content $scanPath -Raw
    Assert-True ($scanText -match 'AtomicInteger') "Scan.java drops stale results with a generation counter"
    Assert-True ($scanText -match 'Bg\.single') "Scan.java runs on the shared Bg queue"
}
$myFilesText = Get-Content (Join-Path $app "MyFilesActivity.java") -Raw
Assert-True ($myFilesText -match 'new Scan<' -and $myFilesText -match 'entryScan\.start\(') "MyFilesActivity scans the file index off the UI thread"
Assert-True ($myFilesText -match 'photoScan\.start\(') "MyFilesActivity scans photos off the UI thread"
Assert-True ($myFilesText -match 'SEARCH_DELAY_MS = 180' -and $myFilesText -match 'postDelayed\(searchTick') "MyFilesActivity debounces the search field"
$mediaText = Get-Content (Join-Path $app "MediaLibraryActivity.java") -Raw
Assert-True ($mediaText -match 'new Scan<' -and $mediaText -match 'scan\.start\(') "MediaLibraryActivity scans off the UI thread"
Assert-True ($mediaText -notmatch 'items = MediaItem\.scan') "MediaLibraryActivity never scans on the UI thread"
Assert-True ($mediaText -match 'SEARCH_DELAY_MS = 180' -and $mediaText -match 'postDelayed\(searchTick') "MediaLibraryActivity debounces the search field"
$catalogText = Get-Content (Join-Path $app "Catalog.java") -Raw
Assert-True ($catalogText -match 'static void warm\(') "Catalog has a background warm-up"
$moeAppText = Get-Content (Join-Path $app "MoeApp.java") -Raw
Assert-True ($moeAppText -match 'Catalog\.warm\(this\)') "MoeApp warms the catalog"
Assert-True ($moeAppText -match 'postDelayed\(' -and $moeAppText -match '1500L') "MoeApp defers Sync and DriveSync scheduling"
Assert-True ($moeAppText -notmatch '(?m)^\s*Sync\.schedule\(this\);') "Sync.schedule is not called straight from onCreate"

if ($failed -gt 0) {
    Write-Host "$failed check(s) failed" -ForegroundColor Red
    exit 1
}
Write-Host "All checks passed" -ForegroundColor Green
