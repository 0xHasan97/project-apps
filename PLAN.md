# EverythingMoe — work plan (2026-12-24, at v1.182)

This file replaces the audit of v1.170. It lists only status that was checked in the code.
No Gradle: builds use `build.ps1`, checks use `check.ps1`. Manifest version: 1.182 / 183.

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
| Safe Browsing manifest switch, `BrowserBridge` call budget (30 calls / 10 s), Script details dialog on long press, Open/Done dialog after toolbox save | done (v1.179) | `AndroidManifest.xml`, `BrowserBridge.java`, `UserscriptsActivity.java`, `ToolboxBridge.java`; `check.ps1` section 16 |
| `check-libs.ps1` (SHA-256 pins from `fetch-libs.ps1` + `fetch-native.ps1`); `check.ps1` guards: `Ui.label` literal count cap 56, `catch (ignored)` cap 436, sites all `https://` | done (v1.180) | `check-libs.ps1`, `check.ps1` sections 1 and 16 |
| Toolbox local-zip install (`PackInstaller.installLocalAsync`, safe unpack, size cap), "Ask where to save" (`ACTION_CREATE_DOCUMENT`, cache temp, `onSaveResult`), `FileProvider` for saved files (`SavedFiles`, `file_paths.xml`, R8 keep) | done (v1.181) | `PackInstaller.java`, `OfflineToolboxActivity.java`, `OfflineToolboxWebActivity.java`, `ToolboxBridge.java`, `SavedFiles.java`, `AndroidManifest.xml`, `proguard-rules.pro`; `check.ps1` section 18 |

v1.178 (`532dd4c`: SAF screens, all labels in `strings.xml` + bn, plain-Java tests) was reverted by
`e0f8720`. Reason: SAF rewrite is not wanted (rule 0), and its new tests broke the CI release job
under PowerShell 7. Tag `v1.178` was deleted on the remote. No v1.178 release exists.

## 2. Open items (checked at v1.177)

### P1 / P2 from the v1.170 audit
- **Item 13 — labels and catch cap:** 56 `Ui.label(..., "literal")` calls are left. `catch (... ignored)`
  count is 436. `check.ps1` caps both counts (56 and 436), so they cannot grow. The `strings.xml` +
  `values-bn/strings.xml` move from v1.178 is gone; if redone, do it without SAF changes and test
  any new tests under both `powershell.exe` and `pwsh` before release.
- **Item 15 — class splits:** `MyFilesActivity.java` 6,584 lines (cut 1 `MyFilesUtil` done in `f654be8`),
  `VideoPlayerActivity` ~3.2k, `BrowserActivity` ~2.6k, `MediaLibraryActivity` ~2.5k,
  `FileViewerActivity` ~2.0k.
- **Item 16 — tests harness:** `tests/` and `run-tests.ps1` do not exist now. CI has no `check` job
  in the committed workflows.
- **Item 1 — smoke workflow:** done 2026-12-23 (commit `15bc865`): `.github/workflows/smoke.yml`
  pushed (has a `check` job that runs `check.ps1`). `.github/workflows/build.yml` edits pushed
  (mapping upload, pack `files`, lists pack build/upload). CI runs on push to `main`.
  First emulator run failed because the runner splits lines; fixed on one line in `664bc22`.
  Smoke run `51259247812` on `664bc22` passed (check, build, emulator).

### Part 2 (toolbox and browser)
Done in v1.179: Safe Browsing switch, bridge call budget, userscript provenance panel, Open after save.
Done in v1.180: `check-libs.ps1` (no weekly workflow yet; the workflow needs a workflow-scope token).
Done in v1.181 (2026-12-24): local-zip install in the toolbox (`PackInstaller.installLocalAsync`,
`install from file` button), "Ask where to save" (`ACTION_CREATE_DOCUMENT` + cache temp),
`FileProvider` for saved files (`SavedFiles`, `res/xml/file_paths.xml`, R8 keep rule).
Still open:
- Release notes gate: done in v1.184. `UpdateNotes` cleans the release body and compares the tag with `versionName`; the update offer shows the notes of the offered version, and `verifyApk` checks the APK `versionName` against the release tag before install.
- Smoke test expansion: not done (local `smoke.yml` only launches `HomeActivity`).

