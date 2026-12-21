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
