# EverythingMoe — audit check and work plan (2026-12-21, based on v1.170)

This file checks the audit list against the code and sets the order of work.
Checked on commit `e613fb8` (v1.170). No Gradle: builds use `build.ps1` + `check.ps1`.

## 1. What is true, what is wrong

### P0

| # | Claim | Verdict | Evidence |
|---|-------|---------|----------|
| 1 | `smoke.yml` untracked; `ci/build.yml` duplicate; no `check.ps1` in smoke | TRUE (one part already done) | `git status`: only `?? .github/workflows/smoke.yml`. `smoke.yml` already has `pull_request:` and `workflow_dispatch`; it lacks a `check.ps1` job. `EverythingMoe/ci/build.yml` is tracked and has the **same git blob** (`bba2d05…`) as `.github/workflows/build.yml` — identical content, not only line endings. Neither workflow runs `check.ps1`. |
| 2 | Digest check is optional; versionName not checked | TRUE | `AppUpdater.java:291` `if (release.digest != null && release.digest.startsWith("sha256:"))`. `verifyApk()` checks package name and `versionCode` only; `release.version` (from `tag_name`) is never compared with the APK's manifest `versionName`. |
| 3 | Old key for ≤1.152 installs; mismatch gives generic error | TRUE | Old keystore `EverythingMoe/keystore/everythingmoe.jks` exists in `33d3859`, opens with password `android`, removed in `90664bf`. `apksigner verify --print-certs EverythingMoe.apk` → `5ce13e09155acddf222bd92d670a6200bd6a3fbbc757ab8861bba44c911f6433` (matches the pin in `build.yml`). Signer mismatch returns `false` → toast "The update package failed verification". No one-time notice for old installs in `HomeActivity`. `README:832` notes the key change. |
| 4 | Backup rules exclude only SharedPreferences | TRUE | Both `res/xml/backup_rules.xml` and `data_extraction_rules.xml` only exclude `sharedpref`. `files/toolbox` is in scope. |
| 5 | `MANAGE_EXTERNAL_STORAGE` declared | TRUE | `AndroidManifest.xml:8`. Opt-in code exists (`Extras.allFilesEnabled`, `AllFiles.java`), `MediaFilesActivity` already uses `ACTION_OPEN_DOCUMENT_TREE`. |
| 6 | 7 dead `http://` site URLs; downloads accept `http://` | TRUE | `assets/sites.json` has exactly those 7 `http://` URLs. `usesCleartextTraffic="false"` (manifest line 43). `Downloader.find()` line 89 accepts `http://`; lines 428 (iframe src) and `Hls.java:598` accept `http://`. (`Downloader.normalize` upgrades only scheme-less input to `https://`.) |

### P1

| # | Claim | Verdict | Evidence |
|---|-------|---------|----------|
| 7 | `@require` digest optional; broad host list | TRUE | `Userscripts.verifyRequireDigest` returns `true` when no `#sha…` fragment (lines 318-320). `REQUIRE_HOSTS` = unpkg, jsdelivr, cdnjs, code.jquery, greasyfork, greasemonkey.github.io, raw.githubusercontent (7). |
| 8 | Toolbox fallback points at `latest` | TRUE | `MANIFEST_URL` and `DOWNLOAD_URL` both end `/releases/latest/download/…`. `fetchPack()` fallback returns `Pack(1, ZIP_BYTES, ZIP_SHA256, DOWNLOAD_URL)` → v1 hash against latest URL. |
| 9 | No version-bump path for packs | TRUE | `build.yml` copies all 4 packs from the previous release, keeps `version`, rewrites only `url`. No `publish-pack.ps1`. `OfflineToolboxActivity` shows "Download again / update" only; no manifest check on resume, no version label. |
| 10 | `mapping.txt` not saved | TRUE | `build.ps1:544` writes `--pg-map-output …/mapping.txt`; neither workflow uploads it. |
| 11 | Static job state in `OfflineToolbox` | TRUE | `static volatile running/stage/done/total/unpackDone/unpackTotal/error` + one static `cancel` and single-thread executor. |
| 12 | Missing `applySecureScreens` | TRUE, count differs | Present in **17** files (audit said 19). Missing in all 5 named activities (GooglePasswords, Backup, Profile, Settings, DriveAuth). |
| 13 | Hardcoded labels, bn keys, `catch ignored` | TRUE, counts differ | `Ui.label(…, "…")` literals: **36** in **20** files (audit: 25 / 17). `MyFilesActivity` 7, `FileViewerActivity` 4, `FolderBrowser` 3, etc. `values-bn` missing exactly the **14** keys listed (all `lbl_sym_*` + `lbl_18` + `lbl_0_00`). `catch (… ignored)`: **422** (audit: 407). `check.ps1` only checks bn→en direction. |
| 14 | Working-tree leftovers | TRUE | `EverythingMoe/build-test/` (52 MB), `EverythingMoe.aab`, `EverythingMoe-arm64-v8a.apk`, `EverythingMoeLite-armeabi-v7a.apk` exist; also `EverythingMoeLite.aab` and `EverythingMoeLite-arm64-v8a.apk`. All are gitignored (`*.apk`, `*.aab`, `build-test/`). |

