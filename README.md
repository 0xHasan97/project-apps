# project-apps

Android apps by **0xHasan97**. Every app has its own folder with the complete source and
the signed APKs attached to a release. This page always shows the newest release.

| App | What it does | Version | Source | APK |
| --- | --- | --- | --- | --- |
| **EverythingMoe** | Native directory of streaming and reading sites, in two builds: EverythingMoe (full, FFmpeg inside) and EverythingMoe Lite (no native code). | 1.137 | [EverythingMoe](EverythingMoe) | [v1.137 release](https://github.com/0xHasan97/project-apps/releases/tag/v1.137) |

## What it does

- **Directory** — 30 categories and 1217 sites; 40 categories and 4125 sites with 18+ on.
- **Two builds** — full: EverythingMoe, about 35 MB, FFmpegKit 8.1.7 inside, decodes Dolby E-AC-3, AC-3, DTS and TrueHD sound. Lite: EverythingMoe Lite, about 4 MB, no native code, plays what the phone decodes. They install side by side.
- **Collections** — Favourite and History cards, bookmarks and per-site history.
- **AI & search** — AI tool chips and in-app search engines.
- **Social & cloud** — 69 social sites and 40 cloud services, each on its own wash.
- **Your order** — long-press to swap categories and sites.
- **Themes** — Dark and Light mode, Normal, Liquid Glass and Frosted Glass.
- **Google** — Password Manager opens inside the app on a connected account.
- **Backup & sync** — one encrypted file, a cloud file or the Google Drive app folder.
- **Browser** — every site opens full screen with a floating menu.
- **Settings** — every switch in its section, app lock with pattern, PIN and fingerprint.
- **Home row** — icon buttons: 18+, Extensions, Offline files and media, Settings.
- **Tool manager** — Ads & trackers, Extensions, Userscripts, Tools, and FFmpeg in the full build.
- **Playback** — picture-in-picture and background playback.
- **Downloads** — download manager for files sites send.
- **Blocking** — ad and tracker blocking plus userscripts, six built in.
- **Updates** — in-app updater that downloads the APK matching its own build.
- **Logos & photos** — offline logo pack and optional account photos.
- **Profiles** — edit by hand or take name and picture from Google.

The app folder has its own [README](EverythingMoe/README.md): what each screen does, every
setting and the build notes. What changed in a release is on that release page.

## Layout

```
project-apps/
  README.md
  .github/workflows/build.yml      builds the APK on every push and tag
  EverythingMoe/
    AndroidManifest.xml
    build.ps1                      aapt2 -> javac -> d8 -> zipalign -> apksigner
    fetch-libs.ps1                 downloads the Media3 and AndroidX jars into libs/
    fetch-native.ps1               copies the FFmpeg arm64 libraries from the AAR
    ExoPlayer/build.gradle         Media3 dependency list (reference; no Gradle is used)
    keystore/everythingmoe.jks     signing key (password: android)
    src/com/everythingmoe/app/     Java sources, programmatic UI, no Gradle
      full/                        full-build Sounds, Packed and FFmpegScreen
      lite/                        lite-build Sounds (no FFmpeg)
    res/
    assets/                        sites.json, ads.txt, trackers.txt, cosmetic.css, bundled userscripts
```

## Building

```powershell
cd EverythingMoe
./fetch-libs.ps1                  # once: Media3 and AndroidX jars into libs/
./build.ps1                       # lite (default) -> EverythingMoeLite.apk
./build.ps1 -AppFlavor full       # full -> EverythingMoe.apk
./build.ps1 -VersionName 1.5 -VersionCode 6   # override; defaults come from the manifest
```

The lite build needs JDK 17 and Android SDK build-tools 36.0.0 with platform android-36.
The full build also needs the FFmpegKit AAR (not committed, 31 MB) at
`EverythingMoe/ffmpeg-android/ffmpeg-kit-full-8.1.7.aar`.

## Releases

Every release carries four assets: the two signed APKs (`EverythingMoe.apk` for the full
build and `EverythingMoeLite.apk` for lite) plus `logos.zip` and `accounts.zip` for the
in-app logo and account photo downloads. Both APKs are built and checked on a phone before
they are uploaded. The workflow builds the APK on every push and keeps it as a run
artifact; it never touches the signed APKs on a release, so the download is the binary
that was actually installed.

```powershell
adb install -r EverythingMoe.apk
adb install -r EverythingMoeLite.apk
```

The two packages are `com.everythingmoe.app` (full, label EverythingMoe) and
`com.everythingmoe.lite` (lite, label EverythingMoe Lite), so they install side by side.

## Notes

- The APKs are signed with a debug-style key committed to this repo so updates install over
  each other. It is not a Play Store key; do not reuse it for anything else.
- The EverythingMoe catalogue is credited to https://everythingmoe.com/: every section,
  site, tag and logo in `assets/sites.json` comes from that directory.
- The six NSFW sections (Porn Tubes 176, Asian Tubes 61, Live Sex Cams 72, OnlyFans 117, OnlyFans Accounts 143, TikTok Porn 41)
  come from https://theporndude.com/, its free lists only, with duplicates of existing sites
  dropped. YouTube sits in AMV.
- Blocking lists come from EasyList / EasyPrivacy (CC BY-SA 3.0, https://easylist.to).
- Chrome extensions cannot load in Android WebView; the app reimplements the useful parts
  (network + cosmetic blocking, userscripts) natively.
- The full build's native code is FFmpegKit 8.1.7 (FFmpeg n8.1.2), arm64-v8a only, shipped as
  `lib/arm64-v8a/*.so` entries of the APK. Lite ships no native code.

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
