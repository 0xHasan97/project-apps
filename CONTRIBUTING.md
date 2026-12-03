# Contributing to project-apps

Thanks for taking the time to help. This repository holds **EverythingMoe**, an Android
browser for the [everythingmoe.com](https://everythingmoe.com/) directory. It is one app,
written in plain Java with no Gradle, no AndroidX and no third-party libraries, so a change
is usually a small file in `EverythingMoe/src/com/everythingmoe/app/` and a rebuild.

## What lives where

| Path | What it is |
| --- | --- |
| `EverythingMoe/build.ps1` | The whole build: `aapt2`, `javac`, `d8`, `zipalign`, `apksigner`. |
| `EverythingMoe/AndroidManifest.xml` | Version, permissions and the list of activities. A new activity needs a line here. |
| `EverythingMoe/src/com/everythingmoe/app/` | Every screen and every helper, one class per file. |
| `EverythingMoe/assets/sites.json` | The catalogue: sections, their sites, tags, ranks and icons. |
| `EverythingMoe/assets/ads.txt`, `trackers.txt`, `cosmetic.css` | The block lists and the element rules. |
| `EverythingMoe/assets/userscript-*.js` | The userscripts that ship with the app. |
| `EverythingMoe/res/` | Launcher icons, dialog themes and the few drawables. |
| `.github/workflows/build.yml` | CI: builds the APK on every push and keeps it as a run artifact; releases are uploaded by hand. |

## Build it

You need a JDK 17 and an Android SDK with `platforms/android-36` and
`build-tools/36.0.0`. On Windows:

```powershell
powershell -ExecutionPolicy Bypass -File EverythingMoe/build.ps1
```

That writes `EverythingMoe/EverythingMoe.apk`, with the version read from the manifest so
the file can never drift from it. The same script runs on `windows-latest` in CI; a tag
starting with `v` builds the APK and attaches it to that release.

## Add or fix a site

The catalogue is `EverythingMoe/assets/sites.json`. Each section has an `id`, a `title`, a
`short` name, an `nsfw` flag and its `sites`; each site has `name`, `url`, `slug`, `icon`,
`tags` and `rank`. Keep the existing section ids - screens, history and favourites refer to
them - and keep one listing per address. A site that moves gets its `url` corrected in place
rather than a second entry. NSFW sites belong only in sections marked `nsfw`, because the
`18+` switch hides those sections and nothing else.

Please do not add a site that only works by bypassing a paywall, DRM or a login, and never
add material that sexualises minors. Those reports are removed without discussion.

## Code style

- Java 8 language level. The compiler runs with `--release 8`; do not use newer syntax.
- No new dependency. Everything the app needs is in the platform or already in the tree.
- Match the file you touch, including its line endings: most files are LF, a few older ones
  are CRLF, and mixing them inside one file makes the diff unreadable.
- Screens build their views in code. Use `Ui` for colours, labels, spacing and rounded
  surfaces, `Themes.apply(this)` in `onCreate`, and `SystemBars.install(activity, root)`
  after `setContentView(root)`.
- Preferences go through `Extras`, `Security`, `Themes` and `Profiles`, never a raw
  `getSharedPreferences` call in a screen.
- Questions to the reader use `Pop.of(activity).heading(...).body(...).show()`, not a
  platform dialog.
- Draw marks with `Canvas` and the `Glyphs` grid rather than adding bitmaps; that is what
  keeps them sharp at every density.

## Test it on a device

Install the APK over the old one (`adb install -r`) and check the screen you changed in both
modes and all three effects, with `18+` off and on. If the change touches playback, check
picture-in-picture and background play; if it touches locking, check the lock off, a wrong
PIN or pattern, and the way back. A screenshot or a short screen recording in the pull
request is worth more than a description.

## Commits and pull requests

- One change per pull request, with a sentence saying what problem it solves.
- Subject in the imperative: `Sites: keep the filter when the grid is rebuilt`.
- Keep generated files out: no `build/`, no APK, no `logos.zip`, no local keystore copies.
- Reference the issue when there is one. Draft pull requests are welcome while a change is
  still being tested.
- Never include tokens, cookies, personal data or a real device dump in a commit, an issue
  or a screenshot.

## Releases

Releases are cut by the maintainer: the manifest is bumped, the app README and the root
README are updated, the commit is tagged `vX.YZ`, and CI attaches the APK to the release.
A pull request does not need a version bump; say what changed and leave the number alone.

## Security

Do not open a public issue for a vulnerability. Use the repository **Security** tab, as
described in [SECURITY.md](SECURITY.md).

## License

The repository is licensed under the Apache License 2.0 (see [LICENSE](LICENSE)). By
contributing you agree that your change is released under the same license.