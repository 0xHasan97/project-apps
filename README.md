# project-apps

Android apps by **0xHasan97**. Every app has its own folder with the complete source and
the signed APK attached to a release.

| App | What it does | Version | Source | APK |
| --- | --- | --- | --- | --- |
| **EverythingMoe** | Directory + in-app browser for [everythingmoe.com](https://everythingmoe.com): 26 categories, 978 sites behind an NSFW switch, every site opens full screen inside the app, plus a Settings screen, ad/tracker blocking and a userscript engine | 1.12 | [EverythingMoe](EverythingMoe) | [v1.12 release](../../releases/tag/v1.12) |

## Layout

```
project-apps/
  README.md
  .github/workflows/build.yml      builds the APK on every push
  EverythingMoe/
    AndroidManifest.xml
    build.ps1                      javac -> d8 -> aapt2 -> zipalign -> apksigner
    keystore/everythingmoe.jks     signing key (password: android)
    src/com/everythingmoe/app/     14 Java files, programmatic UI, no AndroidX
    res/
    assets/                        sites.json, ads.txt, trackers.txt, cosmetic.css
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