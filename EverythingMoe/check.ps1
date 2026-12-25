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
foreach ($script in @("build.ps1", "fetch-libs.ps1", "fetch-native.ps1", "publish-pack.ps1", "check-libs.ps1", "run-tests.ps1", "check.ps1")) {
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
Assert-True (($folderText -match 'allFilesEnabled\(') -or ($fbViews -match 'allFilesEnabled\(')) "FolderBrowser respects the all-files setting"
$mediaFilesText = Get-Content (Join-Path $app "MediaFilesActivity.java") -Raw
Assert-True ($mediaFilesText -match 'allFilesEnabled\(') "MediaFilesActivity respects the all-files setting"
Assert-True ($mediaFilesText -match 'ACTION_OPEN_DOCUMENT_TREE') "MediaFilesActivity offers the system folder picker"

# 10. Updater: a missing digest blocks the update, versionName is compared, key change has a screen.
$updater = Get-Content (Join-Path $app "AppUpdater.java") -Raw
Assert-True ($updater -match 'VERIFY_DIGEST_MISSING') "updater blocks a release without a SHA-256 digest"
Assert-True ($updater -notmatch 'release\.digest != null && release\.digest\.startsWith') "updater does not skip a missing digest"
Assert-True ($updater -match 'archive\.versionName' -and $updater -match 'UpdateNotes\.sameVersion\(expected, packaged\)') "updater compares the APK versionName with the release"
Assert-True ($updater -match 'UpdateNotes\.clean\(release\.notes\)' -and $updater -match 'showUpdateOffer') "update offer shows the release notes of the offered version"
Assert-True ((Get-Content (Join-Path $app "UpdateNotes.java") -Raw) -match 'static boolean sameVersion') "UpdateNotes is package-private for tests"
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
Assert-True ($myFilesText -match 'ListView listView' -and (Get-Content (Join-Path $app "MyFilesViews.java") -Raw) -match 'extends BaseAdapter') "MyFilesActivity uses a ListView adapter"
Assert-True ($myFilesText -match 'PAGE_SIZE = 200') "MyFilesActivity pages 200 rows at a time"
Assert-True ((Get-Content (Join-Path $app "MyFilesTiles.java") -Raw) -match 'listRow\(final MyFilesActivity\.Row r, View convertView\)' -and (Get-Content (Join-Path $app "MyFilesTiles.java") -Raw) -match 'shape\.equals\(convertView\.getTag\(\)\)') "MyFilesTiles recycles list rows through a holder"
Assert-True ((Get-Content (Join-Path $app "MyFilesViews.java") -Raw) -match 'tag\.equals\(view\.getTag\(\)\)') "MyFilesActivity checks the tag before it sets a thumbnail"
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
Assert-True ((Get-Content (Join-Path $app "RequireDigest.java") -Raw) -match '// No pin in the @require line') "an unpinned @require file is blocked by default"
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

# 16. Release guards: pattern counts may not grow, and the v1.179 features stay in place.
$javaFiles = @(Get-ChildItem (Join-Path $root "src") -Recurse -Filter *.java)
$labelHits = 0
$ignoredHits = 0
foreach ($f in $javaFiles) {
    $text = Get-Content $f.FullName -Raw
    $labelHits += ([regex]::Matches($text, 'Ui\.label\([^,]+,\s*"')).Count
    $ignoredHits += ([regex]::Matches($text, 'catch\s*\([^)]*[Ii]gnored\)')).Count
}
Assert-True ($labelHits -eq 0) "Ui.label literal count is zero (found $labelHits)"
Assert-True ($ignoredHits -le 436) "catch (ignored) count does not grow (found $ignoredHits, cap 436)"
Assert-True ($xml -match 'android\.webkit\.WebView\.EnableSafeBrowsing' -and $xml -match 'android:value="true"') "manifest turns on WebView Safe Browsing"
$bridgeText = Get-Content (Join-Path $app "BrowserBridge.java") -Raw
Assert-True ($bridgeText -match 'BUDGET_CALLS\s*=\s*30' -and $bridgeText -match 'private synchronized boolean allow\(' -and $bridgeText -match 'if \(!allow\(\)\)') "BrowserBridge has a call budget"
Assert-True ($usersActivityText -match 'showDetailsDialog\(' -and $usersActivityText -match 'Script details' -and $usersActivityText -match 'pinned with a hash') "userscript rows show a Script details dialog"
$toolboxBridgePath = Join-Path $app "ToolboxBridge.java"
if (Test-Path $toolboxBridgePath) {
    $toolboxBridgeText = Get-Content $toolboxBridgePath -Raw
    Assert-True ($toolboxBridgeText -match 'setPositiveButton\("Open"' -and $toolboxBridgeText -match 'FileOpen\.open\(host, openUri') "toolbox save offers Open in a dialog"
}
Assert-True (Test-Path (Join-Path $root "check-libs.ps1")) "check-libs.ps1 exists"

# 17. Class split guard (v1.182) and rule 0 (direct file access stays).
$myFilesUtilPath = Join-Path $app "MyFilesUtil.java"
Assert-True (Test-Path $myFilesUtilPath) "MyFilesUtil.java exists"
Assert-True ($myFilesText -match 'MyFilesUtil\.isInside\(' -and $myFilesText -match 'MyFilesUtil\.compareBy\(') "MyFilesActivity uses MyFilesUtil"
$myFilesPopupsPath = Join-Path $app "MyFilesPopups.java"
Assert-True (Test-Path $myFilesPopupsPath) "MyFilesPopups.java exists"
$myFilesPopupsText = Get-Content $myFilesPopupsPath -Raw
Assert-True ($myFilesPopupsText -match 'showAtPoint\(' -and $myFilesPopupsText -match 'dismissAll\(') "MyFilesPopups owns the popup show and dismiss helpers"
Assert-True ($myFilesText -match 'new MyFilesPopups\(this\)' -and $myFilesText -notmatch 'win\.showAtLocation\(') "MyFilesActivity shows popups through MyFilesPopups"
$myFilesTilesPath = Join-Path $app "MyFilesTiles.java"
Assert-True (Test-Path $myFilesTilesPath) "MyFilesTiles.java exists"
$myFilesTilesText = Get-Content $myFilesTilesPath -Raw
Assert-True ($myFilesTilesText -match 'View listRow\(' -and $myFilesTilesText -match 'View gridTile\(' -and $myFilesTilesText -match 'View photoTile\(' -and $myFilesTilesText -match 'View photoWaveTile\(' -and $myFilesTilesText -match 'View fileWaveTile\(') "MyFilesTiles holds the row and tile builders"
Assert-True ($myFilesText -match 'new MyFilesTiles\(this\)' -and (Get-Content (Join-Path $app "MyFilesViews.java") -Raw) -match 'tiles\.listRow\(' -and $myFilesText -notmatch 'class RowHolder') "MyFilesActivity uses MyFilesTiles"
$myFilesPickerPath = Join-Path $app "MyFilesPicker.java"
Assert-True (Test-Path $myFilesPickerPath) "MyFilesPicker.java exists"
$myFilesPickerText = Get-Content $myFilesPickerPath -Raw
Assert-True ($myFilesPickerText -match 'void buildRows\(' -and $myFilesPickerText -match 'void draw\(' -and $myFilesPickerText -match 'void drawDock\(' -and $myFilesPickerText -match 'View deviceRow\(') "MyFilesPicker holds the picker screen"
Assert-True ($myFilesText -match 'new MyFilesPicker\(this\)' -and $myFilesText -match 'picker\.draw\(\)' -and $myFilesText -notmatch 'private void drawPicker\(') "MyFilesActivity draws the picker through MyFilesPicker"
$myFilesArchivePath = Join-Path $app "MyFilesArchive.java"
Assert-True (Test-Path $myFilesArchivePath) "MyFilesArchive.java exists"
$myFilesArchiveText = Get-Content $myFilesArchivePath -Raw
Assert-True ($myFilesArchiveText -match 'void open\(' -and $myFilesArchiveText -match 'void load\(' -and $myFilesArchiveText -match 'void openEntry\(') "MyFilesArchive holds the archive browser actions"
Assert-True ($myFilesText -match 'new MyFilesArchive\(this\)' -and $myFilesText -match 'archives\.open\(' -and $myFilesText -notmatch 'private void openArchiveEntry\(') "MyFilesActivity opens archives through MyFilesArchive"
$myFilesViewsPath = Join-Path $app "MyFilesViews.java"
Assert-True (Test-Path $myFilesViewsPath) "MyFilesViews.java exists"
Assert-True ((Get-Content $myFilesViewsPath -Raw) -match 'void drawContent\(' -and (Get-Content $myFilesViewsPath -Raw) -match 'void drawHome\(' -and (Get-Content $myFilesViewsPath -Raw) -match 'class FilesAdapter') "MyFilesViews holds the screen drawing"
$myFilesActionsPath = Join-Path $app "MyFilesActions.java"
Assert-True (Test-Path $myFilesActionsPath) "MyFilesActions.java exists"
Assert-True ((Get-Content $myFilesActionsPath -Raw) -match 'void shareSelected\(' -and (Get-Content $myFilesActionsPath -Raw) -match 'void deleteSelected\(' -and (Get-Content $myFilesActionsPath -Raw) -match 'void doTransfer\(') "MyFilesActions holds the selected-row actions"
$myFilesLines = (Get-Content (Join-Path $app "MyFilesActivity.java")).Count
Assert-True ($myFilesLines -le 3700) "MyFilesActivity line count does not grow (found $myFilesLines, cap 3700)"
foreach ($direct in @("AllFiles.java", "FolderBrowser.java", "MyFilesActivity.java")) {
    $directText = Get-Content (Join-Path $app $direct) -Raw
    Assert-True ($directText -notmatch 'ACTION_OPEN_DOCUMENT_TREE') "$direct keeps direct file access (no SAF tree picker)"
}
$allFilesText = Get-Content (Join-Path $app "AllFiles.java") -Raw
Assert-True ($allFilesText -match 'isExternalStorageManager\(' -and $xml -match 'MANAGE_EXTERNAL_STORAGE') "AllFiles uses the all-files access grant"
$fbViews = Get-Content (Join-Path $app "FolderBrowserViews.java") -Raw
$fbActs = Get-Content (Join-Path $app "FolderBrowserActions.java") -Raw
Assert-True ($fbViews -match 'View folderRow\(' -and $fbViews -match 'View fileRow\(' -and $fbViews -match 'View selectionBar\(') "FolderBrowserViews holds the folder browser views"
Assert-True ($fbActs -match 'void transfer\(' -and $fbActs -match 'void deleteSelected\(' -and $fbActs -match 'void rename\(') "FolderBrowserActions holds the folder browser actions"
Assert-True ($folderText -match 'new FolderBrowserViews\(this\)' -and $folderText -match 'views\.folderRow\(') "FolderBrowser uses FolderBrowserViews"
Assert-True ($folderText -match 'new FolderBrowserActions\(this\)' -and $fbViews -match 'host\.acts\.transfer\(') "FolderBrowser uses FolderBrowserActions"
$folderLines = (Get-Content (Join-Path $app "FolderBrowser.java")).Count
Assert-True ($folderLines -le 450) "FolderBrowser line count does not grow (found $folderLines, cap 450)"
$videoMenusPath = Join-Path $app "VideoMenus.java"
Assert-True (Test-Path $videoMenusPath) "VideoMenus.java exists"
$videoMenusText = Get-Content $videoMenusPath -Raw
$videoGesturesPath = Join-Path $app "VideoGestures.java"
Assert-True (Test-Path $videoGesturesPath) "VideoGestures.java exists"
$videoGesturesText = Get-Content $videoGesturesPath -Raw
$videoText = Get-Content (Join-Path $app "VideoPlayerActivity.java") -Raw
Assert-True ($videoMenusText -match 'void rotateMenu\(' -and $videoMenusText -match 'void subtitleMenu\(' -and $videoMenusText -match 'void speedMenu\(' -and $videoMenusText -match 'void moreMenu\(') "VideoMenus holds the player menus"
Assert-True ($videoGesturesText -match 'void installGestures\(' -and $videoGesturesText -match 'void showPill\(' -and $videoGesturesText -match 'void setBrightness\(') "VideoGestures holds the gestures and the side pill"
Assert-True ($videoText -match 'new VideoMenus\(this\)' -and $videoText -match 'menus\.subtitleMenu\(' -and $videoText -notmatch 'private void subtitleMenu\(') "VideoPlayerActivity opens menus through VideoMenus"
Assert-True ($videoText -match 'new VideoGestures\(this\)' -and $videoText -match 'gestures\.installGestures\(' -and $videoText -notmatch 'private void installGestures\(') "VideoPlayerActivity installs gestures through VideoGestures"
$videoSubsPath = Join-Path $app "VideoSubtitles.java"
Assert-True (Test-Path $videoSubsPath) "VideoSubtitles.java exists"
$videoSubsText = Get-Content $videoSubsPath -Raw
Assert-True ($videoSubsText -match 'void loadSubtitles\(' -and $videoSubsText -match 'void renderSubtitles\(' -and $videoSubsText -match 'void saveSubtitleMemory\(' -and $videoSubsText -match 'void readSubtitleMemory\(\).*?' -or $videoSubsText -match 'void readSubtitleMemory\(') "VideoSubtitles holds the subtitle engine and memory"
Assert-True ($videoText -match 'new VideoSubtitles\(this\)' -and $videoText -match 'subs\.renderSubtitles\(' -and $videoText -notmatch 'private void renderSubtitles\(') "VideoPlayerActivity uses VideoSubtitles"
Assert-True ($videoSubsText -match 'timing:' -and $videoSubsText -match 'host\.subtitleOffset = 0' -and $videoSubsText -match 'out\.append\("\\ntiming:"\)') "subtitle timing offset is kept per file"
Assert-True ((Get-Content (Join-Path $app "VideoMenus.java") -Raw) -match 'host\.saveSubtitleMemory\(\);\s*host\.hint\("Subtitles') "changing subtitle timing saves it"
$videoLines = (Get-Content (Join-Path $app "VideoPlayerActivity.java")).Count
Assert-True ($videoLines -le 2300) "VideoPlayerActivity line count does not grow (found $videoLines, cap 2300)"
$browserSitePath = Join-Path $app "BrowserSite.java"
Assert-True (Test-Path $browserSitePath) "BrowserSite.java exists"
$browserSiteText = Get-Content $browserSitePath -Raw
$browserText = Get-Content (Join-Path $app "BrowserActivity.java") -Raw
Assert-True ($browserSiteText -match 'boolean handleScheme\(' -and $browserSiteText -match 'void applyUserAgent\(' -and $browserSiteText -match 'void showAbout\(' -and $browserSiteText -match 'void clearBrowsingData\(') "BrowserSite holds the site helpers and actions"
Assert-True ($browserText -match 'new BrowserSite\(this\)' -and $browserText -match 'site\.applyUserAgent\(' -and $browserText -notmatch 'private void applyUserAgent\(') "BrowserActivity uses BrowserSite"
$browserLines = (Get-Content (Join-Path $app "BrowserActivity.java")).Count
Assert-True ($browserLines -le 2400) "BrowserActivity line count does not grow (found $browserLines, cap 2400)"
$csvText = Get-Content (Join-Path $app "CsvTable.java") -Raw
Assert-True ($csvText -match 'static List<List<String>> parse\(' -and $csvText -match 'static String join\(' -and $csvText -match 'static boolean isTable\(') "CsvTable parses, joins and spots CSV/TSV files"
$fvText = Get-Content (Join-Path $app "FileViewerActivity.java") -Raw
Assert-True ($fvText -match 'CsvTable\.isTable\(name\)' -and $fvText -match 'table\.addTableToggle\(' -and $fvText -match 'table\.buildTableView\(' -and $fvText -notmatch 'private void buildTableView\(') "FileViewerActivity shows and edits CSV and TSV as a table"
$fileTablePath = Join-Path $app "FileTable.java"
Assert-True (Test-Path $fileTablePath) "FileTable.java exists"
$fileTableText = Get-Content $fileTablePath -Raw
Assert-True ($fileTableText -match 'void addTableToggle\(' -and $fileTableText -match 'void buildTableView\(' -and $fileTableText -match 'CsvTable\.join\(rows, delimiter\)') "FileTable holds the editable CSV/TSV grid"
$fvLines = (Get-Content (Join-Path $app "FileViewerActivity.java")).Count
Assert-True ($fvLines -le 2100) "FileViewerActivity line count does not grow (found $fvLines, cap 2100)"
$mediaHomePath = Join-Path $app "MediaLibraryHome.java"
Assert-True (Test-Path $mediaHomePath) "MediaLibraryHome.java exists"
$mediaHomeText = Get-Content $mediaHomePath -Raw
$mediaText = Get-Content (Join-Path $app "MediaLibraryActivity.java") -Raw
Assert-True ($mediaHomeText -match 'void homePaint\(' -and $mediaHomeText -match 'void homeStorage\(' -and $mediaHomeText -match 'void homeRooms\(' -and $mediaHomeText -match 'void homeRecent\(') "MediaLibraryHome holds the home dashboard"
Assert-True ($mediaText -match 'new MediaLibraryHome\(this\)' -and $mediaText -match 'home\.homePaint\(' -and $mediaText -notmatch 'private void homePaint\(') "MediaLibraryActivity draws home through MediaLibraryHome"
$mediaLines = (Get-Content (Join-Path $app "MediaLibraryActivity.java")).Count
Assert-True ($mediaLines -le 2200) "MediaLibraryActivity line count does not grow (found $mediaLines, cap 2200)"
Assert-True (-not (Test-Path (Join-Path $app "Glass.java"))) "glass blur layer is removed"
$extrasGlass = Get-Content (Join-Path $app "Extras.java") -Raw
Assert-True ($extrasGlass -notmatch 'glassOn' -and $extrasGlass -notmatch 'materialYou') "Extras has no glass or Material You switch"
$popText = Get-Content (Join-Path $app "Pop.java") -Raw
Assert-True ($popText -notmatch 'Glass\.' -and $popText -match 'Ui\.SURFACE_ALT, Ui\.STROKE, 20f' -and $popText -match 'Typeface\.SERIF') "Pop cards use the new serif card look and no blur"
Assert-True ($videoText -notmatch 'Glass\.bar\(') "player bars have no glass plate"
$settingsGlass = Get-Content (Join-Path $app "SettingsActivity.java") -Raw
Assert-True ($settingsGlass -notmatch 'setGlassOn' -and $settingsGlass -notmatch 'Glass blur on popups' -and $settingsGlass -notmatch 'Material You accent' -and $settingsGlass -notmatch 'DiagnosticsActivity') "Settings has no glass, Material You or diagnostics rows"

# 18. v1.181 toolbox: local zip install, Ask where to save, FileProvider for saved files.
$packText = Get-Content (Join-Path $app "PackInstaller.java") -Raw
Assert-True ($packText -match 'installLocalAsync' -and $packText -match 'LocalListener') "PackInstaller installs a local zip"
Assert-True ($packText -match 'unpackZip\(' -and $packText -match 'The package tried to write outside its folder') "local zip uses the safe unpack with the traversal guard"
Assert-True ($packText -match 'copyUri\(' -and $packText -match 'too large for a toolbox package') "local zip copy has a size cap"
Assert-True ($toolboxActivity -match 'ACTION_OPEN_DOCUMENT' -and $toolboxActivity -match 'lbl_install_from_file' -and $toolboxActivity -match 'installLocalAsync') "toolbox screen offers Install from file"
Assert-True ($toolboxActivity -match 'lbl_ask_where_to_save' -and $toolboxActivity -match 'Extras\.setToolboxAskSave') "toolbox screen has the Ask where to save switch"
$toolboxBridgeText2 = Get-Content (Join-Path $app "ToolboxBridge.java") -Raw
Assert-True ($toolboxBridgeText2 -match 'Extras\.toolboxAskSave\(host\)' -and $toolboxBridgeText2 -match 'onSaveResult\(') "ToolboxBridge routes saves through the picker when Ask where to save is on"
Assert-True ($toolboxWebText -match 'ACTION_CREATE_DOCUMENT' -and $toolboxWebText -match 'startSavePicker\(' -and $toolboxWebText -match 'onSaveResult\(resultCode, data\)') "toolbox host opens the create-document picker"
$extrasText2 = Get-Content (Join-Path $app "Extras.java") -Raw
Assert-True ($extrasText2 -match 'boolean toolboxAskSave\(' -and $extrasText2 -match 'setToolboxAskSave\(') "Extras stores the Ask where to save setting"
Assert-True ($xml -match 'androidx\.core\.content\.FileProvider' -and $xml -match 'com\.everythingmoe\.app\.files' -and $xml -match '@xml/file_paths') "manifest declares the FileProvider for saved files"
$filePaths = Join-Path $root "res/xml/file_paths.xml"
Assert-True (Test-Path $filePaths) "res/xml/file_paths.xml exists"
if (Test-Path $filePaths) {
    try {
        [xml](Get-Content $filePaths -Raw) | Out-Null
        Pass "res/xml/file_paths.xml is valid XML"
    } catch {
        Fail "res/xml/file_paths.xml is not valid XML: $($_.Exception.Message)"
    }
    $pathsText = Get-Content $filePaths -Raw
    Assert-True ($pathsText -match 'cache-path' -and $pathsText -match 'external-path') "file_paths.xml shares the save temp and the old Downloads folder"
}
$savedFilesText = Get-Content (Join-Path $app "SavedFiles.java") -Raw
Assert-True ($savedFilesText -match 'FileProvider\.getUriForFile' -and $savedFilesText -match '\.files') "SavedFiles builds content uris with the FileProvider"
Assert-True ($toolboxBridgeText2 -match 'SavedFiles\.uriFor\(host') "toolbox Open uses the FileProvider uri for old saved files"
    Assert-True ($buildText -match 'com\.everythingmoe\.app\.files') "build.ps1 rewrites the FileProvider authority per flavour"
    Assert-True ((Get-Content (Join-Path $root "proguard-rules.pro") -Raw) -match '-keep class androidx\.core\.content\.FileProvider') "proguard rules keep the FileProvider for R8"

# 19. Tests harness (v1.183 start): plain-Java tests and a pwsh-safe runner.
$testMainPath = Join-Path $root "tests/com/everythingmoe/app/TestMain.java"
Assert-True (Test-Path $testMainPath) "tests/com/everythingmoe/app/TestMain.java exists"
Assert-True (Test-Path (Join-Path $root "tests/com/everythingmoe/app/MediaFiles.java")) "tests include the MediaFiles stub"
$runnerPath = Join-Path $root "run-tests.ps1"
Assert-True (Test-Path $runnerPath) "run-tests.ps1 exists"
if (Test-Path $runnerPath) {
    $runnerText = Get-Content $runnerPath -Raw
    Assert-True ($runnerText -match '& \$javacCmd\.Source @compileArgs' -and $runnerText -match '& \$javaCmd\.Source @runArgs') "run-tests.ps1 passes arguments as splat arrays"
    Assert-True ($runnerText -notmatch '& \$\w+\.Source\s+"') "run-tests.ps1 has no comma argument list"
}
if (Test-Path $testMainPath) {
    $testText = Get-Content $testMainPath -Raw
    Assert-True ($testText -match 'MyFilesUtil\.isInside\(' -and $testText -match 'MyFilesUtil\.uniqueTarget\(') "tests cover MyFilesUtil"
    Assert-True ($testText -match 'RequireDigest\.verify\(') "tests cover RequireDigest"
    Assert-True ($testText -match 'UpdateNotes\.clean\(' -and $testText -match 'UpdateNotes\.sameVersion\(') "tests cover UpdateNotes"
    Assert-True ($testText -match 'CsvTable\.parse\(' -and $testText -match 'CsvTable\.join\(' -and $testText -match 'CsvTable\.isTable\(') "tests cover CsvTable"
}
Assert-True (Test-Path (Join-Path $app "RequireDigest.java")) "RequireDigest.java exists"
Assert-True ((Get-Content (Join-Path $app "Userscripts.java") -Raw) -match 'RequireDigest\.verify\(address, code\)') "Userscripts uses RequireDigest"
$checkLibsWf = Join-Path (Split-Path $root -Parent) ".github/workflows/check-libs.yml"
Assert-True (Test-Path $checkLibsWf) "check-libs.yml workflow exists"
if (Test-Path $checkLibsWf) {
    $wfText = Get-Content $checkLibsWf -Raw
    Assert-True ($wfText -match 'schedule:' -and $wfText -match 'workflow_dispatch:' -and $wfText -match 'check-libs\.ps1') "check-libs.yml is weekly and runs check-libs.ps1"
}
$smokeWf = Join-Path (Split-Path $root -Parent) ".github/workflows/smoke.yml"
if (Test-Path $smokeWf) {
    Assert-True ((Get-Content $smokeWf -Raw) -match 'run-tests\.ps1') "smoke.yml runs the tests"
}


# 20. v1.184: bench steps 2, 3, 4, 6, 7 (scans, adapters, R8, diagnostics, toys).
$manifestText = Get-Content (Join-Path $root "AndroidManifest.xml") -Raw
$scanText = Get-Content (Join-Path $app "Scan.java") -Raw
Assert-True ($scanText -match 'Bg\.single\(' -and $scanText -match 'generation\.incrementAndGet') "scans run off the UI thread and drop stale results"
Assert-True ((Get-Content (Join-Path $app "MyFilesActivity.java") -Raw) -match 'entryScan\.start\(' -and (Get-Content (Join-Path $app "MediaLibraryActivity.java") -Raw) -match 'search\.postDelayed\(searchTick, SEARCH_DELAY_MS\)') "file scans use Scan and search is debounced"
Assert-True ($rules -match '(?m)^-optimizationpasses 5\s*$' -and (Get-Content (Join-Path $root "build.ps1") -Raw) -match '"--release",\s*"8"') "R8 runs with five optimization passes"
$catalogText = Get-Content (Join-Path $app "Catalog.java") -Raw
Assert-True ($catalogText -match 'static String audit\(Context context\)' -and $catalogText -match 'Missing name or url' -and $catalogText -match 'Repeated urls') "Catalog.audit reports catalog health"
$diagPath = Join-Path $app "DiagnosticsActivity.java"
Assert-True (-not (Test-Path $diagPath)) "DiagnosticsActivity.java is removed"
Assert-True ($manifestText -notmatch 'DiagnosticsActivity' -and (Get-Content (Join-Path $app "SettingsActivity.java") -Raw) -notmatch 'DiagnosticsActivity') "diagnostics screen and command palette are gone from Settings and the manifest"
$extrasAll = Get-Content (Join-Path $app "Extras.java") -Raw
Assert-True ($extrasAll -notmatch 'materialYou' -and (Get-Content (Join-Path $app "Themes.java") -Raw) -notmatch 'system_accent1_400') "Material You accent is removed"
Assert-True ($manifestText -match 'android\.intent\.action\.SEND' -and (Get-Content (Join-Path $app "HomeActivity.java") -Raw) -match 'private boolean handleShare\(\)') "HomeActivity is an ACTION_SEND text share target"
Assert-True ((Test-Path (Join-Path $app "QuickWidget.java")) -and (Test-Path (Join-Path $root "res/layout/widget_quick.xml")) -and (Test-Path (Join-Path $root "res/xml/widget_quick.xml")) -and $manifestText -match 'com\.everythingmoe\.app\.QuickWidget' -and $manifestText -match 'APPWIDGET_UPDATE') "home screen widget provider, layout and manifest entry exist"
Assert-True ((Test-Path (Join-Path $app "BrowserReader.java")) -and (Get-Content (Join-Path $app "BrowserActivity.java") -Raw) -match 'BrowserReader\.script\(\)' -and (Get-Content (Join-Path $app "BrowserActivity.java") -Raw) -match 'Reader mode') "browser menu has Reader mode"
Assert-True ((Get-Content (Join-Path $app "BrowserTabs.java") -Raw) -match 'String dump\(\)' -and (Get-Content (Join-Path $app "BrowserTabs.java") -Raw) -match 'void restore\(String raw\)' -and $extrasAll -match 'savedTabs' -and (Get-Content (Join-Path $app "BrowserActivity.java") -Raw) -match 'tabs\.restore\(savedTabs\)' -and (Get-Content (Join-Path $app "BrowserActivity.java") -Raw) -match 'Extras\.setSavedTabs') "open browser tabs are saved and restored"
Assert-True ((Get-Content (Join-Path $app "PdfToolsActivity.java") -Raw) -match 'op\.equals\("merge"\)' -and (Get-Content (Join-Path $app "PdfToolsActivity.java") -Raw) -match 'Extract pages \(split\)') "PDF tools cover batch merge and split"
Assert-True ((Get-Content (Join-Path $app "Photos.java") -Raw) -match 'void shareMany\(' -and (Get-Content (Join-Path $app "Photos.java") -Raw) -match 'void deleteMany\(' -and (Get-Content (Join-Path $app "Photos.java") -Raw) -match 'void setFavourite\(Activity activity, List<Long> ids') "photo batch actions cover share, delete and favourite"
$buildYmlText = Get-Content (Join-Path (Split-Path $root -Parent) ".github/workflows/build.yml") -Raw
Assert-True ($buildYmlText -notmatch '-SplitAbi' -and $buildYmlText -notmatch '-AppBundle' -and $buildYmlText -notmatch 'EverythingMoe-split') "release CI builds only the two APKs"


$routeText = Get-Content (Join-Path $app "AudioRoute.java") -Raw
Assert-True ($routeText -match 'TYPE_WIRED_HEADSET' -and $routeText -match 'TYPE_BLUETOOTH_A2DP' -and $routeText -match 'TYPE_USB_HEADSET' -and $routeText -match 'registerAudioDeviceCallback') "AudioRoute detects wired, Bluetooth and USB audio devices"
$audioEngineText = Get-Content (Join-Path $app "AudioEngine.java") -Raw
$eqEngineText = Get-Content (Join-Path $app "EqEngine.java") -Raw
Assert-True ($eqEngineText -match 'final class EqEngine' -and $eqEngineText -match 'Biquad\[\]' -and $eqEngineText -match 'float\[\] gainsDb' -and $eqEngineText -match 'void process\(byte\[\] samples') "EqEngine is the app's own biquad equalizer"
Assert-True ($eqEngineText -notmatch 'android\.media\.audiofx') "EqEngine uses no platform audio effect"
Assert-True ($audioEngineText -match 'private final EqEngine eq' -and $audioEngineText -match 'eq\.process\(samples, from, pcm\.remaining\(\)\)' -and $audioEngineText -notmatch 'new Equalizer\(' -and $audioEngineText -notmatch 'new BassBoost\(' -and $audioEngineText -notmatch 'new Virtualizer\(') "AudioEngine runs the equalizer natively in the app"
Assert-True ((Get-Content (Join-Path $app "AudioFx.java") -Raw) -match 'AudioRoute\.external' -and (Get-Content (Join-Path $app "EqualizerActivity.java") -Raw) -match 'AudioRoute\.watch') "equalizer is route aware"
$menusText = Get-Content (Join-Path $app "VideoMenus.java") -Raw
$subsText2 = Get-Content (Join-Path $app "VideoSubtitles.java") -Raw
Assert-True ($menusText -match 'void positionMenu\(' -and $menusText -match 'Move up' -and $menusText -match 'Move down' -and $subsText2 -match 'lift:' -and $subsText2 -match 'setTranslationY\(-Ui\.dp\(host, host\.subtitleLift') "subtitles can be moved up and down and the position is saved"
Assert-True ($buildYmlText -notmatch 'mapping-full\.txt' -and $buildYmlText -notmatch 'mapping-lite\.txt' -and $buildYmlText -match 'lists\.zip' -and $buildYmlText -match 'lists-manifest\.json') "release drops mapping files and keeps the block list pack"


Assert-True (-not (Test-Path (Join-Path $app "PlayerPopups.java"))) "PlayerPopups is removed"
Assert-True ((Get-Content (Join-Path $app "VideoMenus.java") -Raw) -match 'Menus\.sheet\(host' -and (Get-Content (Join-Path $app "VideoMenus.java") -Raw) -notmatch 'PlayerPopups' -and (Get-Content (Join-Path $app "VideoPlayerActivity.java") -Raw) -match 'Menus\.prompt\(' -and (Get-Content (Join-Path $app "VideoPlayerActivity.java") -Raw) -notmatch 'PlayerPopups' -and (Get-Content (Join-Path $app "MusicPlayerActivity.java") -Raw) -match 'Menus\.sheet\(this' -and (Get-Content (Join-Path $app "MusicPlayerActivity.java") -Raw) -notmatch 'PlayerPopups') "video and audio players use the shared Menus popups"
$menusLook = Get-Content (Join-Path $app "Menus.java") -Raw
Assert-True ($menusLook -match 'MyFilesArt\.CHECK' -and $menusLook -match 'Ui\.SURFACE_ALT, Ui\.STROKE, 20f' -and $menusLook -match 'Typeface\.SERIF' -and $menusLook -match 'private static View divider\(Context context\)') "Menus popups use the serif My Files card look"
$downloadsLook = Get-Content (Join-Path $app "DownloadsActivity.java") -Raw
Assert-True ($downloadsLook -match 'addMediaDownloader\(page\)' -and $downloadsLook -match 'addDownloadOptions\(page\)' -and $downloadsLook -match 'content\.addView\(speed\)' -and $downloadsLook -match 'pickConnections\(\)') "Download manager keeps the media downloader, the connections card and the new options"


$uiGlassText = Get-Content (Join-Path $app "Ui.java") -Raw
Assert-True ($uiGlassText -match 'Dark mode is always the AMOLED look' -and $uiGlassText -match 'return new ColorDrawable\(0xFF000000\);') "dark mode background is AMOLED black in every effect"
Assert-True ($uiGlassText -match 'Liquid Glass after Backdrop and Glassy UI' -and $uiGlassText -match 'GradientDrawable prism' -and $uiGlassText -match 'LayerDrawable layers = new LayerDrawable\(new Drawable\[\]\{shape, sheen, prism\}\)') "liquid glass has a lit rim, top sheen and prism line in light and dark"


$myFilesViewsText = Get-Content (Join-Path $app "MyFilesViews.java") -Raw
$myFilesOrderPath = Join-Path $app "MyFilesOrder.java"
Assert-True (Test-Path $myFilesOrderPath) "MyFilesOrder.java exists"
Assert-True ((Get-Content (Join-Path $app "MyFilesActivity.java") -Raw) -match 'title is smaller and' -and (Get-Content (Join-Path $app "MyFilesActivity.java") -Raw) -match 'titleRow.setPadding' -and (Get-Content (Join-Path $app "MyFilesActivity.java") -Raw) -match 'serif\(screen == SC_HOME \? "My Files" : "Recents", 22f') "My Files title sits below the icons and is smaller"
Assert-True ($myFilesViewsText -match 'A clear gap after the two storage boxes' -and $myFilesViewsText -match 'MyFilesOrder\.order\(host\)' -and $myFilesViewsText -match 'setOnLongClickListener' -and $myFilesViewsText -match 'MyFilesOrder\.swap\(host, pendingSwap, id\)') "My Files home boxes have a gap and swap on long press"
$wifiShareText = Get-Content (Join-Path $app "WifiShareActivity.java") -Raw
Assert-True ($wifiShareText -match 'SSLContext' -and $wifiShareText -match 'wifishare\.p12' -and $wifiShareText -match 'https://' -and (Test-Path (Join-Path $root "assets/wifishare.p12"))) "Wi-Fi file transfer runs over HTTPS with its own certificate"
Assert-True ($wifiShareText -match 'Extras\.wifiShareOn\(this\)' -and $wifiShareText -match '49152 \+ random\.nextInt' -and $wifiShareText -match 'name\.startsWith\("wlan"\)') "Wi-Fi file transfer is off by default, checks Wi-Fi and picks a new port"
Assert-True ($wifiShareText -match 'PICK_FILES' -and $wifiShareText -match 'PICK_FOLDER' -and $wifiShareText -match 'importTree\(' -and $wifiShareText -match 'Show full internal and external storage' -and $wifiShareText -match 'AllFiles\.cardRoot\(this\)') "Wi-Fi file transfer can pick files and folders and show internal and external storage"
Assert-True ($wifiShareText -notmatch 'MAX_IMPORT_FILES' -and $wifiShareText -notmatch 'MAX_IMPORT_BYTES' -and $wifiShareText -notmatch 'MAX_IMPORT_DEPTH' -and $wifiShareText -match 'with no count, size or depth cap' -and $wifiShareText -match 'copyFile\(' -and $wifiShareText -match 'file\.delete\(\)' -and $wifiShareText -match 'static String safeName\(') "folder import has no cap, keeps safe names and removes failed copies"
Assert-True ($wifiShareText -match 'Intent\.ACTION_VIEW' -and $wifiShareText -match 'Open in browser' -and $wifiShareText -match 'Proceed / Visit this site once') "the HTTPS address opens in the browser in one tap and explains the warning"
$extrasShare = Get-Content (Join-Path $app "Extras.java") -Raw
Assert-True ($extrasShare -match 'wifiShareOn' -and $extrasShare -match 'wifiShareFull') "Extras stores the Wi-Fi transfer switches"
Assert-True ((Get-Content (Join-Path $app "SettingsActivity.java") -Raw) -match 'linkRowSmall\("Wi-Fi file transfer"' -and (Get-Content (Join-Path $app "SettingsActivity.java") -Raw) -match 'private View linkRowSmall') "Settings shows the Wi-Fi file transfer row in smaller text"

$dlOptions = Get-Content (Join-Path $app "DownloadsActivity.java") -Raw
$settingsNow = Get-Content (Join-Path $app "SettingsActivity.java") -Raw
Assert-True ($dlOptions -match 'addDownloadOptions\(page\)' -and $dlOptions -match 'Download on Wi-Fi only' -and $dlOptions -match 'Torrent download limit' -and $dlOptions -match 'Torrent upload limit' -and $dlOptions -match 'Seed after download' -and $dlOptions -match 'Extras\.setWifiOnly\(DownloadsActivity\.this, on\)' -and $dlOptions -match 'Extras\.setTorrentDownLimit\(' -and $dlOptions -match 'Extras\.setTorrentUpLimit\(' -and $dlOptions -match 'Extras\.setTorrentSeedMinutes\(') "Download manager screen holds Wi-Fi only, torrent limits and seed options"
Assert-True ($settingsNow -notmatch 'Download on Wi-Fi only' -and $settingsNow -notmatch 'Torrent download limit' -and $settingsNow -notmatch 'Torrent upload limit' -and $settingsNow -notmatch 'Seed after download' -and $settingsNow -match 'linkRow\("Download manager"' -and $settingsNow -match 'linkRowSmall\("Wi-Fi file transfer"') "Settings Downloads section keeps only the two links"

if ($failed -gt 0) {
    Write-Host "$failed check(s) failed" -ForegroundColor Red
    exit 1
}
Write-Host "All checks passed" -ForegroundColor Green
