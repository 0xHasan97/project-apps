# project-apps

Android apps by **0xHasan97**. Every app has its own folder with the complete source and
the signed APKs attached to a release. This page always shows the newest release.

| App | What it does | Version | Source | APK |
| --- | --- | --- | --- | --- |
| **EverythingMoe** | &#8226; **Directory** &mdash; 30 categories and 1217 sites; 40 categories and 4125 sites with 18+ on<br>&#8226; **Two builds** &mdash; full: EverythingMoe (about 38 MB, FFmpeg inside, decodes Dolby, DTS and TrueHD); lite: EverythingMoe Lite (about 7 MB, WARP VPN inside, no FFmpeg); both include Cloudflare WARP, install side by side<br>&#8226; **Collections** &mdash; Favourite and History cards, bookmarks<br>&#8226; **AI &amp; search** &mdash; AI tool chips and in-app search engines<br>&#8226; **Social &amp; cloud** &mdash; 69 social sites and 40 cloud services<br>&#8226; **Your order** &mdash; long-press to swap categories and sites<br>&#8226; **Themes** &mdash; Dark and Light mode, Normal, Liquid Glass and Frosted Glass<br>&#8226; **Google** &mdash; Password Manager opens inside the app<br>&#8226; **Backup &amp; sync** &mdash; one encrypted file or the Google Drive app folder<br>&#8226; **Browser** &mdash; every site opens full screen with a floating menu<br>&#8226; **Settings** &mdash; every switch in its section, app lock with pattern, PIN and fingerprint<br>
&#8226; **Private DNS &amp; WARP** &mdash; Tool manager -> Private DNS &amp; VPN (first row), DNS over HTTPS for EverythingMoe only through a per-app local VPN (Cloudflare or Google), or full-tunnel Cloudflare WARP for every site and download in this app only, in both builds; other apps keep the phone's normal connection<br>&#8226; **Media downloader** &mdash; built into the top of Settings -> Downloads -> Download manager (the Downloads screen): paste a YouTube, website or video link, tap Paste or Find downloads, and save from the popup (page scan, HLS/DASH, direct links, Music / Video / All formats tabs, WebM-first 4K, all sound-only tracks, 320 kbps MP3 conversion in the full build); a floating download logo appears in the browser whenever a page has something to save<br>&#8226; **Home row** &mdash; icon buttons: 18+, Extensions, Offline files and media, Settings<br>&#8226; **Tool manager** &mdash; Private DNS &amp; VPN, Ads &amp; trackers, Extensions, Userscripts, Tools (Catalog options and utilities), Offline Toolbox, and FFmpeg in the full build<br>&#8226; **Offline files** &mdash; every folder and file on this phone and the card, hidden ones, empty folders and 0-byte files included; tap any file to open it inside the app (video, audio, picture, text, PDF, archive, binary); Select mode for folders and files: single, multiple or Select all, with Rename, Move to&hellip;, Copy to&hellip; and Delete in a fixed dock that stays on screen while the list scrolls<br>&#8226; **Media library** &mdash; videos, music, recent, favourites, playlists, folders and photos, with real frame thumbnails on video rows; tapping a music track starts it from the beginning (a finished track never reopens at its last frame); the music player has a live vintage rainbow equalizer visualizer synced to the decoded audio<br>&#8226; **Offline Toolbox** &mdash; download the 549-tool pack once from GitHub (62.3 MB); it unpacks to about 122 MB inside the app and then opens in a local window with no internet, with file inputs from Android and outputs saved to Downloads/EverythingMoe<br>&#8226; **Storage filter** &mdash; Internal only or External only in the filter list<br>&#8226; **Playback** &mdash; picture-in-picture and background playback<br>&#8226; **Downloads** &mdash; download manager for files sites send, plus YouTube and web video saves with a thumbnail/logo quality popup and Music / Video / All formats tabs; WebM-first 4K choices, every sound-only track, a 320 kbps MP3 converter in the full build, and permanent Delete on saved rows<br>&#8226; **Blocking** &mdash; ad and tracker blocking plus userscripts, six built in<br>&#8226; **Updates** &mdash; in-app updater that downloads the APK matching its own build<br>&#8226; **Logos &amp; photos** &mdash; offline logo pack and optional account photos<br>&#8226; **Profiles** &mdash; edit by hand or take name and picture from Google | 1.152 | [EverythingMoe](EverythingMoe) | [v1.152 release](https://github.com/0xHasan97/project-apps/releases/tag/v1.152) |

