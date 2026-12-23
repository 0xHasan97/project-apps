# EverythingMoe — work plan (2026-12-23, at v1.177)

This file replaces the audit of v1.170. It lists only status that was checked in the code.
Checked on commit `e0f8720` (main). `EverythingMoe/` at `e0f8720` is the same tree as `0fe44e6` (v1.177).
No Gradle: builds use `build.ps1`, checks use `check.ps1`. Manifest version: 1.177 / 179.

## 0. Fixed rule — do not change the storage layer again

- `AllFiles.java` and `FolderBrowser.java` stay on **direct file access**. The app keeps the
  "All files access" opt-in (`MANAGE_EXTERNAL_STORAGE` in `AndroidManifest.xml`,
  `Extras.allFilesEnabled`). Do not remove that permission or that screen.
- **Do not rewrite `AllFiles.java` or `FolderBrowser.java` to SAF** (Storage Access Framework) again.
  Do not add SAF tree pickers, SAF document listing, or SAF archive extract.
  The SAF rewrite in v1.178 (`532dd4c`) was fully reverted. Never do it again.
- Do not plan, propose, or start this change in any release.

## 1. Shipped and verified (in the v1.177 tree)

| Area | Status | Where to check |
|------|--------|----------------|
| Updater safety: `verifyApk` result codes, required `sha256:` digest, tag version = APK `versionName`, new-key screen, old-key notice | done (v1.171) | `AppUpdater.java`, `HomeActivity.java` |
| Backup rules exclude `file`, `database`, `external` | done (v1.171) | `res/xml/backup_rules.xml`, `data_extraction_rules.xml` |
| `applySecureScreens` in the 5 named activities | done | `GooglePasswordsActivity`, `BackupActivity`, `ProfileActivity`, `SettingsActivity`, `DriveAuthActivity` |
| No `http://` site URLs; download and player reject `http://`; clear error text for blocked http | done (v1.173) | `assets/sites.json`, `Downloader.java`, `Hls.java`, `BrowserActivity.onReceivedError` |
| `EverythingMoe/ci/build.yml` duplicate removed | done | folder `ci/` no longer exists |
| `publish-pack.ps1 -Zip -Version` (validate, manifest, upload); lists pack upload path | done (v1.176) | `publish-pack.ps1` |
| Toolbox pack: `PackInstaller` (.part + Range resume, `files`/`unpacked` check, marker), single `Job`, version row, WebView hardening (`setAllowContentAccess(false)`, geolocation off, database off) | done (v1.176) | `PackInstaller.java`, `OfflineToolbox.java`, `OfflineToolboxWebActivity.java`, `OfflineToolboxActivity.java`, `WebSetup.java` |
| Userscript `@require`: missing digest blocked, per-script "load anyway" (`allowUnpinned`) | done (v1.176) | `Userscripts.java` |
| Shared threads in `Bg`; no raw `new Thread(` outside `Bg.java`; no `Executors.new` outside `Bg.java`/`DnsVpnService.java`; `Icons` caches capped by bytes (`sizeOf` x3) | done (v1.177) | `check.ps1` asserts this |
| Bangla strings check (forward and reverse) | done | `check.ps1` lines ~186-195 |
| Cleanups: `build-test/`, old `.aab`/split `.apk` files | done (v1.177) | working tree |

v1.178 (`532dd4c`: SAF screens, all labels in `strings.xml` + bn, plain-Java tests) was reverted by
`e0f8720`. Reason: SAF rewrite is not wanted (rule 0), and its new tests broke the CI release job
under PowerShell 7. Tag `v1.178` was deleted on the remote. No v1.178 release exists.

## 2. Open items (checked at v1.177)

### P1 / P2 from the v1.170 audit
- **Item 13 — labels and catch cap:** 42 `Ui.label(..., "literal")` calls are left. `catch (... ignored)`
  count is 436. `check.ps1` does not check either count yet. The `strings.xml` + `values-bn/strings.xml`
  move from v1.178 is gone; if redone, do it without SAF changes and test `run-tests.ps1` under both
  `powershell.exe` and `pwsh` before release.