### Next items after v1.181 — plan (2026-12-23)

Rule 0 still holds for every step: `AllFiles.java` and `FolderBrowser.java` stay on direct file access
with `MANAGE_EXTERNAL_STORAGE`. No SAF rewrite, no SAF tree picker in the file screens.

- **v1.182 — class split, step 1 (`MyFilesActivity`):** DONE — 6,727 -> 3,647 lines across six
  helpers (`MyFilesUtil`, `MyFilesPopups`, `MyFilesTiles`, `MyFilesPicker`, `MyFilesArchive`,
  `MyFilesViews`, `MyFilesActions`). Note: the user allowed changes to `AllFiles.java` and
  `FolderBrowser.java`, but rule 0 still applies (direct file access, `MANAGE_EXTERNAL_STORAGE`,
  no SAF rewrite). Move pure helpers and data out of the
  6,727-line activity in small cuts, one commit per cut, build after each cut. Cut 1 `MyFilesUtil.java`
  done (`f654be8`): `isInside`, name tests, `compareBy`, `monthDay`, `dayGroup`, size text
  (`usedSize`, `nominalBytes`, `totalSize`, `effectiveTotal`), `uniqueTarget`, `freeLine`.
  Cut 2 done: `MyFilesPopups.java` holds the popup card builder (`build`), `measure`,
  `showAtPoint`, `showAt`, `dismissAll`, `dismissSub`, `main/sub` windows and the last popup
  point. Cut 3 done: `MyFilesTiles.java` holds the row and tile builders (`listRow` + `RowHolder`
  recycling, `gridTile`, `photoTile`, `extTag`, `photoWaveTile`, `fileWaveTile`).
  Cut 4 done: `MyFilesPicker.java` holds the picker screen (`buildRows`, `draw`, `drawDock`,
  `deviceRow`, `pickerTop`, `pickerTitle`, `root`); `MyFilesArchive.java` holds the archive
  actions (`source`, `open`, `close`, `askPassword`, `load`, `openEntry`). The host exposes the
  picker and archive state as package-private fields.
  Cut 5 done: `MyFilesViews.java` holds the screen drawing (drawContent, home, sources, albums,
  tab strip, list/grid/waterfall painting, FilesAdapter and the row icon helpers).
  Cut 6 done: `MyFilesActions.java` holds the selected-row actions (share, tags, copy, move,
  delete, rename, lock, shortcuts, details, compress).
  `MyFilesActivity` is 3,647 lines; `check.ps1` guards all helper classes and caps the activity
  at 3,700 lines. Goal below 4,000 lines is reached, no behavior change.
  Same split for `FolderBrowser` (1,136 -> 407 lines): `FolderBrowserViews.java` holds the cards,
  rows and selection bar; `FolderBrowserActions.java` holds the row menu, copy, move, delete,
  zip, rename and details. `AllFiles.java` (144 lines) stays as it is. Rule 0 still holds:
  direct file access, `MANAGE_EXTERNAL_STORAGE`, no SAF tree picker (checked by `check.ps1`).
  `check.ps1` guards both helpers and caps `FolderBrowser` at 450 lines.
- **v1.183 — label move with tests:** move the remaining `Ui.label(..., "literal")` calls to
  `R.string` keys in `res/values/strings.xml` + `res/values-bn/strings.xml`, one file at a time.
  Harness done: `tests/com/everythingmoe/app/TestMain.java` + `MediaFiles.java` stub, runner
  `run-tests.ps1` (splat args `& $javacCmd.Source @compileArgs`, `& $javaCmd.Source @runArgs`,
  checked by `check.ps1` section 19). `RequireDigest.java` holds the `@require` pin check now
  (plain Java, no Android), and `Userscripts.verifyRequireDigest` calls it. 31 tests pass.
  All `Ui.label` literals are moved (56 -> 0, including `FFmpegScreen.java` in the full
  source folder), and the `check.ps1` literal cap is 0. DONE.
