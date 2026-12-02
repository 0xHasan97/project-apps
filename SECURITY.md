# Security Policy

## Supported versions

Only the newest [release](https://github.com/0xHasan97/project-apps/releases/latest) is
supported. Each release ships the source it was built from, so a fix always arrives as a new
version with a new APK and, when logos change, a new `logos.zip`.

## Reporting a vulnerability

Please use the repository **Security** tab: *Report a vulnerability* opens a private advisory
thread that only the maintainer can read. Do not open a public issue for a security problem.

Include, as far as you can:

- the app version (Settings shows `versionName / versionCode`) and the Android version,
- what the problem is and what it lets an attacker do,
- the exact steps or the file that triggers it, and
- whether it needs a hostile site, a malicious download, or only a local device.

You get an acknowledgement within a few days; the fix and a new release follow when the report
holds up. Reports are credited in the release notes unless you ask otherwise.

## Scope

In scope: the APK and its source in this repository, the in-app updater, the `logos.zip` pack
and the blocking / userscript engines.

The app has no server, no account and no telemetry: settings, history and downloads stay on the
device. The APK is signed with a debug-style key committed to this repository so that updates
install over each other; it is not a Play Store key and it must not be used to sign anything
else. Third-party sites opened in the app are outside this repository, and the app already
blocks ads, trackers and scripts; report a site that breaks out of that sandbox rather than the
site itself.

Never paste tokens, cookies or personal data into an issue, a pull request or a screenshot.