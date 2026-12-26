# EverythingMoe — open plan (2026-12-26, at v1.193)

This file lists only what is still open. Earlier audit and toy blocks are shipped or merged,
so those parts were removed.
No Gradle: builds use `build.ps1`, checks use `check.ps1`, tests use `run-tests.ps1`.

## 0. Fixed rule — do not change the storage layer again

- `AllFiles.java` and `FolderBrowser.java` stay on **direct file access**. The app keeps the
  "All files access" opt-in (`MANAGE_EXTERNAL_STORAGE` in `AndroidManifest.xml`,
  `Extras.allFilesEnabled`). Do not remove that permission or that screen.
- **Do not rewrite `AllFiles.java` or `FolderBrowser.java` to SAF** (Storage Access Framework).
  Do not add SAF tree pickers, SAF document listing, or SAF archive extract.
- This rule holds for every release.

## 1. Shipped areas (for reference)

- Bench steps 2, 3, 4, 6, 7: off-thread scans, adapters and paging, R8 tightening, catalog
  health, reader mode, tab restore, PDF and image batch actions, widget, share target,
  per-ABI split and App Bundle CI.
- Built-in Office for `.txt`, `.docx`, `.xlsx`, `.pptx`: `Office.java` reads and saves all
  three, `OfficeView.java` shows styled Word paragraphs, slide cards and sheet grids, and
  `.txt` loads in full (up to 16 MB). `NewDocs.java` creates all four plus `.pdf`.
  Still open: Word tables/images/lists/page layout, Excel formulas/charts/cell formatting and
  column widths, PowerPoint images/layouts/shapes/add-remove slides/presentation view.

## 2. PDF toolbox — shipped in v1.192 and v1.193

Entry points: Tools > Documents > **PDF toolbox** (no PDF needed to create one), and
FileViewer menu > **PDF tools** for a PDF. Results are saved in `Download/EverythingMoe`.
PDF objects are handled with PdfBox-Android 2.0.27.0 (`libs/pdfbox-android-2.0.27.0.aar`,
assets merged by `build.ps1`, Apache 2.0). No BouncyCastle is bundled; only standard
password protection is used.

- Rebuild/raster tools (`PdfToolsActivity`): rotate, compress, extract/split pages, remove
  pages, organize pages, merge, page numbers, watermark, text note, signature.
- Create PDF: Scan to PDF (choose page photos, grey/contrast cleanup, A4 pages), JPG to PDF,
  Word to PDF, PowerPoint to PDF, Excel to PDF, HTML to PDF (title, text and line breaks;
  scripts/styles removed, no web layout).
- Optimize: Repair PDF (PdfBox rebuild with a raster fallback), Archive PDF (flattened
  picture PDF with title metadata).
- Convert from PDF: PDF to JPG (one JPG per page), Word (.docx), PowerPoint (.pptx, one
  slide per page), Excel (.xlsx, rows from text), Markdown (.md), text (.txt).
- Edit and forms: Crop pages (margins in percent), Add a text box (page, X/Y percent, size),
  Fill PDF form (text, checkbox and choice fields, saved as a copy), Redact text (every
  match blacked out, then rebuilt as pictures so the text is removed), Redact an area.
- Security: Protect with password (AES-128), Unlock (remove password with the current one),
  visual signature. Compare with another PDF saves a page-by-page text report (.txt).
- Intelligence: Summarize (offline extractive, picks key sentences to a .txt), Translate
  text (online: opens Google Translate in the browser with the first 4500 characters).

Still open for PDF:
- **OCR PDF**: no on-device OCR engine is bundled (no ML Kit/Tesseract). Scanned PDFs with no
  text layer say so in the convert/summary/compare tools.
- **Strict PDF/A compliance**: Archive PDF is flattened but not validated PDF/A; a real
  PDF/A needs an embedded sRGB ICC profile, output intent and a validator.
- **Digital certificate signing**: only the visual signature is shipped.
- Conversions to Word/PowerPoint/Excel are text-only; they do not keep pictures, tables or
  exact layout. HTML to PDF does not keep CSS layout. PDF with rotation is skipped by
  Redact text (use Redact an area).
- Cloud AI summarizer and on-device translation are not added; the summary is offline and
  the translate tool hands off to the browser.

## 3. Archives and My Files (v1.193)

- Archives (`Archives.java`): password-protected 7z now opens with its password in list,
  extract-one and extract-all; password-protected ZipCrypto ZIP asks for the password when
  the archive is opened and shows a clear "wrong password" when it is wrong; damage and
  checksum errors are mapped to the password prompt; AES ZIP and RAR5/unsupported methods
  still show a clear message.
- My Files home: extra space before the storage boxes, smaller All files / SD card boxes,
  and a middle line showing total storage and free space above the storage bar.
- Not verified on the phone in v1.193: all PDF toolbox tools (PdfBox text, forms, passwords,
  compare, redaction), archive password changes, My Files storage box layout, earlier
  v1.192 features (PDF remove/organize/pages/watermark, rich Office, picker and subtitle
  multi-select).

## 4. Notes

- Do not embed Univer or quickLiquid (evaluated 2026-12-24): Univer free core has no XLSX/DOCX
  import/export, quickLiquid is a web-only library. `Glass.java` covers the native blur switch.
- Patchright and QUANT (evaluated 2026-12-24) are desktop tools; nothing from them runs in the app.
- PLAN section 4.3: the token in the chat is broad; rotate it when it is no longer needed.

## 5. Rules for every release

- Do not change the storage layer (section 0).
- Bump `versionName` and `versionCode` in `AndroidManifest.xml`; the tag must be `v<versionName>`.
- Build lite + full, `check.ps1` passes, `run-tests.ps1` passes, phone test on RMX5003, phone
  left on launcher.
- Commit, tag `vX.YZ`, push. CI publishes the release assets. Check them and their digests.
- Do not add `Ui.label(…, "literal")` with a literal; use `strings.xml` + `values-bn/strings.xml`.
- Do not add `catch (... ignored)`.
- No raw `new Thread(` outside `Bg.java`; no `Executors.new` outside `Bg.java`/`DnsVpnService.java`.
