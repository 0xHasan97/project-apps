# project-apps

Android apps by **0xHasan97**. Every app has its own folder with the complete source and
the signed APK attached to a release. This page always shows the newest release.

| App | What it does | Version | Source | APK |
| --- | --- | --- | --- | --- |
| **EverythingMoe** | Directory + in-app browser for [everythingmoe.com](https://everythingmoe.com): 26 categories and 1009 sites, 28 and 1150 with the 18+ switch on, every site opens full screen inside the app, with a theme manager (Dark mode and Light mode), Settings, picture-in-picture and background playback, a download manager, ad and tracker blocking, a userscript engine and an in-app updater | 1.43 | [EverythingMoe](EverythingMoe) | [v1.43 release](../../releases/tag/v1.43) |

## Newest release: EverythingMoe 1.43

- **Added:** the theme manager picks the mode with one two part switch, Dark mode and Light mode side by side, the way the system settings do it, with the chosen mode previewed under it
- **Fixed:** the two looks are named after the mode they are, Dark mode and Light mode

The app folder has its own [README](EverythingMoe/README.md): the full changelog, what
each screen does, every setting and the build notes.

## Layout

```
project-apps/
  README.md
  .github/workflows/build.yml      builds the APK on every push and tag
  EverythingMoe/
    AndroidManifest.xml
    build.ps1                      aapt2 -> javac -> d8 -> zipalign -> apksigner
    keystore/everythingmoe.jks     signing key (password: android)
    src/com/everythingmoe/app/     26 Java files, programmatic UI, no AndroidX
    res/
    assets/                        sites.json, ads.txt, trackers.txt, cosmetic.css, bundled userscripts
}
```

## Building

```powershell
cd EverythingMoe
./build.ps1                       # -> EverythingMoe.apk
./build.ps1 -VersionName 1.5 -VersionCode 6   # override; defaults come from the manifest
```

Needs JDK 17 and Android SDK build-tools 36.0.0 with platform android-36.

## Releases

Every release carries the signed APK. Push a `v*` tag and the workflow rebuilds and
attaches `EverythingMoe.apk` to that release, so the download always matches the source
at that tag.

```powershell
adb install -r EverythingMoe.apk
```

## Notes

- The APK is signed with a debug-style key committed to this repo so updates install over
  each other. It is not a Play Store key; do not reuse it for anything else.
- Blocking lists come from EasyList / EasyPrivacy (CC BY-SA 3.0, https://easylist.to).
- Chrome extensions cannot load in Android WebView; the app reimplements the useful parts
  (network + cosmetic blocking, userscripts) natively.
