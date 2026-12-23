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
foreach ($script in @("build.ps1", "fetch-libs.ps1", "fetch-native.ps1", "publish-pack.ps1", "run-tests.ps1", "check.ps1")) {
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
Assert-True ($xml -notmatch 'MANAGE_EXTERNAL_STORAGE') "manifest has no MANAGE_EXTERNAL_STORAGE permission"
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

# 6. Toolbox manifest, WebView gate and the shared PackInstaller.
$toolbox = Get-Content (Join-Path $app "OfflineToolbox.java") -Raw
$packPath = Join-Path $app "PackInstaller.java"
Assert-True (Test-Path $packPath) "PackInstaller.java exists"
Assert-True ($toolbox -match 'toolbox-manifest\.json') "toolbox reads a version/hash manifest"
Assert-True ($toolbox -match 'PackInstaller\.Pack') "toolbox installs through PackInstaller"
Assert-True ($toolbox -match 'webViewMajor') "toolbox checks the WebView Chromium version"
if (Test-Path $packPath) {
    $packInstaller = Get-Content $packPath -Raw
    Assert-True ($packInstaller -match 'installedMarker') "PackInstaller reads its .installed marker"
    Assert-True ($packInstaller -match 'freeBytes') "PackInstaller checks free space before download"
    Assert-True ($packInstaller -match '"Range"' -and $packInstaller -match '"bytes="') "PackInstaller resumes a partial download with a Range request"
    Assert-True ($packInstaller -match '\.part') "PackInstaller keeps a .part file for a resume"
    Assert-True ($packInstaller -match 'SHA-256') "PackInstaller verifies the SHA-256"
    Assert-True ($packInstaller -match '"files"' -and $packInstaller -match '"unpacked"') "PackInstaller reads the manifest files and unpacked fields"
    Assert-True ($packInstaller -match 'manifest\.files' -and $packInstaller -match 'manifest\.unpacked') "PackInstaller checks the file count and unpacked bytes against the manifest"
    Assert-True ($packInstaller -match 'staging' -and $packInstaller -match 'renameTo') "PackInstaller unpacks to staging and swaps the folder"
    Assert-True ($packInstaller -match '\.installed') "PackInstaller writes the .installed marker"
}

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
    # R8 tightening (v1.175): no blanket keep of every app class. Only the application
    # class, the JavaScript bridges, the enum helpers and the bundled libraries stay;
    # manifest components come from the keep rules build.ps1 writes per flavour.
    Assert-True ($rules -notmatch '(?m)^\s*-keep\s+class\s+com\.everythingmoe\.app\.\*\*') "proguard rules do not keep every app class"
    Assert-True ($rules -match '(?m)^-keep class com\.everythingmoe\.app\.MoeApp\s*$') "proguard rules keep the application class"
    Assert-True ($rules -match '(?ms)^-keepclasseswithmembers class \* \{\s*@android\.webkit\.JavascriptInterface <methods>;\s*\}') "proguard rules keep the WebView JavaScript bridges"
    foreach ($keep in @("com.wireguard.**", "com.arthenica.**", "androidx.media3.**", "org.tukaani.**", "org.apache.commons.compress.**", "com.github.junrar.**")) {
        Assert-True ($rules.Contains("-keep class $keep { *; }")) "proguard rules keep $keep"
    }
    Assert-True ($rules -match '(?m)^-keepclassmembers enum \* \{') "proguard rules keep enum helpers"
    Assert-True ($rules -match '(?m)^-allowaccessmodification\s*$') "proguard rules allow access modification"
    Assert-True ($rules -notmatch 'repackageclasses') "proguard rules skip repackageclasses"
}
$buildText = Get-Content (Join-Path $root "build.ps1") -Raw
Assert-True ($buildText -match 'com\.android\.tools\.r8\.R8') "build.ps1 runs R8"
Assert-True ($buildText -match 'proguard-rules\.pro') "build.ps1 passes proguard-rules.pro to R8"
Assert-True ($buildText -match 'manifest-rules\.pro') "build.ps1 writes manifest keep rules for R8"
Assert-True ($buildText -match 'activity-alias' -and $buildText -match 'targetActivity') "manifest keep rules cover activity, service, receiver, provider and alias"
Assert-True ($buildText -match '\{ <init>\(\); \}') "manifest keeps keep the no-arg constructor the framework calls"
Assert-True ($buildText -match '"--pg-conf", \(Join-Path \$OutDir "manifest-rules\.pro"\)') "build.ps1 passes the manifest keep rules to R8"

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
            $translatable = @($strings.resources.string | Where-Object { $_.GetAttribute("translatable") -ne "false" } | ForEach-Object { $_.name })
            $bnGaps = @($translatable | Where-Object { $bnNames -notcontains $_ })
            Assert-True ($bnGaps.Count -eq 0) "every translatable string has a Bangla value (missing: $($bnGaps -join ', '))"
            $symbolKeys = @($strings.resources.string | Where-Object { $_.name -like "lbl_sym_*" -or $_.name -in @("lbl_18", "lbl_0_00") })
            $unmarked = @($symbolKeys | Where-Object { $_.GetAttribute("translatable") -ne "false" } | ForEach-Object { $_.name })
            Assert-True ($unmarked.Count -eq 0) "symbol and number strings are translatable=false (unmarked: $($unmarked -join ', '))"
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
# File screens use SAF folder grants; there is no all-files switch any more.
$extrasText = Get-Content (Join-Path $app "Extras.java") -Raw
Assert-True ($extrasText -notmatch 'allFilesEnabled') "Extras has no all-files setting"
$folderText = Get-Content (Join-Path $app "FolderBrowser.java") -Raw
Assert-True ($folderText -match 'AllFiles\.' -and $folderText -notmatch 'allFilesEnabled') "FolderBrowser reads folders through AllFiles SAF"
$mediaFilesText = Get-Content (Join-Path $app "MediaFilesActivity.java") -Raw
Assert-True ($mediaFilesText -match 'AllFiles\.ask\(' -and $mediaFilesText -notmatch 'allFilesEnabled') "MediaFilesActivity uses the SAF folder picker"
Assert-True ($mediaFilesText -match 'ACTION_OPEN_DOCUMENT_TREE' -or (Get-Content (Join-Path $app "AllFiles.java") -Raw) -match 'ACTION_OPEN_DOCUMENT_TREE') "the folder picker uses ACTION_OPEN_DOCUMENT_TREE"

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