- **v1.184 — workflow push needs:** with the workflow-scope token, add the weekly `check-libs`
  workflow (`.github/workflows/check-libs.yml`, schedule + `workflow_dispatch`), wire the release
  notes gate, and keep `smoke.yml` running `check.ps1` and the tests. Push and check the first run.

### Native office and liquid-glass UI (evaluated 2026-12-24)

Decision: do not embed Univer or quickLiquid now. Rule 0 still holds: `AllFiles.java` and
`FolderBrowser.java` stay on direct file access. No SAF pickers, no paid service, no telemetry.

- **Office documents — Univer (`dream-num/univer`, Apache-2.0 core):** measured 2026-12-24 with
  esbuild (minified, one file): Sheets core preset 12.6 MB raw / 2.9 MB gzip; Docs core preset
  8.9 MB raw / 2.1 MB gzip; npm install 194 MB (build time only). For scale: lite APK is 9.2 MB
  now and full is 38.2 MB, so the lite APK would grow to about 12 MB (sheets) or 14 MB with both.
  Phone WebView is 159.0.8154.107 (Chrome 159) on Android 16, above Univer's Chrome 88 target;
  the app already serves local pages through `WebViewAssetLoader` (`appassets.androidplatform.net`),
  so offline WebView fit is OK on this phone. The blocker is the licence: the Apache-2.0 core has
  basic Sheets/Docs editing in Univer's own snapshot format only. XLSX/DOCX/PPTX import and export
  are in the commercial Exchange/Server SDK (Freemium: watermarked, 10 clean exports a month;
  Business from $99/month or $1,000/year). The package also pulls `@univerjs/telemetry`, which
  would need turning off. Real Word/Excel/PPT files are the use case, so the free core does not
  cover it, and a paid service breaks the rule above. **Next:** keep Java `FileViewerActivity`
  and `PdfToolsActivity` for reading. If editing is wanted later, first test a small in-app
  format (CSV/TSV/Markdown/HTML table viewer or editor) or re-check Univer only if a free
  import/export path appears.
- **Liquid-glass UI — quickLiquid (`amarnath3003/quickLiquid`, MIT):** npm `quick-liquid` 0.2.0,
  zero dependencies, 856 KB unpacked. It is a web library (DOM/SVG displacement maps and CSS
  backdrop, validated in Chromium), not a native Android view library. CSS `backdrop-filter`
  works in WebView (Chrome 76+). Native Android facts: `RenderEffect.createBlurEffect` needs
  API 31+ (Android 12+); `RuntimeShader` (AGSL) needs API 33+ (Android 13+); cross-window blur
  (`Window.setBackgroundBlurRadius`, `blurBehindRadius`) is API 31+ but only on selected devices
  below Android 17 QPR2, and `RenderEffect` can only blur content in its own window/node, not
  views behind a sibling. The test phone is Android 16 (API 36), so it supports both. **Next:**
  skip quickLiquid for native screens. Only try a small native blur layer behind an Extras
  switch, off by default: blur one or two small surfaces (popup `Pop` cards, player top/bottom
  bars), use `RenderEffect` on API 31+, and a flat colour or PNG fallback below. No glass on file
  screens and no new heavy animation. Measure GPU cost, FPS and battery on RMX5003 before
  shipping. Web pages may use simple CSS glass only if the asset stays small.

### Bench plan leftovers (section 5.2 / 5.3 of the old plan)
Done: step 1 (threads + caches + ETag/single-flight in `Icons`), step 4 partly (R8 mapping uploaded in
the local `build.yml` only). Open: off-thread scans + debounce (step 2), `ListView`/`GridView` adapters
(step 3), R8 tightening and its `check.ps1` rules (step 4), storage breakdown, diagnostics panel,
`Catalog.audit()`, command palette (step 6), and the bench toys: reader mode, tab groups restore,
subtitle offset memory, PDF batch, image batch, widgets, two-pane layout, Material You accent,
`ACTION_SEND` share target, per-ABI APKs + AAB in CI (step 7).

## 3. Blocker

- None for workflows: on 2026-12-23 the user gave a GitHub token with `workflow` scope. The local
  workflow edits were pushed (commit `15bc865`).
- Note: that token is broad (repo, workflow, admin, delete_repo). It was shown in chat. Rotate it
  when it is no longer needed.

