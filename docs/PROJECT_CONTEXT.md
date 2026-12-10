<!--
  Copyright © 2026 Cryndal Software

  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at https://mozilla.org/MPL/2.0/.

  The MPL-2.0 also grants the rights of the GNU GPL, LGPL and AGPL
  licences under its Secondary Licences terms. Distributed as is,
  without warranty of any kind. Cryndal Software, the Cryndal name and
  the Cryndal logo are trademarks of Cryndal Software.
-->

# Cryndal Browser — Project Context

Architecture, build, and maintenance notes. Last reviewed 2026-12-04.

## Snapshot

- Repo: `cryndal-software/cryndal-browser` (public, MPL-2.0; brand assets reserved)
- Current version: **2.0.0** (`versionCode` 100), tag `v2.0.0`, package `com.cryndal.browser`
- Releases: v1.0.1, v1.2, v1.2.1, v1.2.2, v1.2.4, v1.2.5, v1.2.6, v1.3.0, v1.3.1, v1.3.2, v2.0.0 (APK assets)
- Website: <https://cryndal-software.github.io/cryndal-browser/> (GitHub Pages from `docs/`)
- Source size: ~8.7k lines of Java, 21 MB working tree
- Companion: `cryndal-software/skyble-tube` (standalone YouTube downloader)

## Product

A sub-1 MB Android browser that renders through the system WebView instead of
shipping Chromium. Core features:

- No tab limit, session restore, speed dial, history/bookmark suggestions
- Ad/tracker host blocking, no analytics or ad SDKs
- Downloads: direct files plus YouTube 1080p/720p/480p/360p, with parallel
  connections, resume, and on-device MP4 muxing
- Page translation via Google Translate (auto for non-English pages)
- Four themes, Material You palette on Android 12+, page dark mode
- English + Bengali UI, in-app GitHub release updater
- Optional GPL helper app (`plugin/`) using NewPipeExtractor

## Build

No Gradle. `build.sh` runs the plain SDK toolchain:

1. `aapt package` resources + manifest + assets → base APK
2. `javac` all sources (Java 11, `-source 11 -target 11`)
3. D8/R8 dexing (`sdk/r8.jar`, min API 21)
4. `zipalign`
5. `sign.sh` with the release key chain (unless `UNSIGNED=1`)
6. `apksigner verify`

Inputs that are **not in git**: `sdk/android.jar`, `sdk/r8.jar` and the signing
material (all gitignored). Build machine needs JDK 17 + Android build-tools.

Signing uses the single Cryndal key kept outside the repository, pointed at by
`CRYNDAL_SIGNING_DIR` (default `$HOME/Keystores/cryndal`):

| file | role |
| --- | --- |
| `cryndal-release.jks` | the one key for every Cryndal app, alias `cryndal`, RSA 4096, 30 years |
| `KEY-PASSWORD.txt` | store and key password, read by `sign.sh` |

The old Skyble chain (`keystore.jks`, `skyble-release.jks`, `lineage.bin`) is
kept only so old tags can be rebuilt; 2.0.0 onward is signed with Cryndal alone.

Certificate in the chain:

```
current: C=BD, L=Dhaka, O=Cryndal Software, OU=Mobile, CN=Cryndal
         SHA-256 25:91:3C:D0:37:4F:A8:FA:44:22:E3:66:63:98:3C:30:5A:11:BE:FD:E4:C6:39:61:AE:56:14:E1:1C:BD:83:31
```

## Source map