# 13. List and grid adapters: ListView, GridView, 200-row paging, thumbnail tag checks.
Assert-True ($myFilesText -match 'private ListView listView' -and $myFilesText -match 'extends BaseAdapter') "MyFilesActivity uses a ListView adapter"
Assert-True ($myFilesText -match 'private static final int PAGE_SIZE = 200') "MyFilesActivity pages 200 rows at a time"
Assert-True ($myFilesText -match 'listRow\(final Row r, View convertView\)' -and $myFilesText -match 'shape\.equals\(convertView\.getTag\(\)\)') "MyFilesActivity recycles list rows through a holder"
Assert-True ($myFilesText -match 'tag\.equals\(view\.getTag\(\)\)') "MyFilesActivity checks the tag before it sets a thumbnail"
Assert-True ($myFilesText -notmatch 'renderKeepScroll') "MyFilesActivity has no renderKeepScroll"
$photosText = Get-Content (Join-Path $app "Photos.java") -Raw
Assert-True ($photosText -match 'new BaseAdapter\(\)' -and $photosText -match 'GridView grid') "Photos binds the wall into a GridView adapter"
Assert-True ($photosText -match 'PAGE_SIZE = 200') "Photos pages 200 items at a time"
Assert-True ($photosText -match 'tag\.equals\(image\.getTag\(\)\)') "Photos checks the tag before it sets a thumbnail"
Assert-True ($photosText -notmatch 'private static View rowOf' -and $photosText -notmatch 'scrollerOf') "Photos no longer builds rows into a ScrollView"
Assert-True ($mediaText -match 'private ListView mediaList' -and $mediaText -match 'private GridView photosGrid') "MediaLibraryActivity has a ListView and a GridView"
Assert-True ($mediaText -match 'private final class MediaAdapter extends BaseAdapter') "MediaLibraryActivity uses a ListView adapter"
Assert-True ($mediaText -match 'private static final int PAGE_SIZE = 200') "MediaLibraryActivity pages 200 rows at a time"
Assert-True ($mediaText -match 'artTag\.equals\(art\.getTag\(\)\)') "MediaLibraryActivity checks the tag before it sets a video frame"
Assert-True ($mediaText -notmatch 'redrawKeepScroll') "MediaLibraryActivity has no redrawKeepScroll"
Assert-True ($mediaText -match 'Photos\.grid\(' -and $mediaText -notmatch 'Photos\.draw\(') "MediaLibraryActivity draws photos through the GridView adapter"
Assert-True ($mediaText -notmatch 'addLazyRows' -and $mediaText -notmatch 'addGrouped') "MediaLibraryActivity no longer appends rows to the scroller"