## 4. Next releases (one block = one release)

Each release: build lite + full, `check.ps1` passes, phone test on RMX5003, commit, tag, push,
check CI and release assets, append the log in `D:\1. Ai\chat\EverthingMoe.md`, clean temp files.
Version starts again at **v1.179** (manifest 1.179 / 180).

- **v1.179 — small safe items:** Safe Browsing switch (manifest meta-data), `BrowserBridge` call budget,
  userscript provenance panel in `UserscriptsActivity`, "Open" after save in `ToolboxBridge.finishSave`.
  No SAF changes.
- **v1.180 — checks (DONE, released 2026-12-23, commit `6b176ce`):** `check-libs.ps1` + `check.ps1` guards
  (literal label cap 56, catch cap 436, sites all `https://`, v1.179 feature asserts). Tests harness still open;
  if added, use a `pwsh`-safe runner (splat args: `& $java @args`), never a comma list.
- **v1.181 — toolbox (DONE, released 2026-12-24, commit `0bdcb56`):** local-zip install
  (`PackInstaller.installLocalAsync`, `Install from file`), "Ask where to save"
  (`ACTION_CREATE_DOCUMENT` + cache temp + `onSaveResult`), `FileProvider` for saved files
  (`SavedFiles`, `file_paths.xml`, R8 keep rule, authority `.files` per flavour).
  CI run `51488926721` (run 382) success with 10 release assets; lists pack v381 re-uploaded
  with `publish-pack.ps1 -Upload`. Phone test (full build, then removed): local zip installed
  from the picker, Ask where to save opened the create-document picker, saved `out.txt`
  (5 B, content `hello`) and Open showed it in FileViewerActivity. Lite 1.181 left installed.
- **v1.182 — class split, step 1 (`MyFilesActivity`):** DONE (cuts 1-6, 6,727 -> 3,647 lines;
  all helpers in `MyFiles*` files). Started 2026-12-23. Cut 1 `MyFilesUtil.java`
  done (`f654be8`). Cut 2: `MyFilesPopups.java`. Cut 3: `MyFilesTiles.java`. Cut 4:
  `MyFilesPicker.java` and `MyFilesArchive.java`; cut 5 `MyFilesViews.java`; cut 6
  `MyFilesActions.java`. `MyFilesActivity` is 3,647 lines, cap lowered to 3,700. Goal below
  4,000 lines reached. See section 2.
- **v1.183 — label move + tests harness:** DONE (31 tests; 0 literals left). `tests/` + `run-tests.ps1` added, label batches moved
  all 56 literals to keys (en + bn), and `check.ps1` now asserts 0 `Ui.label` literals. See section 2.
- **v1.184 — workflow push needs:** IN PROGRESS. `.github/workflows/check-libs.yml` added (weekly
  Monday 04:00 UTC + `workflow_dispatch`, fetch then `check-libs.ps1`); `smoke.yml` check job now
  runs `run-tests.ps1` with JDK 17. Release notes gate done: `UpdateNotes.java` (plain Java, 5
  tests, 36 pass) cleans the release body and compares the tag with `versionName`; `AppUpdater`
  shows the notes in the update offer and `verifyApk` uses `UpdateNotes.sameVersion`. CI smoke run
  `51500813846` on `3eab493` passed (build, check, emulator); manual `check-libs` run
  `51501526891` on `49a7a9c` passed. DONE.
- **v1.185 — VideoPlayerActivity split:** DONE (first cut). `VideoPlayerActivity` 3,186 -> 2,474
  lines: `VideoMenus.java` (597 lines: rotate, decoder, speed, more, track, sound, subtitle and
  appearance menus, customise tools, settings) and `VideoGestures.java` (265 lines: taps, pinch,
  swipe seek, sound and brightness slides, side pill). Helpers hold a `host` field; fields they
  use became package-private in the activity. No behavior change; `check.ps1` guards both helpers
  and caps `VideoPlayerActivity` at 2,600 lines.
