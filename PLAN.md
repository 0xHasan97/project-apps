# EverythingMoe — open plan (2026-12-24, at v1.183)

This file lists only what is still open. Everything from the v1.170 audit and the v1.179–v1.188
blocks is shipped or merged, so those parts were removed.
No Gradle: builds use `build.ps1`, checks use `check.ps1`, tests use `run-tests.ps1`.

## 0. Fixed rule — do not change the storage layer again

- `AllFiles.java` and `FolderBrowser.java` stay on **direct file access**. The app keeps the
  "All files access" opt-in (`MANAGE_EXTERNAL_STORAGE` in `AndroidManifest.xml`,
  `Extras.allFilesEnabled`). Do not remove that permission or that screen.
- **Do not rewrite `AllFiles.java` or `FolderBrowser.java` to SAF** (Storage Access Framework).
  Do not add SAF tree pickers, SAF document listing, or SAF archive extract.
- This rule holds for every release.

## 1. Open items

### Bench leftovers (steps 2, 3, 4, 6, 7)

Each item is its own release; none is started.

- **Step 2:** off-thread scans + debounce.
- **Step 3:** `ListView`/`GridView` adapter rework.
- **Step 4:** R8 tightening and its `check.ps1` rules (mapping upload is already in CI).
- **Step 6:** storage breakdown, diagnostics panel, `Catalog.audit()`, command palette.
- **Step 7 (bench toys):** reader mode, tab groups restore, PDF batch, image batch, widgets,
  two-pane layout, Material You accent, `ACTION_SEND` share target, per-ABI APKs + AAB in CI.
  (Subtitle offset memory is done in v1.188.)

### Notes

- Do not embed Univer or quickLiquid (evaluated 2026-12-24): Univer free core has no XLSX/DOCX
  import/export, quickLiquid is a web-only library. `Glass.java` covers the native blur switch.
- Patchright and QUANT (evaluated 2026-12-24) are desktop tools; nothing from them runs in the app.
- PLAN section 4.3: the token in the chat is broad; rotate it when it is no longer needed.

## 2. Rules for every release

- Do not change the storage layer (section 0).
- Bump `versionName` and `versionCode` in `AndroidManifest.xml`; the tag must be `v<versionName>`.
- Build lite + full, `check.ps1` passes, `run-tests.ps1` passes, phone test on RMX5003, phone
  left on launcher.
- Commit, tag `vX.YZ`, push. CI publishes the release assets (2 APKs, 2 mappings, 5 packs). Check
  them and their digests.
- Do not add `Ui.label(…, "literal")` with a literal; use `strings.xml` + `values-bn/strings.xml`.
- Do not add `catch (... ignored)`.
- No raw `new Thread(` outside `Bg.java`; no `Executors.new` outside `Bg.java`/`DnsVpnService.java`.