The app folder has its own [README](EverythingMoe/README.md): what each screen does, every
setting and the build notes. What changed in a release is on that release page.

## Layout

```
project-apps/
  README.md
  .github/workflows/build.yml      release workflow: on v* tags builds both signed APKs and
                                   uploads them with logos.zip, accounts.zip,
                                   toolbox-web.zip and toolbox-manifest.json
  EverythingMoe/ci/build.yml       copy of the release workflow
  EverythingMoe/
    AndroidManifest.xml
    build.ps1                      aapt2 -> javac -> R8 -> zipalign -> apksigner
    check.ps1                      project checks: pins, manifest, scripts, XML, JSON
    ci/build.yml                   release workflow (same as .github/workflows/build.yml)
    fetch-libs.ps1                 downloads hash-pinned Media3 and AndroidX jars into libs/
    fetch-native.ps1               copies hash-checked FFmpeg arm64 libraries from the AAR
    ExoPlayer/build.gradle         Media3 dependency list (reference; no Gradle is used)
    src/com/everythingmoe/app/     Java sources, programmatic UI, no Gradle
      full/                        full-build Sounds, Packed and FFmpegScreen
      lite/                        lite-build Sounds (no FFmpeg)
    src/com/wireguard/             WireGuard backend for the app-only WARP VPN (both builds)
    res/
    assets/                        sites.json, ads.txt, trackers.txt, cosmetic.css, bundled userscripts
```

## Building

```powershell
$env:EVERYTHINGMOE_KEYSTORE = 'C:\path\to\everythingmoe.jks'
$env:EVERYTHINGMOE_STORE_PASS = '...'
$env:EVERYTHINGMOE_KEY_PASS = '...'
cd EverythingMoe
./check.ps1                       # verify hashes, manifest, pins and scripts
./fetch-libs.ps1                  # once: hash-pinned Media3 and AndroidX jars into libs/
./build.ps1                       # lite (default) -> EverythingMoeLite.apk
./build.ps1 -AppFlavor full       # full -> EverythingMoe.apk
```

The signing keystore and passwords are never committed; build.ps1 reads them from the
environment variables above (or -Keystore/-StorePass/-KeyPass).
The lite build needs JDK 17 and Android SDK build-tools 36.0.0 with platform android-36.
Both builds use the WireGuard AAR that `fetch-libs.ps1` downloads into
`EverythingMoe/libs/` (its arm64 `libwg-go.so` powers the app-only WARP VPN).
The full build also needs the FFmpegKit AAR (not committed, 31 MB) at
`EverythingMoe/ffmpeg-android/ffmpeg-kit-full-8.1.7.aar`.

## Releases