| File | Lines | Role |
| --- | ---: | --- |
| `MainActivity.java` | 4459 | Single activity. Builds the whole shell in code: toolbar, nav bar, tab strip, menus, sheets, dialogs. Owns `WebView` tabs, session save/restore, search suggestions, downloads UI, theme application, update prompts. |
| `Tube.java` | 861 | YouTube resolver: page/player parsing, signature handling, stream selection. |
| `SettingsActivity.java` | 656 | Settings screen (theme, text size, language, images/JS toggles, clearing data, about, update check). |
| `Muxer.java` | 546 | Joins separate video/audio tracks into one MP4 with `MediaMuxer`. |
| `Downloader.java` | 406 | HTTP downloads: 4 connections per file, resume, progress, notification, cancel. |
| `Lang.java` | 321 | Bengali → English string map applied at runtime. |
| `Pot.java` | 272 | Container/format probing for downloadable media. |
| `MediaFinder.java` | — | Detects media/PDF/ZIP/APK links on the current page. |
| `DownloadInbox.java` | — | Signature-protected receiver for helper-app download results. |
| `AdBlock.java` | — | Host matching against `assets/adblock.txt`. |
| `Updater.java` | 161 | Polls `api.github.com/repos/cryndal-software/cryndal-browser/releases/latest`, compares versions, downloads APK. Checks on open and hourly while running. |
| `Backup.java` | 140 | Full backup: all `cryndal_browser` prefs plus the password vault and avatar, encrypted with a passphrase through `Creds.writeWrapped`. |
| `Theme.java` | 134 | Palette, dark/light handling, Material You colors. |
| `Langs.java` | — | Google Translate target-language list for the picker. |
| `BrowserRole.java` | — | Default-browser role request. |
| `ApkProvider.java` | — | FileProvider-style content URI for installing the downloaded update. |
| `Notify.java`, `Favicon.java`, `SwitchStyle.java`, `Trace.java` | — | Notifications, favicons, widget styling, logging. |

Assets: `home.html` (start page), `translate.js` (page translation), `dark.js`
(forced dark pages), `adblock.txt` (host blocklist), `icon.png`.

## Runtime flows

**Startup** — `onCreate` reads prefs (`cryndal_browser`), builds the shell,
restores tabs, applies theme/palette, starts the hourly update check.
**Tabs** — `Tab` objects wrap a `WebView`; session serialized on pause/destroy.
**Translation** — `translate.js` is injected; text goes to
`translate.googleapis.com` without a key; original text is kept for restore.
**YouTube download** — `Tube` resolves streams → `Downloader` fetches video and
audio → `Muxer` joins → file lands in the public Downloads folder; `DownloadInbox`
also accepts results from the standalone `skyble-tube` app and `plugin/`.
**Update** — `Updater` compares tag to installed `versionName`, shows a prompt,
downloads the APK, and hands it to the installer through `ApkProvider`.

## Releases and website

- Tags are `v<version>`; each release carries `CryndalBrowser-<version>.apk`.
- The updater picks the first `.apk` asset of `releases/latest`.
- `docs/` is the static site (banner, screenshots, sitemap, OG image). The
  version shown on the site must be bumped with every release.
- `fdroid/com.cryndal.browser.yml` is a draft for fdroiddata and still says 1.0.1.

## Roadmap (from README)

- Built-in video player
- Stronger ad filtering with a maintained filter list

## State / open items

- [x] Recover the original `keystore.jks` (update compatibility).
- [x] Move release builds to a two-key chain with a rotation lineage.
- [ ] Keep `sdk/android.jar` + `sdk/r8.jar` available on the new machine.
- [ ] F-Droid metadata is stale (1.0.1/versionCode 6).
- [ ] `Updater` User-Agent string still says `BanglaBrowser/`.
- [ ] Decide the next feature from the roadmap (video player vs. filter list).

## Related projects

- `cryndal-software/skyble-tube` — standalone YouTube downloader, companion app.
- `Mamun015/bangla-browser` — earlier Bengali browser (~175 KB), shares the
  translation/UI approach.
- `Mamun015/mamun015-cloudstream-bdix`, `Mamun015/Mamun015-Zangetsu`,
  `Mamun015/cs-repos`, `Mamun015/Zangetsu-Site` — Cloudstream/BDIX work.