# 14. Packs and downloads (v1.176): toolbox version/badge/resume, list pack, download retry/speed/2 slots.
$toolboxActivity = Get-Content (Join-Path $app "OfflineToolboxActivity.java") -Raw
Assert-True ($toolboxActivity -match 'installedVersion\(') "Toolbox screen shows the installed version"
Assert-True ($toolboxActivity -match 'Update available') "Toolbox screen shows an update badge"
Assert-True ($toolboxActivity -match 'Resume download' -and $toolboxActivity -match 'resumeBytes\(') "Toolbox screen offers resume for a partial download"
Assert-True ($toolboxActivity -match 'PACK\.check\(') "Toolbox screen checks the manifest on resume"
Assert-True ($toolboxActivity -match 'latest\.sha256' -and $toolboxActivity -match 'installedSha') "Toolbox update badge compares the manifest hash"
$listsPath = Join-Path $app "BlockLists.java"
Assert-True (Test-Path $listsPath) "BlockLists.java exists"
if (Test-Path $listsPath) {
    $listsText = Get-Content $listsPath -Raw
    Assert-True ($listsText -match 'lists-manifest\.json') "Block lists pack reads a manifest"
    Assert-True ($listsText -match 'new PackInstaller\.Pack') "Block lists pack uses PackInstaller"
    Assert-True ($listsText -match 'PackInstaller\.Pack PACK') "Block lists exposes its PackInstaller pack"
}
$blockerText = Get-Content (Join-Path $app "Blocker.java") -Raw
Assert-True ($blockerText -match 'BlockLists\.file\(') "Blocker reads installed list files first"
Assert-True ($blockerText -match 'static void forget\(') "Blocker can drop its cached lists after a pack update"
$adsText = Get-Content (Join-Path $app "AdsToolsActivity.java") -Raw
Assert-True ($adsText -match 'BlockLists\.PACK =|BlockLists\.PACK;' -and $adsText -match 'pack\.start\(AdsToolsActivity\.this\)' -and $adsText -match 'lbl_update_available') "Ads & trackers screen shows and installs the list pack update"
Assert-True ($adsText -match 'BlockLists\.reload\(') "Ads & trackers screen reloads Blocker after the list pack lands"
$downloadsText = Get-Content (Join-Path $app "Downloads.java") -Raw
Assert-True ($downloadsText -match 'static void retry\(Context context, String id\)') "Downloads.retry restarts a failed job"
Assert-True ($downloadsText -match 'MAX_FILES = 2' -and $downloadsText -match 'Semaphore') "Download queue keeps two files running at once"
$downloadsActivityText = Get-Content (Join-Path $app "DownloadsActivity.java") -Raw
Assert-True ($downloadsActivityText -match '"Retry"') "Download rows show Retry for a failed job"
Assert-True ($downloadsActivityText -match 'Downloads\.retry\(DownloadsActivity\.this, job\.id\)') "Tapping a failed download retries it"
Assert-True ($downloadsActivityText -match 'String rate = job\.speed > 0') "Download rows show per-file speed"
$hlsText = Get-Content (Join-Path $app "Hls.java") -Raw
$dashText = Get-Content (Join-Path $app "Dash.java") -Raw
Assert-True ($hlsText -match 'job\.speed = \(written - rateBytes\)' -and $dashText -match 'job\.speed = \(written - rateBytes\)') "HLS and DASH downloads track their speed too"