Every release carries the signed APKs (`EverythingMoe.apk` for the full build and
`EverythingMoeLite.apk` for lite) plus `logos.zip`, `accounts.zip`, `toolbox-web.zip`
and `toolbox-manifest.json` for the in-app logo, account photo and Offline Toolbox
downloads. The full APK carries arm64 FFmpeg libraries, so it installs on 64-bit ARM
phones; EverythingMoeLite.apk has no FFmpeg code and installs on 32-bit and 64-bit
ARM phones. Current builds read the manifest
(version + exact bytes + SHA-256 + versioned asset URL) and check the `.installed`
marker, so a new toolbox pack can be published without breaking old installs. Both APKs
are built and checked on a phone before they are uploaded. `build.ps1` runs `check.ps1`
automatically before every build. Pushing a version tag (for example `v1.158`) runs the
release workflow: it checks that the tag matches `versionName`, fetches the pinned
libraries and the FFmpegKit AAR, signs both APKs with the release key, checks both
signatures against the release certificate, copies `logos.zip`, `accounts.zip`,
`toolbox-web.zip` and `toolbox-manifest.json` from the previous release (rewriting the
manifest URL to the new tag), and creates or updates the GitHub release with all six
files. Add repository secrets `KEYSTORE_BASE64` (base64 of `everythingmoe.jks`),
`STORE_PASSWORD` and `KEY_PASSWORD` (uses `STORE_PASSWORD` when not set) so the workflow
can sign with the release key; a tag build fails with a clear message when they are
missing. `EverythingMoe/ci/build.yml` is a copy of the same workflow.

```powershell
adb install -r EverythingMoe.apk
adb install -r EverythingMoeLite.apk
```

Builds signed before 1.153 used a key that is now burned and removed from the repo. A
1.153 APK cannot install over an old-key 1.152 install in place: uninstall it once
(`adb uninstall com.everythingmoe.app` and `com.everythingmoe.lite`) or let the in-app
updater reject the old-signed package, then install 1.153. After that, every release is
signed with the same new key and updates install normally.

```powershell
adb uninstall com.everythingmoe.app
adb uninstall com.everythingmoe.lite
```

The two packages are `com.everythingmoe.app` (full, label EverythingMoe) and
`com.everythingmoe.lite` (lite, label EverythingMoe Lite), so they install side by side.

## Notes

- The APKs are signed with a repository-external release key. The old committed debug key
  was rotated in 1.153 and must not be reused. Keep `everythingmoe.jks` and its random
  password backed up outside the repo; losing it means future builds cannot update
  installed apps in place.
- The EverythingMoe catalogue is credited to https://everythingmoe.com/: every section,
  site, tag and logo in `assets/sites.json` comes from that directory.
- The six NSFW sections (Porn Tubes 176, Asian Tubes 61, Live Sex Cams 72, OnlyFans 117, OnlyFans Accounts 143, TikTok Porn 41)
  come from https://theporndude.com/, its free lists only, with duplicates of existing sites
  dropped. YouTube sits in AMV.
- Blocking lists come from EasyList / EasyPrivacy (CC BY-SA 3.0, https://easylist.to).
- Chrome extensions cannot load in Android WebView; the app reimplements the useful parts
  (network + cosmetic blocking, userscripts) natively.
- The folder browser asks for All files access (MANAGE_EXTERNAL_STORAGE) only from the
  Files/Media folders screens, behind a written explanation, so it can show and open every
  folder and file on the phone and the card; Android hides most folders from apps without
  it. The browser and toolbox never use it.
- Both builds ship the arm64-v8a WireGuard library (`libwg-go.so`) for the app-only
  Cloudflare WARP VPN. The full build also ships FFmpegKit 8.1.7 (FFmpeg n8.1.2),
  arm64-v8a only, as `lib/arm64-v8a/*.so` entries of the APK; lite has no FFmpeg.

## License

Apache License 2.0 — see [LICENSE](LICENSE). The bundled catalogue data and logos keep the
terms of their sources: https://everythingmoe.com/ and https://theporndude.com/ for sites and
logos, EasyList / EasyPrivacy (CC BY-SA 3.0) for blocking lists.

## Security

Report a vulnerability through the repository Security tab, not a public issue. See
[SECURITY.md](SECURITY.md) for what to include and what is in scope.

## Contributing

Building, adding a site, the house style and the pull request checklist are in
[CONTRIBUTING.md](CONTRIBUTING.md). Everyone taking part is expected to follow the
[Code of Conduct](CODE_OF_CONDUCT.md). Bug reports, feature ideas and catalogue changes
have their own forms under **New issue**; a security problem goes to the Security tab.