### P2

| # | Claim | Verdict | Evidence |
|---|-------|---------|----------|
| 15 | Big classes | TRUE in substance, numbers outdated | `src/**/*.java`: **168 files / 73,667 lines** (audit: 144 / 62,928). `MyFilesActivity` **6,367** (not 3,721), `VideoPlayerActivity` 3,186, `BrowserActivity` 2,652, `MediaLibraryActivity` 2,477, `FileViewerActivity` 2,058. |
| 16 | No automated tests | TRUE | No `tests/`, no `run-tests.ps1`. `check.ps1` is 183 lines of static tests. Named test targets exist but are `private` (`ToolboxBridge.safeName/extensionFor`, `OfflineToolbox.isHex/fetchPack`, `Userscripts.verifyRequireDigest`, `AppUpdater.verifyApk`) — they need to become package-private/static before a plain-Java runner can call them. `XGate.matches` and `Userscripts.allowedRequireUrl` are already package-private. |

### Part 2 — additions

| # | Claim | Verdict | Note |
|---|-------|---------|------|
| 1 | No resumable download | TRUE | No `.part`, no `Range` header; `FileOutputStream` writes from 0 each time. |
| 2 | Manifest has no file count / unpacked bytes | TRUE | Manifest validates `schema`, `version`, `bytes`, `sha256`, `url` only. `unpack()` does not compare counts. |
| 3 | No in-app update check | TRUE | `OfflineToolboxActivity` never calls manifest on resume. |
| 4 | No local-zip install | TRUE | No `ACTION_OPEN_DOCUMENT` / picker in `OfflineToolboxActivity`. |
| 5 | No open-after-save | TRUE | `ToolboxBridge.finishSave` only toasts. Manifest has `UpdateProvider` (updates only), no `FileProvider` for saved files. |
| 6 | No "Ask where to save" | TRUE | No `ACTION_CREATE_DOCUMENT` flow. |
| 7 | WebView hardening | PARTLY DONE | `OfflineToolboxWebActivity.shouldInterceptRequest` already returns 403 for any request that is not `https://appassets.androidplatform.net` (covers service-worker requests on modern WebView). `WebSetup.base` already sets `setAllowFileAccess(false)` and `setDatabaseEnabled(true)`. Still missing: `setAllowContentAccess(false)` (currently set `true` in `OfflineToolboxWebActivity:232`), `setGeolocationEnabled(false)`, `setDatabaseEnabled(false)`, explicit service-worker client. |
| 8 | Storage row: version, bytes, delete | PARTLY DONE | `StorageActivity` row "Offline Toolbox" already shows bytes and has Delete; no version text. |
| 9 | No clear message for blocked HTTP | PARTLY DONE | `BrowserActivity.onReceivedError` exists (line 489) but shows the raw description; no special text for `http://` / cleartext. |
| 10 | No Safe Browsing | TRUE | No `SafeBrowsing` usage. |
| 11 | No bridge rate limit | TRUE | `window.__emBridgeToken` injection at `BrowserActivity:914`; no call budget/throttle in `BrowserBridge`. |
| 12 | No userscript provenance panel | TRUE | `UserscriptsActivity` has no source/require/verified list. |
| 13 | Test harness + PR checks + cache | TRUE (missing) | `check.ps1` runs in no workflow; no `actions/cache` in `build.yml`/`smoke.yml`. |
| 14 | Mapping artifact | TRUE (missing) | Same as P1 #10. |
| 15 | `check-libs.ps1` | TRUE (missing) | Not present; no scheduled workflow. |
| 16 | Localization finish | PARTLY | 36 literals left, 14 bn keys missing (all symbols/labels; can be `translatable="false"` in default file), reverse check missing in `check.ps1`. |
| 17 | Release notes gate | PARTLY | Install already runs only after `verifyApk()` passes. Missing: compare release tag/`release.version` with manifest `versionName` of the downloaded APK; notes not shown in the installer flow. |
| 18 | Smoke test expansion | TRUE | `smoke.yml` only launches `HomeActivity` and checks crash buffer. |