# 15. PLAN.md leftovers (v1.177): HTTPS-only links, pinned @require files, secure screens, WebView settings, storage version, publish-pack.
$downloaderText = Get-Content (Join-Path $app "Downloader.java") -Raw
Assert-True ($downloaderText -match 'low\.startsWith\("http://"\)\)\s*\{\s*throw new IOException\("This site has no HTTPS') "Downloader refuses http:// links"
Assert-True ($downloaderText -notmatch 'low\.startsWith\("http://"\) \|\| low\.startsWith\("https://"\)\)\s*&& !found\.contains') "Downloader iframe list keeps https only"
$hlsGuard = Get-Content (Join-Path $app "Hls.java") -Raw
Assert-True ($hlsGuard -match 'if \(ref\.startsWith\("http://"\)\)') "HLS resolver drops http:// links"
$browserText = Get-Content (Join-Path $app "BrowserActivity.java") -Raw
Assert-True ($browserText -match 'This site has no HTTPS, so EverythingMoe cannot open it\.') "Browser shows a clear message for a blocked http page"
$sitesText = Get-Content (Join-Path $root "assets/sites.json") -Raw
Assert-True ($sitesText -notmatch '"url":"http://') "sites.json has no http:// site urls"
$siteUrls = [regex]::Matches($sitesText, '"url":"([^"]+)"')
$badUrls = @($siteUrls | Where-Object { -not $_.Groups[1].Value.StartsWith("https://") })
Assert-True ($siteUrls.Count -gt 4000 -and $badUrls.Count -eq 0) "every sites.json url starts with https://"
$usersText = Get-Content (Join-Path $app "Userscripts.java") -Raw
Assert-True ($usersText -match 'static boolean verifyRequireDigest') "verifyRequireDigest is package-private for tests"
Assert-True ($usersText -match '// No pin in the @require line') "an unpinned @require file is blocked by default"
Assert-True ($usersText -match 'boolean allowUnpinned' -and $usersText -match '!script\.allowUnpinned && !verifyRequireDigest') "a script can be allowed to load unpinned files"
$hostBlock = [regex]::Match($usersText, 'REQUIRE_HOSTS = \{([^}]+)\}').Groups[1].Value
Assert-True ($hostBlock -match '"unpkg\.com"' -and $hostBlock -match '"greasemonkey\.github\.io"' -and $hostBlock -notmatch 'raw\.githubusercontent\.com') "REQUIRE_HOSTS lists only the hosts the bundled scripts use"
$usersActivityText = Get-Content (Join-Path $app "UserscriptsActivity.java") -Raw
Assert-True ($usersActivityText -match 'Load anyway for this script' -and $usersActivityText -match 'askLoadAnyway\(') "userscript install offers Load anyway for this script"
foreach ($secured in @("GooglePasswordsActivity.java", "BackupActivity.java", "ProfileActivity.java", "SettingsActivity.java", "DriveAuthActivity.java")) {
    $securedText = Get-Content (Join-Path $app $secured) -Raw
    Assert-True ($securedText -match 'Extras\.applySecureScreens\(this\)') "$secured applies secure screens"
}
$toolboxWebText = Get-Content (Join-Path $app "OfflineToolboxWebActivity.java") -Raw
Assert-True ($toolboxWebText -match 'settings\.setAllowContentAccess\(false\)' -and $toolboxWebText -notmatch 'setAllowContentAccess\(true\)') "toolbox WebView blocks content access"
Assert-True ($toolboxWebText -match 'settings\.setGeolocationEnabled\(false\)' -and $toolboxWebText -match 'settings\.setDatabaseEnabled\(false\)') "toolbox WebView turns geolocation and database off"
Assert-True ($toolboxWebText -match 'HOST\.equalsIgnoreCase\(uri\.getHost\(\)\)' -and $toolboxWebText -match 'return forbidden\(\)') "toolbox WebView answers only the pack host"
$storageText = Get-Content (Join-Path $app "StorageActivity.java") -Raw
Assert-True ($storageText -match 'OfflineToolbox\.installedVersion\(') "Storage row shows the toolbox version"
$publishPath = Join-Path $root "publish-pack.ps1"
Assert-True (Test-Path $publishPath) "publish-pack.ps1 exists"
if (Test-Path $publishPath) {
    $publishText = Get-Content $publishPath -Raw
    Assert-True ($publishText -match '\$Version' -and $publishText -match '\$Zip') "publish-pack takes -Zip and -Version"
    Assert-True ($publishText -match 'index\.html' -and $publishText -match '"files":' -and $publishText -match '"unpacked":') "publish-pack validates the zip and writes files/unpacked"
    Assert-True ($publishText -match 'gh release upload') "publish-pack uploads with the GitHub CLI"
}

