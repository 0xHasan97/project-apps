# EverythingMoe (Android)

Source: https://github.com/0xHasan97/project-apps/tree/main/EverythingMoe - the signed APK
is on the [v1.178 release](https://github.com/0xHasan97/project-apps/releases/tag/v1.178).

A native Android directory of streaming and reading sites, with an in-app browser.

Most of the catalogue comes from [everythingmoe.com](https://everythingmoe.com/): its
sections, sites, tags and logos. The extra sources are named under Catalog data below.

## Screens

1. **Home** — the directory. One box per category (AI, Search, Social, Cloud Storage,
 Anime, Manga, Hentai, Novel, Drama, Movies & Shows, Live TV & Sports, Games, Apps,
 Download, Music, Schedule, Trackers, Western, Tools, Quiz, Trends, Guides, Art,
 VTuber, Gacha, Cosplay, AMV, Forums, ...) with its site count and the first few names. A
 search field filters all 4109 sites by name, domain, tag or category, best match first: an exact name, then a
   name that starts with the query, then a domain match, then the same text in the tags or
   the section. No site appears twice: where the same URL was listed in more than one
   section, only the first listing stays.

   **Favourite and History.** Two cards sit above the categories, drawn exactly like the
   section boxes, with the heart and the clock in their upper right corner. They are
   collections, not sections: a favourite or a visit is stored as the address and the name
   only, and the card that opens from it is still the section's own record, so the site is
   never copied, moved, renamed or taken out of its category. Every site card carries a
   bookmark in its own upper right corner, outlined while the site is not kept and filled
   while it is; tapping it pins or unpins the site on the spot, without opening the site,
   over a disc so the mark reads on a photograph as well. Favourite lists what was kept,
   newest first; History lists what was opened, newest first, with the time of the last
   visit under the name, one entry per site: opening the same site again moves it to the
   top and stamps it rather than adding a second row. History keeps the last 200 visits and
   its Clear action forgets every visit and nothing else, so Favourite and the sections are
   left as they were. Both collections survive a restart.

   **The marks.** Every box - the two collections and all thirty-nine categories - carries
   its own mark in the upper right corner: a screen with a face for Anime, a lantern for
   Donghua, a flame for Hentai, a book for Manga, a stack of books for Manhwa, a
   controller for Games, a capsule for Gacha, a mask for Cosplay, and so on. Each one is
   drawn on a 24 unit grid in the card's own hue - a portrait screen, a play frame, a
   webcam, a torii gate, a star, a calendar, a radar, a compass - so it stays sharp at any
   density, follows the card into light mode, and can be replaced without touching the
   layout. The name keeps one line and the mark keeps its corner, and every box is the
   same height, so the two columns line up from Favourite to Forums. Any category
can be long-pressed and dropped on another to exchange the two places; the order is
stored and Favourite and History never take part.

   **Their colour.** Favourite and History are not sections, so they do not wear a
   section's card: each is the card of the look in use, mixed with the hue of its own mark,
   a warm gold heart for Favourite and a calm sea blue for History, with the border and the
   heading taking that hue. Adult sections keep the red they always had. Nothing is
   hard-coded - the tint is mixed into whatever Dark or Light mode and Normal, Liquid Glass
   or Frosted Glass already paint - so the pair stands apart in every look, and the two
   stay apart from each other in all six.
2. **Category** — a grid of boxes, one per site (Anime = 107 boxes). Each box shows the
   site icon, the name and its domain. The icon is the site's own, won in this order: the
   icons its page declares, the icons its web app manifest lists, the usual touch icon
   paths, and its favicon. A repository page (GitHub, whose own icons are the octocat)
   is never asked, so a project keeps the icon the directory ships for it. That icon is
used even when it is only 16 pixels, because a soft logo still says which site a box
is, and a soft logo is never replaced by a letter: it is shown soft, rounded with the
card's own corner so a square favicon sits in a round box without four edges that do
not match it. Only a site with no mark anywhere shows its letter badge. Whatever is
   won is cached on disk, and Tool manager -> Tools -> Catalog fills that cache for the whole
   catalogue in one go: most of the catalogue's logos arrive as a single file from the release
   page, unpacked into the cache at line speed, every one of them a logo a card actually
   draws, and only if that file cannot be reached does the app walk the sites one by
   one instead. A first install opens that download by itself, and closes the panel once
   the file is in place; an install that already holds the logos, including one that
   arrived as an update, is left alone. Once the file is unpacked every open grid rebinds at
   once, and the row answers with how many logos are actually on disk - 2,326 marks for the
   2,333 site rows outside the account sections, because seven dead movie and live TV hosts
   publish no reachable mark; the 1,776 account cards draw their own pictures from the
   optional account pack below - and it only
   asks the release page again when a newer build ships a new pack. The Tools -> Catalog
   row itself is only a label: a download icon on the right opens the panel, and once the
   pack is installed a delete icon appears beside it. Delete asks for confirmation, clears
   only that pack's cache and marker so the row can download it again, and tapping download
   while the pack is installed just says it is already downloaded. The panel is drawn like
   a card, so it takes the mode and the effect in use rather than a grey box. A filter field
   narrows the grid.

   **The account pack.** A row is an account card when its section is `OnlyFans Accounts`,
   `NSFW Reddit Accounts` or `NSFW Twitter Accounts`, or when the row itself is marked
   `photo`. Those cards are pictures rather than marks, so they are not in the logo pack at
   all. The 1,776 account cards hold 1,774 pictures, and they travel in a separate
   `accounts.zip`. They stay online by default: a row fetches its own picture the first time
   it is drawn, then keeps it on disk. Tools -> Catalog has a second row, "Download
   account photos", with its own download and delete icons on the right: tapping download
   unpacks the whole optional pack into the same photo cache, after which every account
   card opens sharp and at once with no network, deleting asks first and clears only the
   account photo cache and marker, and tapping download after installation just says it
   is already downloaded. Without the pack
   the app works exactly as before, online, and a card already seen remains offline. The
   account pack is never downloaded by itself, and the first-launch offer stays the logo pack
   alone.

   The same rule decides every future addition: a new logo site is left without the
   `photo` mark, so its mark goes to `logos.zip`; a new account site is marked
   `photo: true`, so its picture goes to `accounts.zip` and its card behaves like every
   other account card. Sixteen account sites that were previously filed in ordinary
   categories - NudoStar, ThotsLife, Fapopedia and BaddiesChicks in OnlyFans; JAVHD.today,
   JAVSeen and MythAV in Asian Tubes; CamWhores, CamStreams, CamSmut, CamWhoresBay, KBJFree,
   KoreanBJ, WebcamRips.to, StripHub and WinKav in Live Sex Cams - had their pictures in the
   old logo pack. They now take the account rule too: no picture in `logos.zip`, 16 more
   pictures in `accounts.zip`, and an upgrade removes the old copies from the logo cache
   unless the current account pack is already installed.

   **AI Tools, Search, Social and Cloud.** Four boxes sit directly under Favourite
   and History, ahead of Anime, and use the same card. **AI** (364 sites) groups ChatGPT,
   Claude, Google Gemini, Google Flow, Kimi, DeepSeek, Qwen Chat, Grok, Meta AI and the
   rest under a chip strip - All, Chatbot, Image generation, Image editor, Video
   generator, Video editor and Adult (295) - so the grid narrows without leaving the
   category; what sits under Adult appears only with the 18+ switch on. Image generation
   adds Pollinations AI, Perchance AI, Craiyon, PixAI, SeaArt and, behind the 18+ switch,
   TheUncensored.AI.
   **Search** (23 sites) lists Google first, then Google Images, News, Translate and
   Scholar, and independent engines from Bing and DuckDuckGo to Brave, Startpage, Kagi,
   Yandex and Ecosia, so a search opens inside the app instead of a separate browser.

**Social Media** (70 sites) is now a directory of its own, with the popular networks
first, one after another: Facebook, Instagram, YouTube, TikTok, Messenger, WhatsApp,
LinkedIn, X (Twitter), Discord, Telegram, Threads, Snapchat, Google Meet, Zoom, Reddit,
GitHub, WeChat, LINE, Bilibili, Twitch, Rumble, Kick, Dailymotion, Vimeo and Pinterest.
Then Tumblr, Mastodon, Bluesky, Signal, VK, Weibo, Douyin, Clubhouse, BeReal, Meetup,
Nextdoor, Quora, Goodreads, Letterboxd, Strava, SoundCloud, Stack Overflow, 9GAG and
Imgur, then FetLife, which is marked `nsfw` and stays behind the 18+ switch, followed by
Odnoklassniki, QQ, Xiaohongshu, Kuaishou, Viber, Zalo, MeWe, Gab, Parler, Truth Social,
Gettr, Minds, Odysee, Likee, Triller, Clapper, Lemon8, YikYak, Hacker News, Product Hunt,
LiveJournal, Dreamwidth, Last.fm, Trakt and Flickr. Nothing is listed twice: every host
was checked against the whole catalogue before it was added. A fresh install, and any
device that never set a Social order, gets this sequence; an order already chosen is kept.
Messenger, WhatsApp, Discord and Telegram open their web login pages rather than an app
download page.

**Cloud Storage** (40 sites) follows Social: Google Drive, Dropbox, TeraBox, Gofile,
Microsoft OneDrive, iCloud Drive, MEGA, pCloud, Proton Drive, Sync.com, Tresorit,
Internxt, Filen, Koofr and the rest of the consumer services, then MediaFire, 4shared,
Box, Yandex Disk and OpenDrive, and the object stores - Amazon S3, Google Cloud Storage,
Azure Blob Storage, Backblaze B2, Wasabi, Cloudflare R2 and Nextcloud, ownCloud, Seafile,
Egnyte and ShareFile. Each opens in the app from its real address with its own favicon.

**A category can be picked up.** Long-press any category box and drop it on another:
the two cards exchange places, so a box can move up, down, left or right, and the list
scrolls when the finger is held at its edge. The order is stored and survives a restart.
Favourite and History are fixed at the top, and a category added by a later build is
appended rather than replacing the order already chosen.

**A site can be swapped too.** Long-press any site card in a section, Favourite or
History and drop it on another: the two cards exchange places, and the order is stored
and survives a restart. A site stays inside its own section, and the filter field has
to be empty while a card is moved, because the cards on screen are then a view of the
list rather than the list itself. The count line reminds you: "69 sites · Long-press to swap".

The AI and Search boxes wear the palest wash, the same custom surface at half the
strength, with a paler mark, so the pair reads above the catalogue without rivaling
Favourite and History. Social and Cloud take a wash of their own instead: pink for
Social, cyan for Cloud, a little deeper than the paler pair and mixed from the same
surface, so the four never read as one stripe of identical tints. Their marks keep
their full colour, since a paler pink and a paler cyan would lose the difference.

**Name cards.** Every row of `OnlyFans Accounts` is drawn as a card instead of a small
   icon above a caption: the creator's own picture fills a 152 dp box from the top edge, her
 name runs across the lower edge in serif and the domain sits under it. Every other
 section uses the
same 152 dp card for every other row, where the site's own mark sits in the middle of the box
with air on all four sides, so it never touches the box's edge or the name under it. The
mark is drawn exactly as the site drew it, background and all, in either mode. It is first
brought to the size the card draws it at and then cut with the card's own arc, so the
corner is the same on every card: a 16 px favicon, a soft photograph of a mark and a
1,200 px cover all take one arc, where measuring that arc in the logo's own pixels used
to leave a soft mark looking square next to a sharp one. The name and domain
 run across the lower edge in the theme's ink, and a
 site with no usable picture keeps its initials. Any card can be picked up and dropped on
another, and the two exchange places in the list the reader keeps. The rim is a hairline that follows the
 theme effect, red only on adult rows. A
   card reads its picture at up to 512 px from that site's own URL, kept in a cache of its
 own: for a logo the page is asked for its largest declared icon or touch icon, so a 512
 px
   mark stays 512 px instead of being cut down to the grid's 144 px. Pictures are stored as
   JPEG, or PNG where a logo keeps its transparency. A card with no picture at all keeps its
   coloured initials in the middle.
3. **Site** — tapping a box opens that site inside the app, full screen, with no app
   toolbar covering the site.
4. **Downloads** — the download manager, opened from the page menu or Settings. The
      media link box (Paste, Find downloads, YouTube/website/direct links) sits directly at the
   top of this screen, above every download with its live progress, its own speed and a
   Pause, Resume, Retry, Open or Delete action, and the folder new files land in. Two files
   download at once and the rest wait in the queue; a failed row starts again from the same
   link when tapped. Settings -> Downloads has **Download
   on Wi-Fi only**: jobs that start on mobile data wait and begin by themselves when
   Wi-Fi returns. **Send files over Wi-Fi** opens a small page on the local network with
   an upload box (files land in the app's `Incoming` folder) and links to download files
   from this phone; the server stops when the screen is left.
5. **Settings** — the gear icon at the right end of the Home row, next to the puzzle
   (`Extensions`) and the `18+` badge, also in the page menu. One row per switch or
   action, grouped into Profile, Appearance, Browser, Tools, Playback,
   App security, Backup, Downloads, Updates, Privacy and About: the profile row (the
   circle, the name and `Edit profile · Connect Google`), the theme manager row (mode and
   effect), the full screen status bar, the Tool manager (Private DNS & VPN first, then ads &
   trackers with live filter counts, extensions, userscripts, utilities, the Offline Toolbox
   and, in the full build, FFmpeg),
   picture-in-picture, notifications, the system picture-in-picture screen, the app's own
   lock - off, with the method in use and the waited time, and Pattern lock, PIN and
   Fingerprint beside it, each one reading Off until the lock is turned on - the download
   manager, automatic updates with the installed version, Block screenshots (FLAG_SECURE on the
   browser, players, viewers, toolbox and downloads, on by default), clear cookies and site data,
   reset app settings, and the version with links to the site and the source repo. A
   switch row is a title, a one-line subtitle and the switch, and taps anywhere on the
   row flip it; action rows end in a chevron. Every question the app asks is one of its
   own rounded cards, drawn in the mode and effect in use.

   **Storage and cache.** The **Storage** section holds one row, **Storage and cache**:
the screen shows how much room the site logo cache, the account photos, the Offline
Toolbox pack, temporary files (web cache and leftovers) and the Download/EverythingMoe
folder take on the phone, with a Clear action (after a confirmation) for each part
except Downloads, which opens the Download manager. Sizes are measured off the UI
thread.

   **Launcher shortcuts.** Long-press the app icon on the home screen for **Download
manager** and **Offline Toolbox**; both open their screen straight away in either build.

   **Catalog options.** **Tool manager -> Tools** opens with the Catalog options. The NSFW
   switch, the logo pack download and the optional account photos pack are no longer in
   Settings: they live in **Tool manager -> Tools**, with the same download and delete
   icons, confirmation dialogs and installed state. The Tools screen also keeps a small
   utilities card below them. The **Media downloader** features are built directly into
   the top of **Settings -> Downloads -> Download manager** (the Downloads screen); there
   is no separate Media downloader option or screen.

   **Private DNS & VPN.** Tool manager -> Private DNS & VPN (the first row) opens **Private DNS & VPN** in both builds,
   with two mutually exclusive modes (turning one on turns the other off).

   **Cloudflare WARP (full VPN).** A switch that routes every website, download,
   thumbnail and update from EverythingMoe through Cloudflare's WireGuard WARP tunnel.
   Only this app is included in the tunnel (`IncludedApplications`); other apps keep the
   phone's normal connection. It works even when the phone's own Private DNS is set to a
   hostname, asks for Android's VPN permission the first time, and reconnects by itself
   when the app is opened again. The first use registers an anonymous WARP profile with
   Cloudflare and stores its keys in the app's private preferences, with the private key
   sealed by Android Keystore (`SecretBox`) and an old plain key migrated on read; app
   preferences are excluded from Android backup and device transfer (see `res/xml`), and
   no account, email or password is needed. This mode is included in both the full and
   lite builds.

   **Private DNS (lookups only).** A switch that turns on DNS over HTTPS for EverythingMoe
   only. It uses a per-app local VPN (`addAllowedApplication` for this app), intercepts
   only this app's DNS lookups through a tiny local tunnel (a `/32` DNS route) and sends
   them encrypted to Cloudflare (`1.1.1.1`) or Google (`8.8.8.8`), leaving all other
   traffic on the normal connection and other apps on the phone's normal DNS. Both
   providers are offered as rows with a check mark on the active one; the first switch-on
   asks for Android's VPN permission, and turning it off restores this app's normal DNS. A
   status line shows Off, Starting or On and the provider in use. The phone's own strict
   Private DNS applies to VPNs too, so if it is set to a hostname the app shows an Action
   needed card and a button to open the phone's Private DNS settings; turn it off (or
   Automatic) there before switching this on. This needs no VPN account or credentials
   and can help when a site's domain fails to resolve on the phone's DNS.

Tapping the Anime box therefore shows KotoPlay, Re:Anime, Miruro, ... and tapping
KotoPlay loads https://kotoplay.to inside the app.

### Profiles

The gear screen opens with **Profile**: the circle the app would show for you, the name,
`Personal profile`, and `Edit profile · Connect Google` under it. Tapping it - or the
picture on the screen inside - opens **Profiles**, and every install starts there as
**Anonymous**: a neutral drawn avatar, no sign-up, and every part of the app works the
same. A name written on the **Edit profile** screen replaces Anonymous, an empty field
goes back to it, and a picture picked from the file browser is cropped square, kept
under the app's own folder and drawn round.

**Connect Google Account** opens Google's own sign-in page inside the app, on the same
session the browser uses, and reads the name, the address and the picture from the
account bar once the page has one. The account it found is shown first - the picture,
the name, the address, **Use this account** or **Another** - so nothing changes until
that is pressed. Connecting fills in the profile, and it never replaces a name or a
picture that was set by hand: those two are kept, and a stored Google picture is only
ever replaced by a later connection. **Disconnect Google Account** asks whether the
name and picture stay as they are or the profile goes back to Anonymous, and **Sign out
of Google** expires the Google cookies the browser holds while the profile stays, so the
next connection starts from the account screen. The Google account on the phone itself
is never signed out, and no password is ever read or stored.

### Google Password Manager

The row under the profile is **Google Password Manager**, and with an account connected
it opens Google's own passwords.google.com page inside the app, on the same session the
browser holds - every password saved to that account, straight from Google, with its
search, its checkup and its own settings. Nothing is copied: EverythingMoe never lists,
reads or stores a password, and an account added or removed in Chrome shows up here on
the next open. The row says where the passwords live ('Saved in <address>', then
'shown by Google'), **Sign out** on that screen clears the Google session and the
account, and without an account the screen reads **No passwords here** under a drawn
key with one way in, **Connect Google account**.

The same passwords are also what the phone itself offers: when EverythingMoe is the
default password manager (Autofill service), Google's fill sheet appears over the page
while a login is open. That is Android's autofill, not a list this app builds.

### Backup and sync

Settings has a **Backup** section between App security and Downloads: one row, **Backup &
sync**, opens a screen that keeps the settings, the favourites, the history, the profile
picture, the media library (playlists, media favourites and playback positions), the
order of categories and sites, and the reading positions and marks kept for documents
in one file. **Back up now** seals it with AES-256-GCM under a passphrase
(PBKDF2-HMAC-SHA1, 150,000 rounds, a fresh salt and IV) and writes it wherever Android's
file picker points; **Restore from a file** puts all of it back and reopens the app. A
backup written by an older build restores too: the parts it does not hold are left as
they are on the phone.

**Google Drive.** **Connect Google Drive** opens Google's consent page in the browser
once and returns with a token for this app's private folder (OAuth PKCE, `drive.appdata`);
no passphrase is asked. If this phone has no favourites, history or profile yet, connecting
pulls the copy already in the folder, restores it and uploads the result; if the phone
already holds something, the app says a copy is in the Drive and leaves it alone until
**Restore from Drive** is tapped. The token and the file key live in the Android Keystore,
so later backups and restores do not ask again. **Back up now** writes immediately,
**Back up every** sets 15 or 30 minutes, 1, 3 or 6 hours, or Off, and opening a screen after
a change writes again; a persisted JobScheduler job keeps the interval while the app is
closed. **Disconnect Google Drive** stops the copies and leaves the file in the app folder.

A file linked by an earlier build keeps its **Cloud file** card, where it can be restored
or stopped; its passphrase stays in the Keystore, so **Restore from the synced file** does
not ask for it again. New copies are made by the Google Drive card alone.

The app lock, PIN, pattern, recovery code and the Google session are never in the file, so
a restore cannot lock the user out or fake a connected account; connect Google again for
the picture and the password screen. Connecting Google for the profile is separate from
the Drive connection: the profile uses the browser session, while Drive uses its own
consent and can be disconnected without touching the profile.

### App security

The app's own lock has a section of its own in Settings, **App security**, between
Playback and Downloads: the **App lock** switch with the method in use under it (`Off`
until something is set), **Pattern lock**, **PIN protection**, **Fingerprint**, and **Lock
settings**, which opens the screen that turns it on and holds the wait before the lock asks
again. **Pattern lock** and **PIN protection** read `Off` until the lock is turned on, and
`Saved, not the lock in use` if a PIN or a pattern was kept and the lock is off - nothing
is ever shown as enabled on its own. Turning the lock on picks Pattern, PIN or
Fingerprint with a PIN or pattern as the way back, confirms it twice, and offers a
**recovery code** that is shown once and never again; the phone's own fingerprint sheet
is used when the phone has one. The PIN, the pattern and the recovery code are only ever
kept as salted PBKDF2 hashes. **Lock after** chooses how long the app can be away before
the lock asks again, **Lock now** puts it back at once, and **Protect saved passwords**
asks for the lock before the app's saved passwords open, whether or not the app itself is
locked. The lock screen is the app's own, drawn in the mode in use.

### Themes

The gear screen opens with **Appearance**, which holds one row: **Theme manager**, with
the mode in use under it. The row opens a screen of its own, the way Extensions does, and
that screen starts with **Mode**: one two part switch, **Dark mode** on the left and
**Light mode** on the right, drawn the way the system settings draw theirs, the mode in
use sitting on the accent. A small gap under it, one card shows a strip of the chosen
mode's screen (its backdrop, one of its cards, its title and its accent as a switch) with
the mode's name and a line saying what it is, so the switch and the card read as one
control. Picking a mode repaints this screen at once, and the choice is stored, so every
other screen and the next launch start in it.

- **Dark mode** (default) — the original look: an AMOLED black page, dark cards with a
  hairline border, the blue accent.
- **Light mode** — the Apple style light look: frosted white cards over a softly lit
  backdrop of blue, mint and violet fields, softer corners, the system blue accent, and
  the lighter grey for everything a switch leaves off. The system bars switch to dark
  icons with it, and dialogs and the page menu open in their light versions.

**Effect**, the three part switch under Mode, changes the surfaces rather than the
colours and keeps its name whatever the mode is:

- **Normal** — the solid cards the app has always had, one hairline border, no backdrop
  light.
- **Liquid Glass** — the original glass: a light falloff from the top left, mostly see
  through, and an edge that catches the backdrop, over one broad diagonal wash.
- **Frosted Glass** — the deeper glass: a tint that sits on true black, a one pixel rim
  that catches the light, and a highlight that fades from the top edge a little way down,
  which is what reads as thickness. On Dark mode the page behind it, the status bar and
  the navigation bar are all pure #000000, so an AMOLED panel keeps those pixels off;
  Light mode keeps the pale wash. Dialogs open on the same frosted panel.

An accent box in either glass effect takes the same rim and the same corner as the box it
sits in, so the blue switch on Dark mode and the blue switch on Light mode read as part
of the same pane. **Preview**, the last block, holds one card with a strip of that screen
(its backdrop, one of its cards, its title and its accent as a switch) and the mode and
the effect in use with a line about each. Picking either one repaints this screen at once
and is stored, so every other screen and the next launch open in it. An older install
that had the glass effect on opens on **Liquid Glass**, the look it already had.

Both palettes are plain tables in `Themes.java` (one row of fourteen colours each), so a
third mode is another row there. `Ui` reads the table the mode selects, draws the
backdrop, and, while the glass effect is on, gives every surface its translucent fill and
lit edge; each screen remembers the mode and the effect it was drawn with, so a change
rebuilds whatever screen you return to.

### NSFW switch

The ten adult sections (Hentai 46, Hentai Read 55, Porn Tubes 176, Asian 61, Live
Sex Cams 72, OnlyFans Accounts 143, OnlyFans 118, TikTok 41, NSFW Reddit Accounts 572
and NSFW Twitter Accounts 1,045)
stay hidden until the `18+`
badge on Home is tapped, exactly like the switch on the website. The choice is stored, so
it survives restarts. While it is off, those 2329 sites plus the 578 adult entries
inside the other sections (Games 150, Download 80, Art 39, Manhwa 11, AI 295, AMV 1,
Forums 1, Social 1) are dropped from the lists, search and the site counter, which reads
1202 sites in 30 categories; with the switch on it is 4109 sites in 40 categories.
The ten adult sections are credited to theporndude.com. Adult games are folded into Games as individual `nsfw`
sites, so they hide with the switch off while Games still lists its clean entries.

Once on, the badge and the boxes of everything adult turn red instead of green: the
section tiles and every adult site box, including the ones inside normal categories. The
names of the adult sections are red as well, while the names inside them and the counts
keep their usual colours.

### Browsing without app chrome

No toolbar sits above the page. Every control moved somewhere that does not cover the
site:

- **Back** — the system back gesture or button walks WebView history, then leaves the
  screen. Same path for three-button, two-button and gesture navigation.
- **Everything else** — a small floating `⋮` button at the bottom right opens the menu:
  back, forward, reload, site home, directory, downloads, share, copy link, external
  browser, desktop/mobile, popups, clear cookies and cache, extensions, per-site ad
  blocking, about. The menu also keeps `Save media on this page` and `Save this video`
  for YouTube links.
- **Download logo** — a round accent download button appears to the left of `⋮` as soon
  as the page has a video, playlist or stream to save (including any YouTube watch,
  Shorts or live link). Tapping it opens the same download popup; both floating buttons
  hide during fullscreen video and picture-in-picture.
- **Progress** — a 2 px accent line along the top edge while a page loads.
- The floating button hides during fullscreen video.
- **Status bar** — a frosted glass band by default. The WebView is inset by the status
  bar height, so the page starts directly below the band and never runs underneath it;
  the band is tinted with the page colour (lifted towards white) with a hairline along
  the bottom, so it reads as glass of that page rather than a foreign strip. The clock
  and battery icons follow the page as well: light on a dark page, dark on a light one.
  Settings -> Browser ("Full screen status bar", off by default) and the page menu (with
  a checkmark for the current state) drop the band and its inset for an edge to edge
  page, which is the mode for full bleed video; the band also stays out of the way when a
  page enters its own fullscreen, and the choice is re-applied whenever the app regains
  focus.

The window itself is the app background, so the launch animation and the first screen
are the same colour instead of a lighter platform grey, and Android 12 and newer draw
their launch splash over that background with the app icon. The icon there is its own
asset, not the launcher bitmap: the splash area is 288 dp wide and stretching 48 dp art
over it is what turned the letters soft, so the icon is drawn at icon size with the EM
mark as sharp as it is on the home screen, and no plate behind it.

### Playback

- **Picture-in-picture** — on Android 8+, leaving the app while media is playing shrinks
  the page into a floating window that shows the playing video and nothing else: the
  video is laid out over the window the moment the window exists, so the first frame the
  small window paints is already the video instead of a page that is still shrinking.
  Detection uses the page and the system audio state together, so players embedded in
  cross origin frames count too. The resize the small window causes is hidden from the
  page, which keeps players such as YouTube from stopping on it. Also in the page menu;
  if the system blocks the app, the reason is shown and Settings -> Playback links
  straight to the system screen. Players that live in a frame, which is most anime sites,
  are found the same way: the video is looked for inside the page's frames, the pause
  that follows the shrink is undone in each of them, and the playing one is pulled over
  the window so a frame player fills it like YouTube does; a page that keeps its video
  out of reach is still followed by its sound. When the player is the page's own video,
  the window also carries previous, play or pause and next buttons next to the system's
  close and full screen ones, and they press the page's own player so they act on the
  video the window shows; next and previous skip ten seconds where the page has no
  buttons. A player inside a frame gets the video alone, because its buttons belong to
  another site and cannot be pressed from here. A site that runs its player in another
  site's frame can also hand over its own fullscreen view: tapping the player's fullscreen
  button and then leaving the app floats that view alone, so the window holds the picture
  and none of the page, and the site's own controls come along with it. YouTube keeps the
  path described above, unchanged. With the switch off, leaving during
 playback says so once instead of doing nothing. Locking the phone from the floating
 window leaves the video playing: the window
  goes with the screen, the page is not paused and the notification keeps its controls.
  Off by default.
- **Allow notifications** — the single switch behind background playback: while it is on, a
  page that is playing keeps its sound once the app is off screen, and a notification stays
  in the shade and on the lock screen. Switching it on asks Android for the notification
  permission; turning the app's notifications off in the system screen stops background
  playback with them, so the two are never separate switches. It needs no battery
  allowance, so the "Let app always run in background?" dialog is never raised. Phones with
  their own manager (Realme, Xiaomi, Samsung, OPPO) can still stop it, and only their
  "allow background activity" or "auto-start" switch changes that. Off by default. While it
  is on the app also owns a media session, so the notification,
  the lock screen and the control centre media player show the page title, the site and
  the player's own thumbnail, with play, pause and skipping ten seconds either way; every
  one of those commands is run on the page itself, and the floating window keeps the same
  controls while it floats, and a pause taken from that window keeps them instead of
  losing them a few seconds later. Leaving and coming back still stops silent pages as
  before, and Picture-in-picture is unaffected by this switch.
- Both switches live in Settings -> Playback and are stored with the other preferences.

### Offline files and media

- **This phone and Card** — the file screens use Android's Storage Access Framework: the
  app asks for no broad storage permission. Choose a folder in the system picker (the
  Allowed folders row in Settings, the My Files card, or the Files room card) and the
  app keeps that grant across restarts. Every folder and every file in the chosen folder
  shows, hidden ones, empty folders and 0-byte files included, with a real folder icon
  and the item count and size on each folder row.
- **Open anything inside the app** — tapping a video or audio file plays it in the app's
  players with the rest of its folder queued; tapping a music track in Media library,
  playlists, favourites, recent or the file list starts it again from 0:00, and a track
  that reached its end is never reopened at its last frame; a picture opens in the full-screen picture
  viewer (pinch, pan, swipe between the folder's pictures); PDFs render page by page;
  unknown binary files show details and a hex preview. An APK goes straight to Android's
  own installer. Nothing else is handed to another app.
- **Continue where you stopped** — video and audio files remember the last position per
  file. A file that stopped after the first few seconds offers **Continue from mm:ss** or
  **Start over** when it opens, and a finished file starts again from the beginning.
- **Torrent files** — a `.torrent` opens in a viewer that shows its name, size, piece
  count, info hash, trackers and every file inside. Download this torrent fetches the
  pieces inside the app (HTTP and UDP trackers, SHA-1 check on each piece) and saves the
  files under `Download/<torrent name>/`; progress, pause, resume, remove and Open work
  in the Download manager, and an interrupted download resumes from the pieces already
  checked. Magnet links work too: paste one in the Download manager, or tap a `magnet:`
  link in the in-app browser. The engine finds peers from the link's trackers, a few
  public trackers and the DHT, asks them for the torrent details (BEP 9), checks the
  info hash, then downloads the files the same way. Both hex and base32 `btih` hashes
  work; hybrid links that carry `btih` and `btmh` download through their `btih` hash,
  while v2-only (`btmh` only) links are refused with a clear message. Settings →
  Downloads has **Torrent download limit** and **Torrent upload limit** (KB/s, 0 is no
  limit) and **Seed after download** (minutes): while seeding, the app stays connected
  to peers, sends the pieces they ask for inside the upload limit, and reports real
  uploaded/downloaded bytes to trackers. Peers connect out only; there is no incoming
  port listener.
- **Editable text and documents** — `.txt` and other text files open in an editor; `.docx`,
  `.xlsx` and `.pptx` open with their real text (Word paragraphs, Excel sheets with tabs
  between cells, PowerPoint slides). Edits stay in memory until Save writes them back into
  the same file - a temporary edit you can throw away with **Discard unsaved changes** -
  and auto-save (on by default, switched on or off in the toolbar or the ⋮ menu) writes
  the file after a short pause and keeps the marks. The toolbar carries icon buttons for
  **Undo change** (↶) and **Redo change** (↷), the **Mark** highlighter, a **Save** pill and
  the auto-save switch. Select text or lines and tap Mark to highlight them, tap Mark
  again to remove the highlight. Marks in Word, Excel and PowerPoint are written into the
  file itself as native highlights (Word `w:highlight`, PowerPoint `a:highlight`, Excel
  yellow cell fill) by Save and auto-save, and are read back from the file on the next
  open, so other document apps show them too; marks in plain text stay in the app. Excel
  sheets can grow: new lines are appended as new rows below the last row. The viewer
  remembers where you stopped reading in every file and scrolls back there next time, with
  a short "Continued where you left off" notice.
- **My Files** — the home button **Offline files and media** opens the file manager layout: storage cards for All files and SD card (used like "101.3 GB | 128 GB" with a bar), category tiles (Photos, Videos, Audio, Documents, APKs, Archives, Apps with counts), a Sources list (Bluetooth, Downloads, Messenger) that opens those folders, a bottom bar (Recents | Files), and a blue broom button that opens Storage and cache. **Photos and Videos** show folders (albums) first, then the items inside: Photos albums open as a grid, waterfall or list, the pictures inside in the same three views (waterfall tiles carry a small JPG badge); Videos lists the video folders with thumbnail covers and the videos inside. **Folders** start at All files (or SD card) with a blue breadcrumb, a + button with New folder and New file, search, and rows for folders ("0 items | September 3", blue folder icon with a small mark for Documents, Download, Movies, Music, DCIM) and files ("68.5 MB | September 18", real thumbnails for pictures and videos and a page preview for documents). **Documents** has All / DOC / XLS / PPT / PDF / OFD / TXT tabs and date groups (Today, 1 day ago, 3 days ago, a date); **Archives** has All / ZIP / RAR / 7Z / JAR tabs; **APKs** has Not installed / Installed tabs with "App name | size | Version: x". Every menu is a floating card that hangs under its button: the view menu (Grid view / Waterfall / List view with a check), the ⋮ menu (Internal storage and External storage filters, Edit, and Sort with a Descending/Ascending subtitle), the Sort card (the current field is grayed out and cannot be tapped; tap another field to apply it and close the card, tap Sort to flip the direction), the + card, the home ⋮ card and the bottom More card. Long-press any item for the selection bar: Cancel | n selected | Select all, and the bottom actions Share, Tags, Move, Delete and More. **More** holds Copy, Details, Compress, Rename, Lock, Open with and Create Home screen shortcut (Copy, Details, Compress and Lock when several items are selected); Tags shows the colour dots above the bar. **Copy** and **Move** open Android's folder picker; the selected items then go into the folder you allow there. A small arrow pill on the right edge shows the scroll position on long lists (the only scroll bar). The storage cards show the real storage use in decimal GB against the advertised capacity (e.g. "102.0 GB | 128 GB"). Tapping a ZIP, RAR, 7Z or JAR opens it in place: breadcrumb, folders inside, rows with size and date, a select button, and an "Extract files" button; selected files (or all of them) are extracted through the Extract files card (Filename with counter and clear, Location with Edit, OK, Cancel) into the folder you pick with Android's folder picker, under the archive's name. Locked items hide from the lists and unlock from the home ⋮ menu's Locked files. The old library screen (music queue, playlists) stays reachable from the music player's library button.
- **PDF view and marks** — PDF pages render inside the viewer. Tap **Mark** to enter mark
  mode, drag across the words on a page to draw a yellow highlight, and tap Mark again to
  leave mark mode and scroll normally. Highlights are undoable and redoable, and Save or
  auto-save writes them straight into the PDF file as real yellow `/Highlight`
  annotations (QuadPoints over the marked area) while keeping the page's other
  annotations, so every PDF reader shows them; existing highlights are read back from the
  file on open. The PDF is rebuilt with a fresh classic cross-reference table, supporting
  files with classic tables as well as cross-reference and object streams. Encrypted
  PDFs, rotated pages that carry marks and other unusual structures fall back to app-only
  marks with a notice.
- **PDF tools** — the viewer's ⋮ Document options has **PDF tools**: rotate every page 90
  degrees, compress into a smaller copy, extract pages (type a range such as `1-3,5`),
  merge with another PDF picked from the phone, add a text note along the bottom of every
  page, or draw a signature with a finger for the last page. The result is written as a
  new PDF in `Download/EverythingMoe`; the original file is never touched. The copy is
  built page by page, so text in the output is no longer selectable.
- **Browser tabs** — the page menu has **New tab**: a tab strip appears over the top of
  the page with a pill for each open tab (title, × to close, ＋ for another). Tapping a
  pill loads that tab's address again in the same WebView, so tabs cost no extra memory
  and keep no page state. **Private tab** opens in its own window without cookies or
  History, and **New window** opens another browser window.
- **Online subtitles** — the Subtitle menu has **Search subtitles online**. It asks once
  for a free OpenSubtitles API key (kept in the app's private settings), searches by film
  or show name, lists the matches, downloads the picked subtitle and turns it on for the
  video. Subtitle timing (±0.1 s and ±0.5 s steps) is in the same menu.
- **New file** — the Files room has a **＋ New file** button that asks for the type (Text
  `.txt`, Word `.docx`, Excel `.xlsx`, PowerPoint `.pptx`, PDF `.pdf`) and a name, creates
  a small valid starter file in `Download/EverythingMoe` with the name as its heading, and
  opens it straight away in the editor or PDF viewer.
- **Archives** — `.zip` (and `.jar`/`.apk` when opened from a viewer), `.rar` (RAR4 and
  RAR5) and `.7z` open as a list you can tap to open a single entry in-app, or Extract
  all into `Download/<archive name>/`. A password-protected RAR or a ZipCrypto ZIP asks
  for its password once and then lists, opens and extracts its entries; a wrong password
  asks again. AES-encrypted ZIP files are refused with a message that names the reason.
- **Select, rename, move or copy** — Select turns folder and file rows into checkboxes
  for single selection, multiple selection or Select all (folders count too); the action
  bar is a fixed dock at the bottom of the screen, so Rename, Move to…, Copy to… and
  Delete stay reachable after scrolling, and the list keeps its scroll position when a
  row is ticked. Rename works on one file or one folder, keeps the file extension, and
  refuses a name that already exists; the keyboard closes when selection starts. Move
  and copy use a folder picker that can jump between This phone and Card, and a folder is
  never copied or moved into itself. Long-press a row to start selection with it ticked;
  the folder arrow still opens the folder, and the file ⋮ menu has Open, Move to…,
  Copy to…, Details, Rename and Delete.
- **Torrent chip** — the Files room filter chips include **Torrent** (`.torrent` files) and
  stored chip positions shift once so existing choices stay on the same category.
- **Subtitles** — the subtitle loader reads SRT, WebVTT, ASS/SSA, MicroDVD, SubViewer
  (`.sbv`), SAMI and LRC files, gzip-compressed `.gz` subtitles, UTF-8, UTF-16 (with or
  without BOM) and legacy encodings, and HTML entities. Several subtitle files can be
  on at once: subtitle files next to the video that belong to it load together, and the
  Subtitles menu lists every one of them (plus the files picked before) with a ✓; tap one
  to turn it on or off while the others stay on, and the lines of all active files show
  as one block. Picture subtitle tracks inside the file (PGS, VobSub, DVB) are drawn as
  bitmaps over the picture; text tracks inside the file (SRT, ASS/SSA, WebVTT, Teletext,
  DVB text, PGS text and the rest Media3 reads) keep working the same way and use the
  same size, colour and font. Every video remembers its own subtitle choice: which
  files or text tracks were on, whether subtitles were turned off, and the size, colour
  and font picked for it, so the next open starts the same way.
- **Photo and video multi-select** — in the Media library, long-press a photo tile or a
  video row to start selection; tap more to add or remove them. A fixed dock at the
  bottom shows how many are picked with All, None and Cancel, and the actions: photos
  get Share, Favourite, Details and Delete, while videos get Share, Favourite, Rename and
  Delete. The grid and list keep their scroll position while ticking.
- **Photo details** — the photo viewer's ℹ︎ button and the photo dock's Details show the
  full metadata: name, folder, type, size, pixels, taken date, camera make and model,
  lens, exposure time, f-number, ISO, focal length (and 35 mm equal), white balance,
  flash, orientation, software, place (GPS latitude/longitude), altitude and the file path.
- **Photo editor** — the photo viewer's ✎︎ button opens the editor: rotate left and right,
  flip across and down, colour filters (Original, Black & white, Warm, Cool, Vivid,
  Faded), Undo, Reset and Save. Save writes a copy named `edited_<name>_<date>.jpg` into
  `Pictures/EverythingMoe`; the original is kept.
- **Filters and search** — the filter list adds Internal only and External only so the
  folders and file rooms show one volume at a time; search matches files and folders
  across the volume and opens a result folder straight away.
- **Files room chips** — the subcategory chips (All files, PDF, Word, Excel, …) belong
  to the Files room alone and do not change the Filter row in the View options sheet.
  Swipe left or right on the list to move to the next or previous subcategory, and the
  chip bar scrolls so the selected chip is always on screen, both after a tap and after
  a swipe. The Files room card for All files access opens Android's folder picker, so
  the app can read the folder you choose without any broad storage permission.
- **Video thumbnails** — in the Media library, video rows in Videos, Recent and
  Favourites show a real frame from the file instead of the drawn play mark. Frames are
  decoded off the drawing thread, cropped to the row tile, kept in a small memory cache,
  and loaded as rows come near the eye; the kind badge and duration stay over the frame,
  and a file whose picture cannot be read keeps the drawn mark.

### Offline Toolbox

- **Tool manager entry** — the Tool manager opens with Private DNS & VPN first and has an Offline Toolbox row that opens its own
  window. Before the pack is on the phone it shows the download size (62.3 MB) and a
  Download button; the download runs in the app with live progress and a Cancel button,
  then unpacks into the app's private storage (about 122 MB, 12,924 files). The download URL,
  exact byte count, SHA-256 and optional file count and unpacked byte totals come from
  `toolbox-manifest.json` on the release (with a hash-pinned v1.162 fallback). The shared
  `PackInstaller` downloads into a `.part` file that a stopped or cancelled download resumes
  with a Range request, verifies the zip before unpacking, unpacks into a staging folder and
  writes a `.installed` marker (schema, pack version, SHA-256) that is checked before the
  toolbox is treated as installed. The screen shows the installed version, an update badge
  and button when the manifest is newer, and a Resume button when a partial download is on
  the phone. About 200 MB free is checked before downloading and while installing.
  On a WebView older than Chromium 90 the download button is replaced by an update notice.
- **Runs with no internet** — the WebView loads `appassets.androidplatform.net` and every
  request for that host is answered from the local `filesDir/toolbox` folder (deep links
  fall back to `index.html`, queries and hashes are ignored), so all 549 browser tools
  open and run offline. Requests for any other host get a 403 (page requests and, on
  modern WebView, service worker requests too), and data/blob/about/javascript
  main-frame navigation is blocked. Content access, geolocation and the WebSQL database
  are off, so page scripts cannot reach local files.
  PDF.js, BusyTeX WASM, fonts and the 22 locales are already on disk. Only the developer
  HTTP Client's Send button still calls the network.
- **Files in and out** — file inputs open Android's document chooser (multiple selection
  allowed); tool exports (blob or data downloads) are streamed in 256 KB chunks over a
  small `EMTool` JavaScript bridge into `Downloads/EverythingMoe`, and copy buttons use
  the Android clipboard through the same bridge. `EMTool` requires the per-page token,
  a local `appassets` page URL and (for saving) a recent touch, so remote frames cannot
  call it. External links open in the app's browser, the top bar has a home and reload
  button, and Back walks the tool's history.
- **After install** — Open toolbox starts the local window immediately; Download again /
  update fetches and unpacks a fresh copy while keeping the old one until the new one is
  ready; Delete from phone removes the extracted files and the temporary zip. Downloading
  stops if the app process is killed and the next attempt starts clean.

### X profiles behind the age gate

X sometimes replaces an age-restricted profile with "Age-restricted account" before it
sends a single post. On x.com and twitter.com the app watches for that page, and only for
it: the profile opens in a reader built on the public FxEmbed API, with its banner, avatar,
bio, counts, recent media and posts. A picture or video opens full screen in the same
reader. Normal X profiles stay in the browser. Every X page also loses the "Get the full
app experience" app sheet. "Open on X" hands the address to an external browser, so the
gate cannot bounce back into the reader. The reader needs no X login and keeps no X
cookies; protected accounts, and a single age-gated post outside a profile, still open on
X. Media comes from FxEmbed, so a profile that service cannot read shows a retry.

### App sheets and web logins

TikTok and Threads cover a phone visit with a "Get the full app experience" sheet that
opens, or tries to open, the installed app. The bundled App prompt hider userscript
watches both sites: it hides only a sheet that carries that wording (or the Threads
"Thread on Threads" wording), puts the page scroll back, and leaves login, comments and
ordinary dialogs alone. It runs through the app engine, so no extension is needed.

Messenger and Discord start on their web login pages (`/login/` and `/login`) instead of
a download page. Messenger also gets the desktop UA, and its wide viewport stays off,
so its `/login/` form is not shrunk to a stamp. WhatsApp starts on `web.whatsapp.com`;
that host is given the desktop user agent automatically because WhatsApp Web refuses a
mobile or WebView UA. WhatsApp Web has no viewport meta tag, so the page is CSS-zoomed
to 0.7 on a phone to keep the QR panel inside the screen. Telegram starts on
`web.telegram.org`. All of them stay inside the app, including their sign-in forms, so
a QR code or a password login does not hand the visit to another app.

## Site compatibility work

- User agent is the WebView UA with the `; wv` / `Version/4.0` markers stripped, so
  sites do not treat the app as an embedded viewer (several streaming sites refuse
  playback otherwise). Desktop UA toggle included; WhatsApp Web and Messenger get the desktop UA on
  their own because they refuse or deface a phone visit.
- JavaScript, DOM storage, database, cookies + third-party cookies, autoplay (shared
  WebView defaults in `WebSetup`), wide viewport, zoom; mixed http/https content is
  never allowed and the manifest sets `usesCleartextTraffic="false"`.
- `target="_blank"` / `window.open()` are bridged into the app; automatic popups are
  dropped by default, a user-tapped popup opens in the app. Toggle in the menu.
- File uploads use the system picker (multi-select), downloads use DownloadManager with
  the page cookies and UA, video fullscreen via `onShowCustomView`.
- Network failure shows a native retry panel; JS alert/confirm/prompt use WebView dialogs.
- Predictive back (Android 13+) and system-bar insets (Android 15+ edge-to-edge).

## Extensions

Android WebView cannot load Chromium extensions (`.crx`), so uBlock Origin Lite and
Tampermonkey cannot be installed as extensions. The app ships native equivalents and a
settings screen for them, opened from the puzzle icon on Home or the browser menu.

**Ad and tracker blocking (uBlock style)**

- Network blocking in `shouldInterceptRequest`: a blocked host and every parent domain
  are refused before download. Bundled lists: 48,918 ad hosts from EasyList, 43,557
  tracker hosts from EasyPrivacy (loaded only on the stronger level).
- List pack: newer lists arrive as `lists.zip` (`ads.txt`, `trackers.txt`, `cosmetic.css`)
  with `lists-manifest.json` from the release, installed by the same `PackInstaller`.
  Ads & trackers -> The lists shows the list version, an Update available badge and an
  Update lists button; installed lists are read first, and the bundled copies stay as the
  baseline and fallback.
- Element hiding: 4,000 EasyList generic selectors injected as CSS (`#em-blocker`).
- YouTube serves its ads from the same hosts as the video, so they are removed inside the
  page instead: the player response loses its ad breaks and promoted cards before the
  player reads them, a running ad is skipped by pressing its button or seeking past it,
  promoted cards and feed blocks are removed as they appear, and sponsor segments are
  fetched from SponsorBlock and jumped over.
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
  `GM_notification` (console), `GM_setClipboard`, `GM_registerMenuCommand` (no-op),
  `GM_cookie` (document.cookie backed list/set/delete), `GM_xmlhttpRequest` (fetch
  based), `unsafeWindow`, plus the newer `GM.*` object.
- Default run at is document idle; `@run-at document-start` runs immediately.
- `@require` files are downloaded once when a script is added and inlined before its
  body, so a host serving JavaScript as plain text still works. Hosts are allowlisted
  (unpkg, jsDelivr, cdnjs, code.jquery, Greasy Fork, gm4-polyfill) and a
  `#sha256-` / `#sha384-` / `#sha512-` SRI fragment is required and verified before the
  code is kept: a file with no pin or a wrong pin is blocked. The install then offers
  **Load anyway for this script**, which keeps that unpinned file for that one
  script only; files from other hosts stay blocked. Built-in and pasted scripts fall
  back to loading only allowlisted URLs as page scripts.
- Add scripts by URL (Greasy Fork raw `.user.js`) or by pasting the code; each script can
  be enabled or removed individually, and toggling anything rewrites the open page.
- The **Suggested userscripts** rows install curated third-party scripts in one tap:
  [Bypass.city](https://bypass.city) (with its
  [install guide](https://bypass.city/how-to-install-userscript)),
  [Bypass All Shortlinks Debloated](https://openuserjs.org/scripts/gongchandang49/Bypass_All_Shortlinks_Debloated),
  [Bypass All Shortlinks Manual Captcha](https://openuserjs.org/scripts/Bloggerpemula/Bypass_All_Shortlinks_Manual_Captcha),
  [Bypass All Shortlinks](https://greasyfork.org/en/scripts/431691-bypass-all-shortlinks),
  [Remove Reddit Login Requirement](https://github.com/0xHasan97/project-apps/blob/main/EverythingMoe/assets/userscript-reddit.user.js),
  and [Pixeldrain Tweaks](https://greasyfork.org/en/scripts/551561-pixeldrain-tweaks).
  They run through the app's userscript engine, so no Tampermonkey or desktop extension
  is needed. The three shortlink variants target the same pages, so enable only one at a
  time. Installing a suggestion again updates the existing copy instead of adding a
  duplicate.

  All rows except Reddit are fetched from the script host, not bundled in the APK. The
  Reddit row installs a patched build of SoCuul's MIT-licensed script, because upstream
  1.0.13 only clears the older modal and misses the mature-content bottom sheet Reddit
  serves now. The patch is hosted in this repository and also bundled so a copy installed
  from the old Greasy Fork URL is migrated in place on the next launch, keeping its saved
  enabled switch. The patch only removes the prompt; it does not sign in for you.
- Every script is injected on its own, so one broken script cannot stop the others.
- **Per-site switches.** Tap a script's name in the Added userscripts list to keep it off
  on chosen sites (type a host such as `example.com`), or open the browser menu's
  **Userscripts on this site** row for a ✓ list of the scripts that match the page; tap
  one to turn it off or on for that site alone. The page reloads with the new choice,
  the setting is stored with the script, and a global switch in the list still turns the
  whole script on or off everywhere.

**Built in scripts**

- Six scripts ship inside the APK and are installed and enabled on every launch, so a
  site that needs them works out of the box:
  [Manga OnlineViewer](https://openuserjs.org/scripts/TagoDR/Manga_OnlineViewer),
  [Novel Downloader](https://greasyfork.org/en/scripts/406070),
  [nHentai Downloader](https://openuserjs.org/scripts/baivong/nHentai_Downloader),
  [eHunter](https://openuserjs.org/scripts/alexchen/eHunter), **X age verification
  bypass** and **App prompt hider**.
- The first four cover only manga, novel and gallery sites: the video downloaders and
  the every-page ComicLooms bundle were removed, they either never matched the mobile
  URLs this browser opens or threw on the pages they ran on.
- **X age verification bypass** runs only on `x.com` and `twitter.com`. At document
  start it sets
  `featureSwitch.defaultConfig.rweb_age_assurance_flow_enabled.value` and
  `featureSwitch.user.config.rweb_age_assurance_flow_enabled.value` to false, and it
  replaces `AgeVerificationPrompt` in X's API JSON before the page reads it, through
  both `fetch` and `XMLHttpRequest`. That is the same result as the uBO `set` and
  `trusted-replace-xhr-response` / `trusted-replace-fetch-response` filters. The app
  has no uBO scriptlet engine, so this ships as a userscript instead. It is best
  effort: X's newer interface may change the response shape, and then the prompt can
  return until the script is updated.
- They are marked `Built in` in the list with English names even where the header is
  Chinese, keep working after a settings reset, and are refreshed from the bundled copy
  when an app update brings a newer version.
- Update check: automatic once every 24 hours when Extensions opens, and on demand with
  the `Check for updates` row, which also shows when it last ran. Each built-in script's
  SHA-256 is pinned in `BuiltinScripts.java`; a download whose hash does not match is
  ignored, so upstream changes only arrive with a new app release that updates the pin.
- `@include` / `@exclude` accept `/regex/` lines as well as glob patterns.
- `GM_download` (and the `GM.download` alias) uses a normal anchor download in the page,
  which reaches the download manager, and does not call the `EMApp` bridge. The browser
  bridge itself requires the per-page token and, for saving, a recent touch, and ignores
  page-supplied filename and MIME.

## App updates

The APK updates itself from the project releases page, so there is no need to open GitHub
and sideload each version by hand.

- `Install updates automatically` (Settings -> Updates, off by default): on launch the
  newest release is checked at most every 12 hours, the APK is downloaded to the app cache
  and the Android installer opens with it.
- The Updates section opens with the installed build: its name, `Lite build` or
  `Full build`, and a visible **New version X is available - tap to update** note when
  the last check found a newer release; otherwise it reads `Up to date`.
- `Check for updates` does the same on demand and shows when it last ran next to the
  installed version and build name.
- `Installs from this app` reports whether Android allows the installer; when it is
  blocked the row opens the system screen that grants it, which Android asks for once.
- The APK is handed to the Android installer through an install session, so the
  "Open with" chooser never appears and no storage permission is involved.
- Before installing, `AppUpdater` verifies the downloaded file against the release
  asset's `sha256:` digest when present, checks that the archive package name matches
  and its versionCode is strictly newer than the installed app, and requires the
  archive signing certificate to match the current app. A mismatched package is deleted
  and reported as failed verification. Note: builds before 1.153 used a burned key, so
  the new-key 1.153 APK cannot update an old-key 1.152 install in place (uninstall once).

## Downloads

Download buttons work on the phone: a page download, a `GM_download` from a userscript
and a `blob:`/data link the page hands over all end up in the same place.

- **Manager** — page menu -> `Downloads`, or the notification. One row per file: name,
  bytes done of total with percent and speed when the server reports a size, an
  indeterminate bar when it does not, and `Pause`, `Resume`, `Wait`, `Open` or `Remove` on
  the right. Paused downloads keep a `Resume` and now also a `Remove` that drops the row
  and its cached parts; an unfinished job loaded after the app stopped comes back paused,
  ready to resume, instead of looking failed. Finished rows also show a red **Delete**
  action: after one confirmation it permanently removes the saved file from the phone
  (MediaStore entry, document URI or direct path, then asks the media scanner to refresh),
  drops the row from Download history, and reports `Deleted from the phone`; if the file
  cannot be removed it leaves the row and says so.
- **Where files go** — the phone's `Download` folder by default (MediaStore on Android
  10+, the public Downloads folder below). The folder picker card was removed from the
  Download manager screen; the header still shows `Saved to <folder>`.
- **In the background** — a `dataSync` foreground service keeps the queue running with a
  progress notification (`Downloading <name> - 42%`); it stops itself when the queue is
  empty. Two downloads run at a time, the rest wait.
- Files are written to a `.part` file in the app cache first, then copied to the chosen
  folder, so a cancelled or failed download never leaves a half file behind.
- **Opening a saved file** — `Open` (or tapping a saved row) plays or shows it directly
  inside the app with the same video/audio player or file viewer used by Offline files;
  no external app chooser appears.
- **Media downloader** — built into the top of **Settings -> Downloads -> Download
  manager** (the Downloads screen): paste a link (or copy one and leave the field empty),
  tap **Find downloads**, and pick a quality, sound track or file from a bottom-sheet popup
  with the video's thumbnail or the site's logo. The YouTube popup has three tabs at the
  top - **Music**, **Video** and **All formats** (the default) - so sound-only tracks,
  picture choices and the full list can be reached without hunting. It accepts YouTube
  watch, Shorts, live and youtu.be links, any website page (video/source/audio tags,
  og/twitter video and image meta tags, escaped player URLs, and up to three embedded
  frames), HLS `.m3u8` and DASH `.mpd` playlists and direct video/audio/file links. Links
  must be `https://`: an `http://` link is refused with "This site has no HTTPS, so
  EverythingMoe cannot open it.", and the browser shows the same text when an `http://`
  page is blocked. Every
  pick is handed to the same Downloads queue described below. While browsing, the floating
  download logo appears whenever a page can be saved and opens the same popup; the video
  thumbnail, author and duration are shown when YouTube supplies them, otherwise the site's
  logo, with a download icon as fallback.
- **YouTube** — links are resolved through YouTube's player API (visionOS first with a
  visitor id from the watch page, then Android VR and iOS as fallbacks), offering both
  muxed files and separate picture and sound tracks for higher qualities including 4K.
  Every choice carries its real container: WebM VP9 choices lead each height ahead of
  MP4 AV1/AVC, and WebM picture and sound tracks are joined with `WebmMux` (MediaExtractor
  and MediaMuxer, no re-encode) into a `.webm` file, while MP4 pairs continue through
  `Mp4Mux`. Every sound-only track YouTube supplied is listed - Opus, AAC and the rest,
  sorted by bitrate - and the full build adds a **Music -> Sound only - MP3 320 kbps
  (converted)** choice first, which downloads the best sound track and converts it with
  FFmpeg's `libmp3lame` to a real 320 kbps MP3 (the row reads `Converting to MP3 320 kbps`
  while it runs). The lite build has no encoder, so that option is left out. Full-range
  visionOS links avoid the YouTube 60-second cut-off. A single-connection YouTube job now
  opens one open-ended `Range: bytes=0-` connection and streams the whole file on it, so a
  link signed for one public address is never split across two routes; a 403/410 renews
  the current sound or picture link (up to twelve tries) and resumes the same connection
  path. Downloads whose size is only revealed by the server update their progress total as
  soon as the first range answer arrives.
- **Videos from any site** — the page menu's `Save media on this page (N)` lists every
  video or sound the page asked for while it played: plain files with their size, the
  qualities of an `.m3u8` playlist (fetched in 64 KB parts, four at a time, then joined),
  and the sizes of a DASH `.mpd` manifest. No site is coded in: the addresses come from
  the page itself (a media element's `src`, the browser's own requests, and a small hook
  around the player's `XMLHttpRequest`/`fetch`), so the same path works on an HLS site, a
  DASH site or a plain `.mp4` one. A playlist recorded off the wire is remuxed to MP4 with
  the phone's own `MediaExtractor`/`MediaMuxer` — no re-encode, only the container changes;
  the `.ts` is kept only if that fails. A DASH pick reads the manifest twice (once to list
  the sizes, once for the job), downloads picture and sound separately and joins them into
  one fragmented MP4.
- `Clear finished` empties the history and keeps the files.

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

`assets/sites.json` is the bundled catalog: 40 sections and 4109 sites, each with name,
url, slug, icon URL, tags, rank and an optional `group` for a subcategory, plus an
`nsfw` flag on the section or on the entry itself. Where the same URL is listed twice,
only the first listing stays.

Two sections come from [tbcpl.net](https://tbcpl.net/): `Movies & Shows` (135 sites)
and `Live TV & Sports` (35), read from the page's own `#tbcpl-sites-data` JSON, with
the site's favicon as the icon.

`AI Tools` (364 sites) is grouped into Chatbot (17), Image generation (19), Image editor
(11), Video generator (11), Video editor (12) and Adult (295); `Search Engines` (23) puts
Google and its Image, News, Translate and Scholar services beside independent engines, so
search does not need a separate browser. `Social Media` (70) keeps the four sites that
were moved from other sections - YouTube, X (Twitter), Reddit and Bilibili - and adds 66
networks and communities, FetLife among them with `nsfw: 1`. The popular networks lead
in that order: Facebook, Instagram, YouTube, TikTok, Messenger, WhatsApp, LinkedIn, X
(Twitter), Discord, Telegram, Threads, Snapchat, Google Meet, Zoom, Reddit, GitHub,
WeChat, LINE, Bilibili, Twitch, Rumble, Kick, Dailymotion, Vimeo and Pinterest, then
Tumblr, Mastodon, Bluesky, Signal, VK, Weibo, Douyin, Clubhouse, BeReal, Meetup,
Nextdoor, Quora, Goodreads, Letterboxd, Strava, SoundCloud, Stack Overflow, 9GAG,
Imgur and FetLife, which carries `nsfw: 1`, followed by Odnoklassniki, QQ, Xiaohongshu,
Kuaishou, Viber, Zalo, MeWe, Gab, Parler, Truth Social, Gettr, Minds, Odysee, Likee,
Triller, Clapper, Lemon8, YikYak, Hacker News, Product Hunt, LiveJournal, Dreamwidth,
Last.fm, Trakt and Flickr. `Cloud Storage` (40) is a new section of its own, opening with
Google Drive, Dropbox, TeraBox, Gofile, OneDrive, iCloud Drive and MEGA. `Download` (137)
leads with Nyaa, then Ext.to, Webtor.io, FileCR, APKVision, LiteAPKs and ModDroid before
the anime trackers; `Movies & Shows` (135) puts MLSBD and UHDMovies in the third row, and
`OnlyFans` (118) opens with GigaFans. The old Imageboards category is simply `Art` now.
Those additions are not NSFW, apart from GigaFans, whose section already asks for 18+.
Every added host was checked against the whole catalog first.

The logo pack was rebuilt for the new rows too: the six Download marks, MLSBD and
UHDMovies, GigaFans, TeraBox and Gofile, Google Flow, the five clean image generators and
TheUncensored.AI. The pack now carries 2,326 marks for the 2,333 site rows outside the
account cards, and every one is unpacked offline. It holds nothing for the 1,776 account
cards: those pictures travel in the separate optional `accounts.zip`, so taking the logo
pack no longer fetches them. The seven hosts that publish no mark - Braflix, VidSrc, iOS
Movies, Flixway, TVWiki, VenueVault and FifStream1 - keep their letter badge. The pack
revision moved to 21 and the account pack to 4, which also removes the sixteen account
pictures from an upgraded logo cache unless the new account pack is already installed.

The Adult group starts from three [theporndude.com](https://theporndude.com/) lists:
`/ai-porn-sites`, `/ai-porn-generator-sites-reviews` and `/ai-sex-chat-sites`. Their
cards carry 505 entries in all; 350 distinct review pages resolve to 289 hosts, three of
which - Candy AI, SpicyChat and DreamGF - were already in AI. The 286 left are added with
their real domain and a Google favicon, and every duplicate host is dropped. The three
lists are marked `nsfw` on the site, not on the section, so AI still shows its 69 clean
entries with the 18+ switch off.

`NSFW Reddit Accounts` (572 sites, `/best-nsfw-reddit-sites`) is the first accounts
section. Its 572 cards are the page's NSFW Reddit entries, nearly all subreddits: each
row keeps its own screenshot from the list as the photo and is drawn as a picture card
rather than a logo. Four cards link through `pdude.link` and were resolved to their
subreddit, and `RedditList` is the one directory in the list. Nothing was added to the
logo pack for it.

`NSFW Twitter Accounts` (1,045 sites, `/twitter-porn-creators-reviews`) is the second
accounts section. Its 1,045 cards are the page's NSFW Twitter entries, mostly x.com
handles and a few still twitter.com: each row keeps its own screenshot from the list as
the photo and is drawn as a picture card rather than a logo. Two cards publish no
screenshot and keep their initial badge, and one handle is listed twice as two reviews,
so both cards stay. Nothing was added to the logo pack for it either.

Eight NSFW sections come from [theporndude.com](https://theporndude.com/): `Porn Tubes`
(176 sites, `/top-porn-tube-sites`), `Asian Tubes` (61, `/top-asian-porn-tube-sites`),
`Live Sex Cams` (72, `/top-sex-cam-sites`), `OnlyFans` (118, `/onlyfans-porn-sites`),
`OnlyFans Accounts` (143, `/free-onlyfans-accounts`), `TikTok Porn` (41,
`/tiktok-porn-sites`), `NSFW Reddit Accounts` (572, `/best-nsfw-reddit-sites`) and
`NSFW Twitter Accounts` (1,045, `/twitter-porn-creators-reviews`). A site
whose host is already in the catalog is dropped, so nothing appears twice. Each entry takes
its real domain from the list's `data-external-link` or, when that is an affiliate link,
from the site's own review page (`span.site_url`). `OnlyFans Accounts` lists the creators
themselves, so each row keeps its own profile URL, read from the affiliate redirect
instead, and its icon is that creator's own photo from the review page's `og:image`; all
143 carry one, in the optional account pack, so none of them needs a letter badge. The eight sections are marked
`nsfw`, so all 2228 sites appear only with the 18+ switch on.

Two game lists, `/best-porn-games` (63) and `/free-sex-games` (100), fold into the existing
Games section rather than a section of their own: every host not already in the catalog is
appended as a site with `"nsfw": 1`, so Games reads 173 with the switch on and its 41 clean
entries with it off.

Regenerate by downloading `/section/<id>` for every section and reading each
`div[data-rank]` item: `a[data-link]` gives the URL, `img.entry-icon` the icon,
`data-filter` the tags, `a[href^="/s/"]` the slug. That page lists every entry, so the
counts match the `(n)` in each section header exactly.

## Build (no Gradle, no AndroidX)

Two builds come out of the same source, and they install side by side:

| | package | label | size | decoder |
|---|---|---|---|---|
| `-AppFlavor lite` (default) | `com.everythingmoe.lite` | EverythingMoe Lite | ~6 MB | Media3, plus the phone's own codecs; WARP VPN; no FFmpeg |
| `-AppFlavor full` | `com.everythingmoe.app` | EverythingMoe | ~37 MB | Media3 + FFmpegKit 8.1.7 + WARP VPN inside the package |

```powershell
# lite -> EverythingMoeLite.apk
./build.ps1

# full -> EverythingMoe.apk (needs the AAR below)
./build.ps1 -AppFlavor full

# one APK per ABI for stores that ask for splits (lite: arm64-v8a + armeabi-v7a)
./build.ps1 -SplitAbi

# also write an Android App Bundle for Google Play (uses bundletool)
./build.ps1 -AppBundle
```

`-SplitAbi` writes `EverythingMoeLite-arm64-v8a.apk` and
`EverythingMoeLite-armeabi-v7a.apk` instead of the universal APK; the full build has
only arm64-v8a native code, so its split list has one entry. `-AppBundle` links a
proto-format module (`aapt2 link --proto-format`), packs the manifest, resources,
dex and native libraries into `base.zip`, and runs `bundletool build-bundle` plus
`validate` to write `EverythingMoeLite.aab` / `EverythingMoe.aab`. bundletool
(1.18.1, pinned hash) is fetched into `tools/` by `fetch-libs.ps1`; the jar is not
committed. Publishing to Google Play needs a Play Console account and upload key,
which this repository does not have (the manifest requests no broad storage permission;
the file screens use Android's Storage Access Framework folder grants).

Strings: screen labels drawn through `Ui.label` now come from `res/values/strings.xml`
(234 texts), and `res/values-bn/strings.xml` holds their Bangla translations plus the
core shortcuts. Menu items, toasts and dialog prompts not drawn through `Ui.label` are
still hardcoded English.

A `smoke` GitHub Actions workflow (`.github/workflows/smoke.yml`) builds the lite APK on
a Windows runner and launches it on an API 34 emulator, failing on a crash log entry.
It is not active until a token with `workflow` scope pushes it.

`build.ps1` does everything: aapt2 compile/link, javac, R8 (shrinker, rules in
`proguard-rules.pro` plus per-flavour manifest keep rules in `build/manifest-rules.pro`;
falls back to d8 when R8 is not installed), classes.dex injection,
stored `lib/arm64-v8a/*.so` entries, zipalign and apksigner. It
rewrites the package name, the app label and the update provider's authority per
flavour into `build/AndroidManifest.xml`, so neither can leak into the other.

Both builds include the app-only Cloudflare WARP VPN and ship the arm64-v8a WireGuard
helper (`libwg-go.so`, taken from `libs/tunnel-1.0.20230706.aar`). The WireGuard Java
sources are in the shared `src/com/wireguard/` tree, patched for Java 8 and compiled by
both flavours, so `WarpVpn` is the same class in lite and full.

The full build needs the FFmpegKit AAR, which is not committed (31 MB):

```
EverythingMoe/ffmpeg-android/ffmpeg-kit-full-8.1.7.aar
```

Its `classes.jar` (FFmpegKit, FFprobeKit, FFmpegSession, ...) is compiled and dexed,
and its `jni/arm64-v8a/*.so` become package entries. Those entries are the point: on
Android 11 and newer the system only loads native code that arrived inside the
installed package. Nothing is downloaded at run time, and nothing is unpacked into the
app's data folder. Lite carries no FFmpeg code or libraries; its only native library is
the WireGuard helper for the WARP VPN.

FFmpegKit's Java classes also need Smart Exception (`smart-exception-common` and
`smart-exception-java`, 0.2.1) in the app; `fetch-libs.ps1` downloads both jars into
`libs/`, and `build.ps1` includes them in the full build only.

`ExoPlayer/build.gradle` is kept as the reference Media3 dependency list for the app
folder. No Gradle build is used: `fetch-libs.ps1` downloads the Media3 and AndroidX
artifacts into `libs/` and `build.ps1` compiles and dexes them directly.

Flavour-specific sources, same class names in both so shared code calls the same names:

- lite: `src/com/everythingmoe/app/lite/Sounds.java`
- full: `src/com/everythingmoe/app/full/Sounds.java`, `Packed.java`, `FFmpegScreen.java`
- shared callback: `src/com/everythingmoe/app/SoundsDecoded.java`

`Sounds` answers the sound question (`BUNDLED`, `restore`, `ask`, `state`, `decode`,
`cancelAll`, `hasExtraTool`, `extraToolTitle`, `extraToolDetail`, `extraToolIntent`).
The lite `Sounds` offers nothing, because there is nothing to load; the full one decodes
a track the phone cannot play (Dolby E-AC-3, AC-3, DTS, TrueHD) with FFmpegKit into a
PCM WAV file and hands it to the player as that film's sound. It happens as the film
opens, and again for whichever track is picked in the sound menu: tapping a track the
phone cannot decode is all it takes, there is no separate decoder row to press first.
A second file heard with the picture never asks for audio focus itself, so the picture
player keeps it and the video does not pause when the sound begins. `FFmpegScreen` is
the window behind the tool manager's FFmpeg row in the full build only. The lite build
has no FFmpeg row, no `FFmpegScreen` class or manifest entry and no FFmpeg native
libraries (it still carries the WireGuard helper for the WARP VPN).

## Identity

- lite package `com.everythingmoe.lite` (label EverythingMoe Lite), full package
  `com.everythingmoe.app` (label EverythingMoe), both version 1.157 (code 159), minSdk 23,
  targetSdk 36. The full APK carries arm64-v8a FFmpeg and WireGuard libraries, so it needs
  a 64-bit ARM phone; the lite APK carries arm64-v8a and armeabi-v7a WireGuard libraries
  and no FFmpeg code, so it installs on both 32-bit and 64-bit ARM phones.
- licence MIT, see [LICENSE](LICENSE)
- signing cert SHA-256 `5ce13e09155acddf222bd92d670a6200bd6a3fbbc757ab8861bba44c911f6433`
- signing keystore is kept outside the repo (`C:\keys\everythingmoe\everythingmoe.jks` in
  this build), alias `everythingmoe`, random password outside the repo; the old committed
  debug keystore is burned and removed. Builds read `EVERYTHINGMOE_KEYSTORE`,
  `EVERYTHINGMOE_STORE_PASS` and `EVERYTHINGMOE_KEY_PASS`.
- `fetch-libs.ps1` and `fetch-native.ps1` check every artifact and `.so` against pinned
  SHA-256 values; `check.ps1` runs those checks and `build.ps1` calls it before every
  build, so the CI workflow runs them too. `.github/workflows/build.yml` (copied at
  `ci/build.yml`) runs on every `v*` tag: it verifies the tag matches `versionName`,
  fetches the pinned libraries and the FFmpegKit AAR from Maven Central, signs both APKs
  with secrets `KEYSTORE_BASE64`, `STORE_PASSWORD` and `KEY_PASSWORD`, checks both
  signatures against the release certificate, copies the four content packs from the
  previous release with the manifest URL changed to the new tag, and creates or updates
  the GitHub release with the two APKs and the four pack files.

## Known limits

- Sites keep their own web UI (that is what makes every feature work); the app is not a
  reimplementation of each site.
- Chrome extensions (.crx) do not run in WebView; blocking and userscripts are native
  reimplementations of what uBlock Origin Lite and Tampermonkey do, not the extensions
  themselves.
- DRM (Widevine L1) streams will not play; `blob:` links inside a page cannot be saved directly, so play the video and use the page's own media URLs or the downloader.
- The bundled downloader scripts are written for desktop layouts, so their own floating
  button can stay hidden on a phone; the page's own download links and `GM_download`
  still work.
- Camera/microphone permissions requested by a page are denied.
- The X reader reads public profile data through FxEmbed; protected accounts and
  individual age-restricted posts still open on X.
- Should everythingmoe.com change its markup, regenerate `assets/sites.json`.
- Google Drive sync needs Google's consent page once and uses this app's private app
  folder. After a reinstall the token is gone, so connect again; the profile Google
  session and the Drive connection are separate consents.
- The lite build has no FFmpeg at all. Sound the phone itself cannot decode (Dolby
  E-AC-3, AC-3, DTS, TrueHD) stays silent; the player names the track in its badge, for
  example `Sound · Dolby E-AC-3 · ✖`. The Cloudflare WARP VPN is in both builds and its
  WireGuard helper is arm64-v8a only, like the rest of the app's native code.
- The full build carries FFmpegKit inside the package and decodes those blocked tracks
  into PCM WAV while the film opens, showing `Sound · Dolby E-AC-3 · decoded`. Switching
  language in the sound menu decodes that track the same way, so a film with several
  tracks needs no other step. It is arm64-v8a only and installs side by side with lite
  because its package name differs.
- FFmpeg's own API (`FFmpegKit`, `FFprobeKit`) ships in the full build and is used for
  that sound decoding.

The Home row uses icon buttons instead of word pills: an `18+` badge, a puzzle for
Extensions, a folder for offline media and a gear for Settings. The puzzle and gear
shapes are from
[Material Icons](https://fonts.google.com/icons) (Apache 2.0).

## License

Apache License 2.0 — see [LICENSE](../LICENSE). Site names, addresses and logos belong to
their sites and to the directories credited above; the blocking lists keep EasyList /
EasyPrivacy (CC BY-SA 3.0).

## Security

Report a vulnerability through the repository Security tab, not a public issue;
[SECURITY.md](../SECURITY.md) lists what to include and what is in scope.