## 2. Blockers and choices

- **Workflow edits need a token with `workflow` scope.** The current saved token cannot push changes under `.github/workflows/` (that is why `smoke.yml` stayed untracked). Item 1 and the workflow parts of items 10/13/15 need either a new PAT with `workflow` scope or a manual add in the GitHub web UI. All app-code items are not blocked.
- **Item 5 (drop `MANAGE_EXTERNAL_STORAGE`)** changes how "All files" browsing works. Plan: keep MediaStore for media; use SAF tree URIs (`ACTION_OPEN_DOCUMENT_TREE` + `takePersistableUriPermission`) for `AllFiles`, `FolderBrowser`, `TreeFolderActivity`; remove the "All files access" opt-in screen and the permission from the manifest.
- **Item 4 (backup):** exclude `file` path `.` and `database` path `.` and `external` path `.` in both rules files, for cloud backup and device transfer (toolbox is re-downloadable, so no transfer).
- **Item 6 (HTTP):** test `https://` for the 7 sites first. If a site has no HTTPS, remove it from `sites.json` and show the "opens in browser only" note in the site card instead.

## 3. Order of work (each block = one release, build lite + full, `check.ps1`, phone test, commit, tag, push, CI check, log in `EverthingMoe.md`)

### First: v1.171 — Updater safety + backup rules (P0 items 2, 3, 4)
1. `AppUpdater.verifyApk`: return a result code (`OK`, `DIGEST_MISSING`, `DIGEST_WRONG`, `VERSION_BAD`, `SIGNER_CHANGED`, `NOT_NEWER`). Require `sha256:` digest; compare APK `versionName` with `release.version`.
2. On `SIGNER_CHANGED`: show a dedicated dialog/screen: "This release uses a new signing key. Uninstall EverythingMoe, then install the APK from the release page." Do not retry automatically.
3. `HomeActivity`: one-time notice for builds with `versionCode <= 1.152`.
4. `backup_rules.xml` + `data_extraction_rules.xml`: exclude `file` `.`, `database` `.`, `external` `.` (and `file` `toolbox` is covered).
5. Verify with `apksigner verify --print-certs` (cert stays `5ce13e09…f6433`).