# 16. Storage Access Framework (v1.178 item 5) and text hygiene (item 13).
$allFilesText = Get-Content (Join-Path $app "AllFiles.java") -Raw
Assert-True ($allFilesText -match 'ACTION_OPEN_DOCUMENT_TREE') "AllFiles asks for a SAF folder tree"
Assert-True ($allFilesText -match 'takePersistableUriPermission') "AllFiles keeps the folder grant across restarts"
Assert-True ($allFilesText -match 'getPersistedUriPermissions') "AllFiles lists its persisted folder grants"
Assert-True ($allFilesText -match 'DocumentsContract') "AllFiles works on SAF documents"
$settingsText = Get-Content (Join-Path $app "SettingsActivity.java") -Raw
Assert-True ($settingsText -match 'AllFiles\.ask\(' -and $settingsText -notmatch 'MANAGE_EXTERNAL_STORAGE') "Settings opens the SAF folder picker instead of the all-files switch"
$myFilesSaf = Get-Content (Join-Path $app "MyFilesActivity.java") -Raw
Assert-True ($myFilesSaf -match 'FolderBrowser\.onTreeResult\(') "My Files routes the folder picker result to FolderBrowser"
Assert-True ($myFilesSaf -match 'uploadDir\(dest, tree' -and $myFilesSaf -match 'AllFiles\.mkdir\(') "My Files extracts archives into the granted folder"
$filesPaneText = Get-Content (Join-Path $app "FilesPane.java") -Raw
Assert-True ($filesPaneText -match 'AllFiles\.ask\(' -and $filesPaneText -notmatch 'allFilesEnabled') "Files room card opens the SAF folder picker"
$hardLabels = Get-ChildItem $app -Recurse -Filter *.java |
    Select-String -Pattern 'Ui\.label\([^,]*, *"'
Assert-True ($hardLabels.Count -eq 0) "no Ui.label call uses a hardcoded literal (found $($hardLabels.Count))"
$catchIgnored = (Get-ChildItem $app -Recurse -Filter *.java |
    Select-String -Pattern 'catch \([A-Za-z0-9_. ]* ignored\)' -AllMatches |
    ForEach-Object { $_.Matches }).Count
Assert-True ($catchIgnored -le 449) "catch (... ignored) count stays at or below 449 (found $catchIgnored)"

# 17. Plain-Java test harness (v1.178 item 16).
$runTestsPath = Join-Path $root "run-tests.ps1"
Assert-True (Test-Path $runTestsPath) "run-tests.ps1 exists"
Assert-True (Test-Path (Join-Path $root "tests/Tests.java")) "tests/Tests.java exists"
$testsText = Get-Content (Join-Path $root "tests/Tests.java") -Raw
foreach ($target in @("ToolboxBridge.safeName", "ToolboxBridge.extensionFor", "PackInstaller.isHex", "PackInstaller.markerValue", "PackInstaller.parseManifest", "OfflineToolbox.PACK", "AppUpdater.digestVerdict", "Userscripts.allowedRequireUrl", "Userscripts.verifyRequireDigest", "Blocker.blocksHost", "XGate.matches")) {
    Assert-True ($testsText.Contains($target)) "tests cover $target"
}
if (Test-Path $runTestsPath) {
    try {
        & $runTestsPath -ProjectDir $root
        Pass "plain-Java tests pass"
    } catch {
        Fail "plain-Java tests failed: $($_.Exception.Message)"
    }
}

if ($failed -gt 0) {
    Write-Host "$failed check(s) failed" -ForegroundColor Red
    exit 1
}
Write-Host "All checks passed" -ForegroundColor Green
