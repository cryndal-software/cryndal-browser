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

# Cryndal Browser · AI Browser

An Android browser with an AI assistant built into the tab bar, a media detector that finds every video and photo on a page, ad and tracker blocking, a YouTube downloader and its own video player. Free, no ads, no account, no tracking. 2.9 MB, Android 5.0 and up, MPL-2.0.

Version 3.0 (build 301) · [download](https://github.com/cryndal-software/cryndal-browser/releases/tag/v3.0) · [website](https://cryndal.xyz/browser)

```
CryndalBrowser-3.0.apk   3,035,964 bytes   2.9 MB
SHA-256  1318aa304f0da6b6a07983d54ae64acd7647a4fb2abb14ac349d3295633ef112
```

## Screenshots

<table>
  <tr>
    <td align="center"><a href="docs/shots/1.jpg"><img src="docs/shots/1.jpg" width="200" height="444" alt="Start page with AI search, search engines, quick links and recent visits"></a><br><sub>Start page</sub></td>
    <td align="center"><a href="docs/shots/2.jpg"><img src="docs/shots/2.jpg" width="200" height="444" alt="Tab grid with live preview cards, a filter box and close all"></a><br><sub>Tab grid</sub></td>
    <td align="center"><a href="docs/shots/3.jpg"><img src="docs/shots/3.jpg" width="200" height="444" alt="Menu with AI, night mode, bookmarks, history, downloads and settings"></a><br><sub>Menu</sub></td>
  </tr>
  <tr>
    <td align="center"><a href="docs/shots/4.jpg"><img src="docs/shots/4.jpg" width="200" height="444" alt="Browser tools: auto-scroll, eye-care, reader mode, screenshot, print"></a><br><sub>Browser tools</sub></td>
    <td align="center"><a href="docs/shots/5.jpg"><img src="docs/shots/5.jpg" width="200" height="444" alt="Site panel with ad blocking counter and per-site switches"></a><br><sub>Site panel</sub></td>
    <td align="center"><a href="docs/shots/6.jpg"><img src="docs/shots/6.jpg" width="200" height="444" alt="AI assistant answering about the page being read"></a><br><sub>AI assistant</sub></td>
  </tr>
  <tr>
    <td align="center"><a href="docs/shots/7.jpg"><img src="docs/shots/7.jpg" width="200" height="444" alt="AI setup: 72 providers, your own API key, model and thinking level"></a><br><sub>AI setup</sub></td>
    <td align="center"><a href="docs/shots/8.jpg"><img src="docs/shots/8.jpg" width="200" height="444" alt="Media detector listing videos, audio and photos on a page"></a><br><sub>Website media</sub></td>
    <td align="center"><a href="docs/shots/9.jpg"><img src="docs/shots/9.jpg" width="200" height="444" alt="Video download dialog with 1080p, 720p, 480p and 360p"></a><br><sub>Video download</sub></td>
  </tr>
  <tr>
    <td align="center"><a href="docs/shots/10.jpg"><img src="docs/shots/10.jpg" width="200" height="444" alt="About screen with version, update check and source code"></a><br><sub>About</sub></td>
    <td></td>
    <td></td>
  </tr>
</table>

## What is in it

### AI assistant

- Sits in the browser, one tap away from any page.
- 72 providers, including OpenAI, Anthropic, Google Gemini, OpenRouter, Groq, DeepSeek and their compatible gateways. You paste your own API key, the app never ships one for you.
- Model picker and a thinking level for providers that support it.
- Send the page you are reading as context, then ask for a summary, the key points, a simpler explanation or a translation.
- Attach photos and files to a message.
- Prompt chips for the usual jobs, plus chat history and multiple chats.
- AI search box on the start page, so a question can go straight to the assistant instead of a search engine.

### Browsing

- Unlimited tabs, no cap. The tab grid shows a live preview of every tab, filters by title, closes all in one go and reopens the last closed tab.
- Private tabs that keep no history and no cookies.
- Bookmarks, history, saved pages for offline reading, and quick links on the start page (add, remove and rearrange).
- Search suggestions while typing, and search engines to pick from: Google AI, Google, DuckDuckGo, Startpage and more.
- Desktop site mode, find in page, page source, copy link, share, add to home screen.
- Reader mode with dark, light and sepia themes and sans or serif text.
- Automatic page translation with a target language, plus a manual translate action.
- Forced dark pages, eye-care filter, text size, full screen, orientation lock, auto-scroll.

### Media and downloads

- Media detector for the open page: every video, audio file and photo it finds, with play and download buttons. M3U8 and DASH manifests included.
- YouTube up to 1080p as a single MP4. Pick 1080p, 720p, 480p or 360p and the dialog shows the size before anything starts.
- Separate video and audio streams are muxed into one file on the phone.
- Files from other sites: MP4, WebM, MKV, MP3, M4A, AAC, OGG, WAV, plus PDF, ZIP and APK links in the same list.
- Background downloads through a foreground service, so a download keeps going after you leave the app.
- Choose the downloader: the built-in one or another manager on the phone (ADM and similar).
- Built-in player (Media3 ExoPlayer) for MP4, WebM, MKV, MOV, HLS and DASH, with swipe gestures for brightness, volume and seeking, fit, fill and stretch, 0.5x to 2x speed, audio track choice, mute and hardware or software decoding.
- Play in player straight from a page, or hand a video link to Cryndal Tube.

### Privacy and security

- 4,200 host rules block ads and trackers before the request leaves the phone, with a counter that shows how many were blocked on the page and in the session.
- Per-site switches for JavaScript, images, ad blocking and desktop site. Clear cookies, clear site data, or mark an element as an ad.
- HTTPS lock and site panel explain what the connection is.
- Password vault behind the phone lock (PIN, pattern, password or fingerprint), stored encrypted with a key in the Android Keystore.
- Password saving and one-tap autofill on real login forms only, never in private tabs.
- Full encrypted backup with your own passphrase: settings, bookmarks, history, quick links, profile name and photo, and passwords in one file. Restore brings it all back and reopens the app.
- Profile with a name and photo, so more than one person can keep their own bookmarks and passwords.

### Tools and look

- Read aloud, QR scanner, network log, resource sniffer, user-agent switch.
- Page screenshot, print or export as PDF, extract all links from a page.
- Customisable menu and bottom bar.
- Material You theming on Android 12 and up, four theme modes, the phone's highest refresh rate, English and Bengali interface.
- In-app update check against GitHub releases, and a network check screen.

## Requirements

- Android 5.0 (API 21) or newer.
- About 2.9 MB of free space plus room for downloads.
- No Google account, no sign-up, no tracking. The AI assistant only works if you add your own API key.

## Build from source

The app is a Gradle project, built with JDK 21 and Android SDK 36.

```sh
./gradlew assembleDebug      # debug APK, signs with debug.keystore
./gradlew assembleRelease    # release APK, needs a signing key
```

The release build reads the signing key from the environment, or from a `keystore.properties` file at the project root when you build locally:

```
CRYNDAL_STORE_FILE, CRYNDAL_STORE_PASSWORD, CRYNDAL_KEY_ALIAS, CRYNDAL_KEY_PASSWORD
```

`.github/workflows/build.yml` builds, signs and verifies the release APK on every push to `main` and uploads it with its SHA-256. The key itself is a repository secret and is not in this repo.

## Layout

```
app/src/main/java/com/cryndal/browser/   Kotlin sources
  ai/       assistant providers and chat
  core/     prefs, ad blocking, favicons, language, QR
  media/    downloads, muxer, media finder, player glue
  security/ password vault, autofill, backup, lock
  ui/       Compose screens, browser view model, player activity
app/src/main/assets/                     start page, scripts, ad block list
plugin/                                  Cryndal Tube helper app (separate, GPL)
docs/                                    old Pages redirect and screenshots
fastlane/                                store metadata
```

## License

MPL-2.0. Every source file carries the copyright line and the licence notice. Cryndal Software, the Cryndal name and the Cryndal logo are trademarks of Cryndal Software.