### v1.172 — Item 6: dead HTTP URLs + download guard
1. Test `https://` variants for the 7 sites; replace or remove each.
2. `Downloader.find` / iframe extractor / `Hls`: reject `http://` up front with "This site has no HTTPS, so EverythingMoe cannot open it."
3. `BrowserActivity.onReceivedError`: special text for cleartext-blocked `http://` main-frame loads (also covers Part 2 #9).

### v1.173 — Item 1 (workflow) + item 10 (mapping) + check.ps1 in CI
1. `git add .github/workflows/smoke.yml`; delete `EverythingMoe/ci/build.yml`; add a `check` job that runs `./EverythingMoe/check.ps1`; add `pull_request` (already present) and `actions/cache` for `EverythingMoe/libs` + `ffmpeg-android` keyed on `fetch-libs.ps1`.
2. `build.yml`: upload `mapping.txt` as an artifact and release asset.
3. Needs the token with `workflow` scope (see blockers). If still missing, do the local edits and ask the user to push with a workflow-scope token.

### v1.174 — Items 7 + 8 (userscripts pinning, toolbox fallback)
1. `Userscripts.verifyRequireDigest`: missing digest → blocked; add "load anyway for this script" choice; trim `REQUIRE_HOSTS` to hosts actually used.
2. `OfflineToolbox`: fallback URL → immutable tag URL `…/releases/download/v1.162/toolbox-web.zip`; on fallback SHA mismatch show "A newer toolbox exists — update the app."

### v1.175 — Item 5 (`MANAGE_EXTERNAL_STORAGE` removal)
1. Remove permission from manifest and the opt-in UI; route All files / FolderBrowser / TreeFolderActivity through persisted SAF tree URIs; keep MediaStore paths for media.
2. Phone test: My Files folder browser, archive extract location picker, Downloads.

### v1.176 — Item 9 (pack publishing) + item 11 (OfflineToolbox Job) + toolbox features 1, 2, 3, 7, 8
1. `publish-pack.ps1 -Zip -Version`: validate zip (`index.html`, `assets`), write manifest with `files`/`unpacked`, upload; keep app releases from re-uploading unchanged packs (or dedicated `packs` tag).
2. Resumable download (`.part` + `Range`), manifest `files`/`unpacked` check in `unpack()`, update check on `OfflineToolboxActivity` resume + version label, WebView settings hardening (`setAllowContentAccess(false)`, geolocation off, database off), Storage row version.
3. `OfflineToolbox`: single `Job` object with own cancel flag, `volatile` reference.

### v1.177 — Item 13 (texts + bn + catch cap) + item 14 (cleanup)
1. Move 36 strings to `values/strings.xml` (+ `values-bn`), mark symbol keys `translatable="false"`, add reverse bn check to `check.ps1`, cap `catch (… ignored)` count.
2. Delete `build-test/`, stale `.aab`/`.apk` files; keep `.gitignore` rules.

### v1.178 — Item 12 + item 16 (tests harness)
1. `applySecureScreens` in GooglePasswordsActivity, BackupActivity (and Profile/Settings/DriveAuth where needed).
2. `tests/` plain-Java runner + `run-tests.ps1`; make targets package-private; first tests: `ToolboxBridge.safeName/extensionFor`, `OfflineToolbox.isHex` + marker/fetchPack validation, `AppUpdater` digest/verify decisions, `Userscripts.allowedRequireUrl/verifyRequireDigest`, `Blocker`/`XGate.matches`. Wire into `check.ps1`.

### Later — P2 item 15 (class splits) and Part 2 remaining (4, 5, 6, 10, 11, 12, 15, 17, 18)
- Browser: Safe Browsing, bridge call budget, userscript provenance panel.
- Toolbox: local zip install, open-after-save (`FileProvider`), "Ask where to save".
- Split big classes with the listed seams, starting with `MyFilesActivity` (model / selection / renderer / actions).
- `check-libs.ps1` + weekly schedule; release-notes gate; smoke test expansion.

## 4. Rules for every release
- Build lite + full, `check.ps1` passes, phone test on RMX5003, Block screenshots restored to on, phone left on launcher.
- Commit, tag `vX.YZ`, push → CI publishes 6 assets; check release assets; append log to `D:\1. Ai\chat\EverthingMoe.md`; clean temp files.
- Do not commit `.github/workflows/smoke.yml` until a workflow-scope token is available.

## 5. Speed, size, brains, toys — bench plan check (2026-12-21)

Checked the second audit ("Make EverythingMoe smooth, lean, resourceful, feature-packed") against the code at v1.170.

### 5.1 What is wrong or already done

| Claim | Verdict | Evidence / correction |
|-------|---------|------------------------|
| Baseline 144 files / 62,928 lines | WRONG | 168 files / 73,667 lines. `MediaLibraryActivity` 2,477 (not 2,348); `VideoPlayerActivity` 3,186 (not 2,994). |
| Full APK 36.5 MB, `lib/arm64-v8a` 32.6 MB, lite 8.9 MB / 6.3 MB split | TRUE | `EverythingMoe.apk` 38,243,948 B (36.5 MiB); arm64 libs 32.6 MB; lite universal 9,309,125 B (8.9 MiB); splits 6.65 MB / 6.51 MB. |
| 0 `RecyclerView`, 38 `ScrollView`, 60 `Bg` sites, 7 `Executors` | PARTLY | 0 `RecyclerView` ✓; 41 `new ScrollView`/`new HorizontalScrollView` call sites in 36 files; **65** `Bg.start/thread` sites; 7 `Executors.*` ✓ (DnsVpn, Downloads, Icons ×2, OfflineToolbox, Photos, VideoThumbs). |
| 1.1 UI-thread scans | TRUE | `MyFilesActivity.render()` → `buildRows()` (line 603) on the UI thread → `ensureEntries()` (MediaStore query, `installedPackages()`, `getPackageArchiveInfo` line 1180), `ensurePhotos()` → `Photos.scan()`. `MediaLibraryActivity.onResume()` (132) → `load()` (390) → `MediaItem.scan()` → `drawList()` (408-409) for the photo tabs. |
| 1.2 Lists rebuild all views | TRUE | `render()` calls `content.removeAllViews()` and inflates every row into a `ScrollView`. **"Row holds views" is wrong**: `Row` stores data only (key, name, path, size, …). The cost is the view tree. |
| 1.3 LRU caches by entry count | TRUE | `Icons.MEMORY` 120 entries, `PORTRAITS` 8, `CUTS` 8; no `sizeOf` override. |
| 1.3 `Icons.java:774` pool "never shuts down" | WRONG | `sweep.shutdown()` is at line 811. It is after the loop, not in `finally`. Still replace with the shared pool (`Icons.POOL`, 6 threads, line 53) and `Bg` pools. |
| 1.4 One shared pool | TRUE | `Bg.thread()` makes a new `Thread` for each task (65 call sites). |
| 1.5 Startup work | TRUE | `MoeApp.onCreate()` lines 27-33: `Security`, `LockGate`, `CrashLog`, `Sync.schedule`, `DriveSync.schedule` all run before the first frame. `Sync` and `DriveSync` already use `JobScheduler` (no wakelocks; `Sync` sets `NETWORK_TYPE_ANY`), so only deferral is needed. `Catalog` caches the parsed list statically (`Catalog.java:105-118`); the first parse runs on the UI thread from `HomeActivity` (243, 307); there is no warm-up. |
| 1.6 Debounce search | TRUE | `MyFilesActivity` 448-461: every text change calls `renderContentOnly()`. `MediaLibraryActivity` ~252: `drawList()` on each change. |
| 2.1 R8 keep rule | TRUE | `proguard-rules.pro:5` `-keep class com.everythingmoe.app.** { *; }`. R8 runs in `build.ps1:541-545`; `mapping.txt` written at 544, not uploaded. |
| 2.2 FFmpeg / splits / AAB | PARTLY | Full uses `ffmpeg-kit-full-8.1.7.aar` (maintained fork, pinned SHA, `build.yml`). CI builds only the universal full and lite APKs. `-SplitAbi` (`build.ps1:575`) and `-AppBundle` (`build.ps1:616`) exist but CI does not use them. The stale `.aab`/split `.apk` files came from local runs. |
| 2.2 Asset sizes | PARTLY | `sites.json` 777 KB raw / 117 KB in APK; `userscript-406070` 1.41 MB / 267 KB; `ads.txt` **977 KB** raw (plan said 0.4 MB) / 410 KB; `trackers.txt` **995 KB** raw (plan said 0.3 MB) / 306 KB. Total ~1.1 MB compressed. |
| 2.3 `largeHeap` true | TRUE | `AndroidManifest.xml:42`. |
| 2.3 VideoPlayer releases in `onStop`? | ALREADY DONE | `releasePlayer()` runs in `onStop` (line 3000) and `onDestroy` (3129). No work needed. |
| 2.4 Resumable downloads (Range + `.part`) | ALREADY DONE | `Downloads.java`: multi-connection Range parts (line 186), `paused` state (164-166), network-loss auto pause and `resumeWaiting()` (289), Wi-Fi-only (238), `speed` field (82), 2-thread pool (176). `DownloadsActivity` already has pause/resume per job (431-434) and a connections setting. What is missing: retry button, per-file speed text, a real queue screen, and Range for the toolbox pack. |
| 2.4 `Icons` conditional requests / single-flight | TRUE (missing) | No ETag / `If-Modified-Since`; no single-flight map. |
| 2.4 `WebSetup` dead WebSQL flag | TRUE | `setDatabaseEnabled(true)` at `WebSetup.java:27`. |
| 3.x reuse pack infra, `Net`, storage dashboard, diagnostics, `Catalog.audit()` | TRUE (all missing) | `OfflineToolbox` is toolbox-only; fetch logic is spread over `Icons`, `Userscripts`, `AppUpdater`, `OfflineToolbox`, `Sync`. `StorageActivity` shows the toolbox row only; `CrashLog` exists; `Catalog.audit()` does not exist. |
| 4 feature hooks | PARTLY | `BrowserTabs.java` exists ✓. `PdfToolsActivity` uses framework `PdfDocument` / `PdfRenderer` only — **no PDF library is vendored**, so sign and real compression need new code or a pinned lib. `PhotoEditorActivity` exists ✓. No `AppWidgetProvider` (widgets are new). Manifest has no `ACTION_SEND` filter (only `DriveAuthActivity` `VIEW` for OAuth), so share target is new. No `SubtitleController`; subtitle code is `Subtitles.java`, `SubtitleSearch.java`, `ExoPicture.java`. `Themes` exists ✓. |

### 5.2 Corrected bench order (each block = one release)

This order replaces the v1.172+ version numbers in section 3. Section 3 items that are security/safety (updater, backup, http fix, workflow/check job, MANAGE removal, secure screens, test harness) still run as soon as their slot is free; put them before a bench block when a release has room for only one.

Measure before and after each block: `adb shell am start -W` (cold and warm), `dumpsys gfxinfo com.everythingmoe.app framestats` while scrolling, `dumpsys meminfo`, APK size (`ls -l`), and full phone test. Write the numbers in the release log.

1. **v1.172 — Threads and caches (low risk).** `Bg` gets `IO` (3), `IMAGE` (4), `SINGLE_IO` (1, ordered), `compute` (cores−1), all daemon threads with names; add `Bg.io(work)` / `Bg.image(work)`. Move `Icons.POOL`, `Photos.POOL`, `VideoThumbs.POOL`, `Downloads.pool`, the `Icons` sweep and the `OfflineToolbox` single executor to it (keep `DnsVpnService` pool separate). `Icons` caches: override `sizeOf` = `getByteCount()/1024`, cap `MEMORY` 16 MB, `PORTRAITS` 12 MB, `CUTS` 4 MB. Drop `setDatabaseEnabled(true)`. Add ETag/`If-Modified-Since` and single-flight to icon fetch.
2. **v1.173 — Off-thread scans and debounce.** Add `Scan` (single-thread executor, generation counter): `render()` paints from cache at once, stale cache fires `scan` and swaps rows on the main thread. Use it for `MyFilesActivity.ensureEntries/ensurePhotos/folderRows` and `MediaLibraryActivity.load()`. Debounce both search fields by 150-200 ms. Warm `Catalog` in `MoeApp` on a background thread; move `Sync.schedule`/`DriveSync.schedule` behind `postDelayed(1500)`.
3. **v1.174 — Adapters for the two big lists.** Use `ListView` + `BaseAdapter`/`ViewHolder` (MyFiles) and `GridView` (MediaLibrary photos) with `convertView` recycling — zero new deps, fits the no-Gradle build. `Row` keeps data only. Load first 200 rows, append the next page near the end. Thumbnails bind in `getView` with a tag check. Selection mode updates only visible rows. Remove `renderKeepScroll`.
4. **v1.175 — R8 tightening.** Replace the full keep with: manifest classes (activities/services/receivers/providers — `build.ps1` already makes the manifest; add `-keep class com.everythingmoe.app.MoeApp`), `-keepclasseswithmembers class * { @android.webkit.JavascriptInterface <methods>; }`, keep existing library keeps, keep the enum rule. Add `-allowaccessmodification`. Skip `-repackageclasses` until checked that nothing loads app classes by name. Test full + lite on the phone after each rule change (userscript bridge, toolbox bridge, archive open, player, update screen). Upload `mapping.txt` (needs workflow-scope token).
5. **v1.176 — Packs and downloads.** Extract `PackInstaller` from `OfflineToolbox` (manifest, SHA, `.part` + `Range` resume, staged unpack, marker, `files`/`unpacked` check). Use it for the toolbox pack and the tracker/ads lists. Toolbox screen: version label, update badge, resume. Downloads: add retry, per-file speed, retry-on-tap; keep pool at 2.
6. **v1.177 — Brains.** `StorageActivity` breakdown (cache, downloads, toolbox, updates, logs) with one-tap clear and free-space check before big ops. Diagnostics panel in `CrashLog` (WebView version, free space, last crash, pack version, export text). `Catalog.audit()` in `check.ps1`: every `sites.json` URL must be `https://`. Command palette in `HomeActivity` (sites + files + downloads + tools).
7. **v1.178 — Toys.** Browser: tab groups + session restore (extend `BrowserTabs` with saved JSON), reader mode via CSS injection. Subtitle presets + per-title offset memory. PDF batch (merge/split via render → `PdfDocument`; compress-to-size for images into PDF; signing only if a pinned lib is added). Image toolkit batch resize/convert/PDF. Widgets (quick download toggle, toolbox, storage). Two-pane layout when `screenWidthDp >= 600` for MyFiles and MediaLibrary. Material You accent via `Ui.ACCENT` on Android 12+. Haptics and predictive-back. `ACTION_SEND` share target for text/links/files. Per-ABI APKs + AAB in CI (after checking the updater and log rules).

Size note: the 32.6 MB FFmpeg tax is the full flavor. A smaller FFmpeg variant is a separate decision (codec list must be checked against `Packed`/`FFmpegScreen`). Do not change it in the same release as perf work.

### 5.3 New `check.ps1` assertions to add (static guards)

- `Bg.java` is the only file with `new Thread(` or `Executors.new` (after step 1).
- `Icons.java` caches override `sizeOf`; no `setDatabaseEnabled(true)` in `WebSetup.java`.
- `MyFilesActivity` and `MediaLibraryActivity` contain no `content.removeAllViews()` for list rows and no direct `renderContentOnly()` / `drawList()` inside a `TextWatcher` (debounce check).
- `proguard-rules.pro` must not contain `-keep class com.everythingmoe.app.**`; must contain the `@JavascriptInterface` keep.
- `sites.json`: every `url` value starts with `https://` (catches the 7 dead HTTP entries).
- `mapping.txt` exists in the build output; workflow files upload it (needs workflow token).
- Count caps so the old pattern cannot come back: `catch (… ignored)` count, hardcoded `Ui.label(..., "` count, `Bg.start/thread` site count (zero after step 1), `new ScrollView` count (must not grow).
- Smoke test lines for the emulator: open `MyFilesActivity`, open a folder, open `MediaLibraryActivity`, scroll, open `HomeActivity`; record `am start -W` cold/warm in the log. R8 build check: launch, open a site, open the userscript menu, open the toolbox screen.