- **v1.186 — table view, glass switch, more splits:** DONE.
  - CSV/TSV table view: `CsvTable.java` (plain Java: parse, join, delimiter, isTable) plus a
    Show as table / Show as text toggle in `FileViewerActivity` for .csv/.tsv/.tab files. Up to
    40 rows x 8 columns show as editable cells; cell edits write back into the editor text, so
    Save, auto-save, undo and marks work as before. All rows are kept on save. 5 tests, 41 pass.
  - Glass blur: `Glass.java` + `Extras.glassOn` (off by default) + Settings switch "Glass blur
    on popups". On Android 12+ `Pop` dialogs blur what is behind the window; player bars get a
    frosted plate. Below Android 12 the switch is greyed out and the flat card stays.
  - `BrowserActivity` 2,661 -> 2,359 lines: `BrowserSite.java` (397 lines: scheme/URL helpers,
    address prompt, user agents, share/copy, userscripts list, about, clear data). Cap 2,400.
  - `VideoPlayerActivity` 2,474 -> 2,234 lines (second cut): `VideoSubtitles.java` (322 lines:
    subtitle load, memory, style, two lanes, embedded cues, render). Cap lowered to 2,300.
  - Phone (RMX5003, lite 1.182): cold start 474-602 ms, PSS ~117 MB, Settings scroll 277 frames
    with 12 janky (4.33%), 90th percentile 9 ms. Glass switch stays on after relaunch.
- **v1.187 — smoke expansion:** DONE. `smoke.yml` emulator job now also opens SettingsActivity,
  ThemesActivity, ToolManagerActivity, OfflineToolboxActivity and MyFilesActivity after Home
  (cold and warm), uses `adb root` to start those non-exported screens, checks the top activity
  for each, then returns to Home and runs the crash-buffer check.
  - Evaluated 2026-12-24: Patchright (Apache-2.0, Python/Node/.NET patched Playwright, desktop
    Chromium only) and QUANT (MIT, Windows/Linux Rust+C++ desktop toolbox, 101 tools). Neither
    is an Android library, so nothing from them runs natively in the app. Patchright can only
    help outside the app (desktop browser tests); QUANT offers feature ideas only.
- **v1.188 — final class splits and subtitle timing memory:** DONE.
  - `MediaLibraryActivity` 2,653 -> 2,196 lines: `MediaLibraryHome.java` (490 lines: home counts,
    volume bars, ask card, room cards and recent rows). Cap 2,200.
  - `FileViewerActivity` 2,198 -> 2,071 lines: `FileTable.java` (153 lines: Show as table button,
    toggle and editable cell grid, cell edits write back into the editor). Cap 2,100.
  - Subtitle timing offset is kept per file: the player stores `timing:<ms>` in the subtitle
    memory (clamped to +/-60 s), resets to 0 on open and reloads it; the timing menu saves on
    change. Guarded in `check.ps1`.
  - `check.ps1`: guards both helpers and the timing memory. 41 tests pass, lite build 9,027 KB.
- **All class splits in section 2 are done** (MyFiles, FolderBrowser, VideoPlayer, Browser,
  MediaLibrary, FileViewer). What stays open from the bench list is feature work, not a split:
  step 2 off-thread scans + debounce, step 3 `ListView`/`GridView` adapter rework, step 4 R8
  tightening + rules, step 6 storage breakdown, diagnostics panel, `Catalog.audit()`, command
  palette, and the step 7 bench toys (reader mode, tab groups restore, PDF batch, image batch,
  widgets, two-pane layout, Material You accent, `ACTION_SEND` share target, per-ABI APKs + AAB
  in CI). Subtitle offset memory (step 7) is done in v1.188. Each of the others is its own
  release; none is started.

## 5. Rules for every release

- Do not change the storage layer (section 0).
- Build lite + full, `check.ps1` passes, phone test on RMX5003, phone left on launcher, screen rotation
  and Block screenshots restored.
- Commit, tag `vX.YZ`, push. CI publishes the release assets. Check them.
- Do not commit `.github/workflows/smoke.yml` or `.github/workflows/build.yml` changes until a
  workflow-scope token is available.
- Do not add `Ui.label(…, "literal")` with a literal; use `strings.xml` + `values-bn/strings.xml`.
- Do not add `catch (... ignored)`.
