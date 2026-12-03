# project-apps

Android apps by **0xHasan97**. Every app has its own folder with the complete source and
the signed APK attached to a release. This page always shows the newest release.

| App | What it does | Version | Source | APK |
| --- | --- | --- | --- | --- |
| **EverythingMoe** | &#8226; **Directory** &mdash; 30 categories and 1186 sites, 38 and 2474 with the 18+ switch on<br>&#8226; **Collections** &mdash; Favourite and History cards above the categories; a bookmark on every site card pins it in place, and History lists what was opened, newest first, one row per site<br>&#8226; **Category marks** &mdash; every box carries its own drawn mark in the corner and all of them are the same height<br>&#8226; **AI &amp; search** &mdash; AI Tools with Chatbot, Image generation, Image editor, Video generator, Video editor and Adult chips, a Search box that opens Google, Google Images, News, Translate, Scholar and independent engines inside the app, and a paler wash than Favourite and History, though not as deep as Social and Cloud<br>&#8226; **Social** &mdash; 70 networks and communities under one box, the popular ones first: Facebook, Instagram, YouTube, TikTok, Messenger, WhatsApp, LinkedIn, X (Twitter), Discord, Telegram, Threads, Snapchat, Google Meet, Zoom, Reddit, GitHub, WeChat, LINE, Bilibili, Twitch, Rumble, Kick, Dailymotion, Vimeo and Pinterest, then Tumblr, Mastodon, Bluesky, Signal, VK, Weibo, Douyin, Clubhouse, BeReal, Meetup, Nextdoor, Quora, Goodreads, Letterboxd, Strava, SoundCloud, Stack Overflow, 9GAG and Imgur, then FetLife, which is marked 18+, followed by Odnoklassniki, QQ, Xiaohongshu, Kuaishou, Viber, Zalo, MeWe, Gab, Parler, Truth Social, Gettr, Minds, Odysee, Likee, Triller, Clapper, Lemon8, YikYak, Hacker News, Product Hunt, LiveJournal, Dreamwidth, Last.fm, Trakt and Flickr, on its own pink wash, deeper than AI and Search<br>&#8226; **Cloud storage** &mdash; 38 services, from Google Drive, Dropbox, OneDrive and iCloud Drive to MEGA, Proton Drive, Tresorit, Nextcloud and the object stores, each with its real address and logo, on its own cyan wash, apart from Social's pink and the paler AI and Search<br>&#8226; **Your order** &mdash; long-press any category and drop it on another to swap the two places, up, down, left or right, and long-press any site card to swap it with another inside its own section, Favourite or History; both orders are stored, while Favourite and History stay fixed at the top<br>&#8226; **Their own colour** &mdash; Favourite and History each take a card of their own hue, mixed into Dark or Light mode and into Normal, Liquid Glass or Frosted Glass<br>&#8226; **Google** &mdash; connect an account and Google Password Manager opens inside the app on that account; a saved password stays Google&#8217;s, and no password is ever read or stored here<br>&#8226; **Backup &amp; sync** &mdash; settings, favourites, history and picture sealed in one encrypted file; kept on the phone, in a cloud file, or synced to the private Google Drive app folder with one consent, rewritten after changes and on a chosen interval; a blank phone restores itself when Drive connects<br>&#8226; **Browser** &mdash; every site opens full screen inside the app, with a floating menu<br>&#8226; **Themes** &mdash; Dark mode and Light mode, and three effects: Normal, Liquid Glass and Frosted Glass, which sits on true black in Dark mode<br>&#8226; **Settings** &mdash; every switch in the section it belongs to, App security among them, with Pattern lock and PIN showing Off until a lock is actually set<br>&#8226; **Playback** &mdash; picture-in-picture and background playback<br>&#8226; **Downloads** &mdash; a download manager for every file a site sends<br>&#8226; **Blocking** &mdash; ad and tracker blocking, plus a userscript engine<br>&#8226; **Updates** &mdash; an in-app updater that installs the newest release<br>&#8226; **Logos** &mdash; every site logo unpacked from one offline pack in a single request, drawn with the card rather than a beat later; v1.94 carries 2,466 marks, every current site with a reachable mark, with all 70 Social rows, and pressing Download all logos unpacks the pack, fills any site it missed and rebinds the open grids at once. Only the eight dead movie and live TV hosts, which publish no reachable mark, keep a letter badge - and the panel reports the real count rather than calling a partial pack complete<br>&#8226; **Name cards** &mdash; every OnlyFans Accounts row is the creator's own picture with her name on it, sixteen of them — leak sites and cams — put their own picture across the whole box the same way, and every other row is the site's own logo in the middle of the card, cut free of its square on a dark card and kept as drawn on a light one or whenever the cut would break it <br>&#8226; **Profiles** — Settings opens with the circle, the name and `Edit profile · Connect Google`; Profiles starts as Anonymous, edits by hand, and takes the name and the picture from a connected Google account without ever replacing either one you set yourself, with Disconnect and Sign out of Google under it | 1.94 | [EverythingMoe](EverythingMoe) | [v1.94 release](../../releases/tag/v1.94) |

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
    keystore/everythingmoe.jks     signing key (password: android)
    src/com/everythingmoe/app/     55 Java files, programmatic UI, no AndroidX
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

Every release carries the signed APK, built and checked on a phone before it is
uploaded. The workflow builds `EverythingMoe.apk` on every push and keeps it as a run
artifact; it never replaces the signed APK on a release, so the download is the binary
that was actually installed.

```powershell
adb install -r EverythingMoe.apk
```

## Notes

- The APK is signed with a debug-style key committed to this repo so updates install over
  each other. It is not a Play Store key; do not reuse it for anything else.
- The EverythingMoe catalogue is credited to https://everythingmoe.com/: every section,
  site, tag and logo in `assets/sites.json` comes from that directory.
- The six NSFW sections (Porn Tubes 176, Asian Tubes 61, Live Sex Cams 72, OnlyFans 117, OnlyFans Accounts 143, TikTok Porn 41)
  come from https://theporndude.com/, its free lists only, with duplicates of existing sites
  dropped. YouTube sits in AMV.
- Blocking lists come from EasyList / EasyPrivacy (CC BY-SA 3.0, https://easylist.to).
- Chrome extensions cannot load in Android WebView; the app reimplements the useful parts
  (network + cosmetic blocking, userscripts) natively.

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