- **Item 15 — class splits:** `MyFilesActivity.java` 6,727 lines, `VideoPlayerActivity`
  ~3.2k, `BrowserActivity` ~2.6k, `MediaLibraryActivity` ~2.5k, `FileViewerActivity` ~2.0k.
- **Item 16 — tests harness:** `tests/` and `run-tests.ps1` do not exist now. CI has no `check` job
  in the committed workflows.
- **Item 1 — smoke workflow:** `.github/workflows/smoke.yml` is untracked locally (has a `check` job
  that runs `check.ps1`). `.github/workflows/build.yml` has local edits (mapping upload, pack `files`).
  Neither can be pushed with the current token (needs `workflow` scope).

### Part 2 (toolbox and browser)
- No Safe Browsing switch in the manifest.
- No call budget in `BrowserBridge.java`.
- No userscript provenance panel in `UserscriptsActivity.java`.
- No "Ask where to save" (`ACTION_CREATE_DOCUMENT`) and no "Open" after save in `ToolboxBridge.finishSave`
  (it only shows a Toast; there is no `FileProvider` for saved files).
- No local-zip install in `OfflineToolboxActivity.java`.
- No `check-libs.ps1`; no weekly workflow.
- Release notes gate (compare release `version` with APK `versionName`): partly done in `AppUpdater`.
- Smoke test expansion: not done (local `smoke.yml` only launches `HomeActivity`).

### Bench plan leftovers (section 5.2 / 5.3 of the old plan)
Done: step 1 (threads + caches + ETag/single-flight in `Icons`), step 4 partly (R8 mapping uploaded in
the local `build.yml` only). Open: off-thread scans + debounce (step 2), `ListView`/`GridView` adapters
(step 3), R8 tightening and its `check.ps1` rules (step 4), storage breakdown, diagnostics panel,
`Catalog.audit()`, command palette (step 6), and the bench toys: reader mode, tab groups restore,
subtitle offset memory, PDF batch, image batch, widgets, two-pane layout, Material You accent,
`ACTION_SEND` share target, per-ABI APKs + AAB in CI (step 7).

## 3. Blocker

- **Workflow token:** the saved GitHub token has `repo` scope only. `.github/workflows/*` edits stay
  local until a token with `workflow` scope is available (or the user adds the files in GitHub web UI).

## 4. Next releases (one block = one release)

Each release: build lite + full, `check.ps1` passes, phone test on RMX5003, commit, tag, push,
check CI and release assets, append the log in `D:\1. Ai\chat\EverthingMoe.md`, clean temp files.
Version starts again at **v1.179** (manifest 1.179 / 180).

- **v1.179 — small safe items:** Safe Browsing switch (manifest meta-data), `BrowserBridge` call budget,
  userscript provenance panel in `UserscriptsActivity`, "Open" after save in `ToolboxBridge.finishSave`.
  No SAF changes.
- **v1.180 — checks:** `check-libs.ps1` (hash check against `fetch-libs.ps1` pins) + `check.ps1` additions
  (literal label count, catch cap, sites all `https://`). Tests harness again only with a `pwsh`-safe
  runner (splat args: `& $java @args`), do not use a comma list.
- **v1.181 — toolbox:** local-zip install, "Ask where to save", `FileProvider` for saved files.
- **Later:** class splits starting with `MyFilesActivity`; release notes gate; smoke expansion;
  bench steps 2, 3, 4, 6, 7 as listed in section 2.

## 5. Rules for every release

- Do not change the storage layer (section 0).
- Build lite + full, `check.ps1` passes, phone test on RMX5003, phone left on launcher, screen rotation
  and Block screenshots restored.
- Commit, tag `vX.YZ`, push. CI publishes the release assets. Check them.
- Do not commit `.github/workflows/smoke.yml` or `.github/workflows/build.yml` changes until a
  workflow-scope token is available.
- Do not add `Ui.label(…, "literal")` with a literal; use `strings.xml` + `values-bn/strings.xml`.
- Do not add `catch (... ignored)`.
