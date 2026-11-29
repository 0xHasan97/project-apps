# EverythingMoe (Android)

A native Android directory + in-app browser for https://everythingmoe.com/ .

## Screens

1. **Home** — the directory. One box per category (Anime, Manga, Novel, Drama, Games,
   Apps, Download, Music, Schedule, Trackers, Western, Tools, Quiz, Trends, Guides,
   Imageboards, VTuber, Gacha, Cosplay, AMV, Forums, ...) with its site count and the
   first few names. A search field filters all 448 sites by name, domain, tag or
   category.
2. **Category** — a grid of boxes, one per site (Anime = 110 boxes). Each box shows the
   site icon (loaded from static.everythingmoe.com, cached on disk, letter avatar as
   fallback), the name and its domain. A filter field narrows the grid.
3. **Site** — tapping a box opens that site inside the app in a WebView with a native
   toolbar: back, forward, site home, reload, menu.

Tapping the Anime box therefore shows KotoPlay, Re:Anime, Miruro, ... and tapping
KotoPlay loads https://kotoplay.to inside the app.

## Site compatibility work

- User agent is the WebView UA with the `; wv` / `Version/4.0` markers stripped, so
  sites do not treat the app as an embedded viewer (several streaming sites refuse
  playback otherwise). Desktop UA toggle included.
- JavaScript, DOM storage, database, cookies + third-party cookies, autoplay,
  mixed http/https content, wide viewport, zoom.
- `target="_blank"` / `window.open()` are bridged into the app; automatic popups are
  dropped by default, a user-tapped popup opens in the app. Toggle in the menu.
- File uploads use the system picker (multi-select), downloads use DownloadManager with
  the page cookies and UA, video fullscreen via `onShowCustomView`.
- Network failure shows a native retry panel; JS alert/confirm/prompt use WebView dialogs.
- Predictive back (Android 13+) and system-bar insets (Android 15+ edge-to-edge).

## Extensions

Android WebView cannot load Chromium extensions (`.crx`), so uBlock Origin Lite and
Tampermonkey cannot be installed as extensions. The app ships native equivalents and a
settings screen for them, opened from the Extensions pill on Home or the browser menu.

**Ad and tracker blocking (uBlock style)**

- Network blocking in `shouldInterceptRequest`: a blocked host and every parent domain
  are refused before download. Bundled lists: 48,918 ad hosts from EasyList, 43,557
  tracker hosts from EasyPrivacy (loaded only on the stronger level).
- Element hiding: 4,000 EasyList generic selectors injected as CSS (`#em-blocker`).
- Level: Standard (ads) or Aggressive (ads + trackers).
- Custom blocked domains (one host per line) and custom hide rules (one CSS selector per
  line), both editable in the app.
- Per-site exception: browser menu -> "Block ads on this site" / "Allow ads on this site";
  first-party requests are never blocked, and every finer list can be cleared again.

**Userscripts (Tampermonkey style)**

- `==UserScript==` header parsing: `@name`, `@version`, `@description`, `@match`,
  `@include`, `@exclude`, `@require`, `@run-at`.
- `@match` globs support `*` and `?`, and `*://*.example.com/*` also matches the bare
  domain; matching is done in Java so a script only runs where it targets.
- GM API: `GM_getValue/setValue/deleteValue/listValues` (localStorage backed, per
  script), `GM_addStyle`, `GM_addElement`, `GM_info`, `GM_log`, `GM_openInTab`,
  `GM_notification` (console), `GM_xmlhttpRequest` (fetch based), `unsafeWindow`, plus
  the newer `GM.*` object.
- Default run at is document idle; `@run-at document-start` runs immediately;
  `@require` URLs are loaded as scripts before the body runs.
- Add scripts by URL (Greasy Fork raw `.user.js`) or by pasting the code; each script can
  be enabled or removed individually, and toggling anything rewrites the open page.

Filter data: EasyList and EasyPrivacy, CC BY-SA 3.0, https://easylist.to .

## Navigation bar vs gesture navigation

`SystemBars` reads `Settings.Secure.navigation_mode` (0 = three-button, 1 = two-button,
2 = gestures) and the app follows whatever the system is set to:

- Layout: content is padded by the live `systemBars | displayCutout` insets, so the
  toolbar clears the status bar and lists/WebView clear the nav bar or the gesture
  pill. The padding re-applies on rotation, cutout changes and mode changes.
- Back: one `handleBack()` path driven by `OnBackInvokedDispatcher` (API 33+), so the
  three-button back key, the two-button back key, the gesture edge swipe and
  predictive back all do the same thing — video fullscreen exit, then error retry,
  then WebView history, then leave the screen. Below API 33 `onBackPressed()` does it.
- Fullscreen video hides both bars (`WindowInsetsController` on API 30+, immersive
  flags below) and removes the padding, then restores it on exit.
- The in-app About dialog reports the mode it detected (`three-button navigation`,
  `gesture navigation`, ...) so it is easy to confirm on device.

## Catalog data

`assets/sites.json` is generated from everythingmoe.com: 24 sections, 448 sites
(110 anime), each with name, url, slug, icon URL, tags and rank. Regenerate from the
site DOM (`.section` > `.section-item` > `a[data-link]`) if the index changes.

## Build (no Gradle, no AndroidX)

Requires JDK 17 and Android SDK build-tools 36.0.0 + platform android-36.

```powershell
# from this folder
./build.ps1

# explicit version
./build.ps1 -VersionName 1.4 -VersionCode 5

# custom SDK / output
$env:ANDROID_HOME = "C:\Android\sdk"
./build.ps1 -OutputApk ./dist/EverythingMoe.apk
```

The script runs the same six steps every time: `javac --release 8`, `d8`, `aapt2
compile`, `aapt2 link` (with `assets/`), `classes.dex` injection, `zipalign`, then
`apksigner sign`. No Gradle, no AndroidX, no network access.

GitHub Actions builds the same APK on every push (`.github/workflows/build.yml`) and
attaches it to the release when a `v*` tag is pushed.

## Identity

- package `com.everythingmoe.app`, version 1.3 (code 4), minSdk 23, targetSdk 36
- signing cert SHA-256 `74554342df11fbb6239d297bf3bf8e4a475cfe476fb59c03df6235192fba6957`
- keystore `keystore/everythingmoe.jks` (store/key password `android`) - keep it, an update
  must be signed with the same key or Android refuses to install over the old build
## Known limits

- Sites keep their own web UI (that is what makes every feature work); the app is not a
  reimplementation of each site.
- Chrome extensions (.crx) do not run in WebView; blocking and userscripts are native
  reimplementations of what uBlock Origin Lite and Tampermonkey do, not the extensions
  themselves.
- DRM (Widevine L1) streams will not play; `blob:` / `.m3u8` downloads are not savable.
- Camera/microphone permissions requested by a page are denied.
- Should everythingmoe.com change its markup, regenerate `assets/sites.json`.
