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

<div align="center">
  <a href="https://cryndal.xyz/browser">
    <img src="docs/banner.png" alt="Cryndal Browser — A fast, light web browser for Android" width="100%" />
  </a>

  <br />
  <br />

  <h1>Cryndal Browser</h1>
  <p>
    <strong>A fast, privacy-first, open-source Android browser rebuilt in Kotlin &amp; Jetpack Compose.</strong>
    <br />
    Powerful ad blocker · Zero telemetry · Built-in Media3 1.7.1 player with PiP, 10-bit video &amp; 5.1 audio · Smart media downloader · Cryndal Watch page monitor · Encrypted password vault · BYOK AI assistant
  </p>

  <p>
    <a href="https://github.com/cryndal-software/cryndal-browser/releases">
      <img src="https://img.shields.io/badge/Version-3.4.0-0B57D0?style=flat-square" alt="Version 3.4.0" />
    </a>
    <a href="https://github.com/cryndal-software/cryndal-browser/actions/workflows/build.yml">
      <img src="https://img.shields.io/github/actions/workflow/status/cryndal-software/cryndal-browser/build.yml?branch=main&style=flat-square&label=Build" alt="Build Status" />
    </a>
    <a href="LICENSE">
      <img src="https://img.shields.io/badge/License-MPL--2.0-orange?style=flat-square" alt="License: MPL-2.0" />
    </a>
    <a href="TRADEMARK.md">
      <img src="https://img.shields.io/badge/Brand%20Policy-TRADEMARK.md-5f6368?style=flat-square" alt="Trademark Policy" />
    </a>
    <img src="https://img.shields.io/badge/Android-5.0%2B%20(API%2021--36)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 5.0+ (API 21-36)" />
    <img src="https://img.shields.io/badge/Kotlin-2.2%20%7C%20Compose%20M3-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin and Jetpack Compose" />
  </p>

  <p>
    <a href="https://cryndal.xyz/browser">Website</a>
    ·
    <a href="https://github.com/cryndal-software/cryndal-browser/releases/latest">Latest Releases</a>
    ·
    <a href="DEVELOPMENT.md">Developer Guide</a>
    ·
    <a href="CONTRIBUTING.md">Contributing</a>
    ·
    <a href="SECURITY.md">Security</a>
  </p>
</div>

---

> [!TIP]
> **Cryndal Browser v3.4.0 (`versionCode 340`) is here.** It adds a **customizable bottom bar** (pick 2–8 buttons, reorder them, or move navigation to a compact top bar), a **website notifications manager** with allow/block lists and per-site controls, and a redesigned **multi-account autofill bar** backed by exact-origin credential matching. The media picker gains a **full-screen photo gallery** and an **inline audio player**, downloads handle blob URLs and RFC 5987 filenames, YouTube resolution falls back across multiple clients, and the address bar suggests recent URLs and matches bookmarks and history across every word. The tab switcher now shows redesigned Chrome-style compact tab cards.

---

## Overview

**Cryndal Browser** is a lightweight, open-source web browser for Android built around the device's **Android System WebView** rather than bundling a second copy of Chromium. This keeps the app compact, responsive, and memory-efficient while delivering desktop-class browsing tools, a powerful ad blocker, media playback, and downloads in one clean Material 3 interface.

The built-in ad blocker goes beyond host lists: subscribe to EasyList, EasyPrivacy, Peter Lowe's list, Fanboy's Annoyance & Popup List or any list by URL, write your own ABP / EasyList rules, hide empty ad boxes, stop popups, popunders and tap redirects, and allow sites you trust. The redesigned video player adds picture-in-picture, rotation modes, a quality picker with HLS/DASH master playlist selection, codec info and external player handoff, and native FFmpeg decoders play 10-bit video, 5.1 surround audio, any audio format and higher-quality media formats. **Cryndal Watch** monitors pages for changes with snapshots, diffs, robots.txt-aware background checks and optional AI summaries, the notifications manager keeps site alerts under control, the navigation bar adapts to your workflow, and autofill matches logins to their exact origin.

There are **no ads, no analytics SDKs, no account requirements, and no hidden tracking**.

---

## Screenshots

| | | | | |
|---|---|---|---|---|
| <img src="docs/shots/1.jpg" width="150" alt="Start page with search and URL bar, AI Search box, search engine chips, quick links and bottom navigation bar"><br>Start page | <img src="docs/shots/2.jpg" width="150" alt="Tab switcher with compact Chrome-style tab cards, live page previews, Close all, Incognito and New tab"><br>Tab cards | <img src="docs/shots/3.jpg" width="150" alt="Browser menu bottom sheet with AI assistant, Cryndal Watch, bookmarks, history, downloads, extensions and settings"><br>Menu | <img src="docs/shots/4.jpg" width="150" alt="Extensions and userscripts screen with add-on categories and switches"><br>Extensions &amp; addons | <img src="docs/shots/5.jpg" width="150" alt="Browser tools reading list: auto-scroll, eye-care filter, reader mode, play in player, page screenshot and print"><br>Browser tools |
| <img src="docs/shots/6.jpg" width="150" alt="Browser tools links and sharing list: extract all links, copy clean URL, page QR code, page stats, text selection and jump to top"><br>Tools: links &amp; sharing | <img src="docs/shots/7.jpg" width="150" alt="Site panel with encrypted connection, blocked ads and trackers, site switches and actions"><br>Site panel | <img src="docs/shots/8.jpg" width="150" alt="Website media sheet with Video, Photos and Audio tabs and play and download buttons"><br>Website media | <img src="docs/shots/9.jpg" width="150" alt="AI assistant answering a prompt with model picker, thinking level, page context and prompt chips"><br>AI assistant | <img src="docs/shots/10.jpg" width="150" alt="Block ads and trackers screen with protection status, rule counters, popup policy and filter lists"><br>Ad blocker |
| <img src="docs/shots/11.jpg" width="150" alt="Cryndal Watch page monitoring screen with active, changed and ready counters and section picker"><br>Cryndal Watch | <img src="docs/shots/12.jpg" width="150" alt="Profile screen with photo, name, saved passwords, back up everything and restore backup"><br>Profile &amp; backup | <img src="docs/shots/13.jpg" width="150" alt="Settings About app section with Cryndal Browser v3.4.0, update checks, website and source code"><br>Settings &amp; About | | |

---

## Key Features

### Powerful Ad Blocker
- **Filter lists that stay fresh**: subscribe to **EasyList**, **EasyPrivacy**, **Peter Lowe's Ad & Tracking List** and **Fanboy's Annoyance & Popup List**, or add any filter list by URL. Update every list in one tap, or let enabled lists refresh once a day on Wi-Fi.
- **My filters and your own rules**: write ABP / EasyList rules such as `||ads.example.com^`, `/banner/*` or `example.com##.ad`, with import and export. Rules created with **Mark as Ad** are saved to My filters automatically.
- **Cosmetic filtering and safe scriptlets**: hide empty ad containers and overlays as the page loads, and stop cross-origin iframe `window.open` and popunders.
- **Popup and redirect protection**: choose a popup policy (**block**, **ask first** or **allow**), catch scripted popups and popunders that open without a tap, and guard against unexpected redirects after taps. A blocked page explains the reason in a banner.
- **Per-site control and live counters**: Block settings has a master switch and live blocked, rule, popup and redirect counters. The site panel shows blocked, popup and redirect counts, opens Block settings, and lets you allow ads or redirects on a single site. Manage an allowlist from Block settings.

### Userscripts, Extensions & Addons
- **Userscripts on a phone**: open a `.user.js` from Tampermonkey, GreasyFork or any link that ends in `.user.js` and the browser offers to install it. The script runs only on the sites it matches, at `document-start`, `document-end` or `document-idle`, with `GM_getValue`, `GM_setValue`, `GM_addStyle`, `GM_info` and `unsafeWindow` provided.
- **Extension `.zip` import**: pick a `.zip` with a `manifest.json` and `content_scripts` — the same package a desktop browser loads — and its page scripts and CSS run on the matching sites. An add-on that needs a background page or native browser APIs is refused with a message instead of failing silently, because Android WebView has no extension runtime.
- **Ten addons built in, nothing to install**: cookie banner auto-reject, YouTube ad and sponsor skip, return YouTube dislike, tracking and redirect cleaner, unlock copy/select/paste, app promo and overlay remover, YouTube background play and 4x speed, GitHub and code enhancer, AMOLED pure black booster, comfortable reading typography.
- **One switch per script**: the Addons screen lists every userscript and built-in addon with its own toggle and a category filter. Nothing runs while JavaScript is off, and each script only gets the page it matches.

### Browsing & Interface
- **Startup Page**: choose what opens on launch — **Continue where you left off** (reopen the last tabs and website, with an option to jump straight to the last website), **Open Home page**, or **Open a specific page** with a validated address.
- **Browser Engine / WebView**: switch between the built-in **Cryndal WebView** (ad blocking, extensions and userscripts all work) and **Chrome Custom Tab** (pages open in Chrome, without those features), see which Android System WebView the phone uses, and open the Android WebView picker from Settings.
- **Modern Material 3 UI**: Built with Jetpack Compose, supporting Light, Dark, System, and **Material You** dynamic theming (Android 12+), theme presets such as Pure White, AMOLED and colored palettes, plus forced dark mode for web pages.
- **Chrome-Style Adaptive Navigation**: Sleek 56dp omnibox top bar with configurable auto-hiding top/bottom bars, orientation lock, text zoom (`85%`–`130%`), and full-screen browsing.
- **Customizable Bottom Bar**: Open Settings → **Customize bottom bar** to pick 2–8 buttons, move them up or down, or add, remove and search buttons from Back, Forward, New Tab, Home, Tabs and Menu plus any menu action as a direct button. Reset returns to the default layout. A permanent hide option moves Home, Tabs and Menu into a compact top bar with the download button and live badges.
- **Chrome-Style Tab Cards**: The tab switcher shows compact tab cards with a 30dp header, globe or private badge, framed page preview, a 48dp close target and live preview updates.
- **Unlimited Tabs & Session Restore**: Visual tab grid with live page previews that are saved to storage, hold-to-reorder, swipe to close, tab filter, close-all, incognito/private tabs, persistent session restore, and instant reopen for closed tabs.
- **Smart Address Bar Search**: A focused empty address bar shows recent visited URLs. Suggestions match across bookmarks and history using tokenized multi-word matching, show clean URLs without the scheme or `www.`, rank local matches from a 500-entry history before up to 8 remote suggestions, and only appear while the address field is focused.
- **Custom User-Agent & Data Saver**: Switch between Android Mobile, Desktop Chrome, Tablet, iPhone Safari, or custom User-Agent strings, plus quick toggles for JavaScript and image loading.
- **20 Languages**: English, Bengali, Vietnamese, Indonesian, Hindi, Urdu, Chinese, Arabic, Spanish, Portuguese, Russian, French, Turkish, Japanese, Korean, German, Thai, Malay, Filipino and Italian, with right-to-left layout for Urdu and Arabic, plus one-tap page translation.
- **Customizable 3-Page Menu**: Reorder or toggle menu actions to fit your daily workflow.
- **JavaScript Dialogs & Permissions**: `alert`, `confirm`, `prompt` and the leave-page warning show as native dialogs, site permission requests are answered in-app, and `data:` URL downloads are saved.

### Media Player & Smart Downloads
- **Built-in Media3 1.7.1 ExoPlayer**: Plays `MP4`, `WebM`, `MKV`, `MOV`, `MP3`, `M4A`, `HLS (.m3u8)`, and `DASH (.mpd)` streams with gesture controls (brightness, volume, seek), aspect ratio modes (`Fit`, `Fill`, `Stretch`), `0.5x`–`2.0x` playback speed, audio track switching, subtitles, loop and screen lock. Native FFmpeg decoders from **nextlib media3ext 1.7.1-0.9.0** extend playback to **10-bit video**, **5.1 surround audio**, any audio format and higher-quality media formats.
- **Picture-in-Picture, Rotation & Quality Picker**: Picture-in-picture on Android 8.0+, rotation modes (auto sensor, landscape, portrait), and a video quality menu with Auto (High), Highest or a specific resolution that picks the right HLS/DASH master playlist and remembers your choice.
- **Decoder & Stream Info**: Choose Auto, HW, SW or legacy decoder with automatic hardware-to-software fallback, see resolution, video/audio codec and stream format, open the stream in an external player (VLC/MX) or the browser, and get clear messages for 403/401 blocks, expired links, network errors and unsupported codecs.
- **Categorized Website Media Sniffer**: Scans webpages (including DOM elements, lazy attributes, posters, iframes, and cross-origin network/resource streams), finds the best HLS/DASH master playlist, ranks video quality variants, stops listing the same stream twice, and organizes detected media into **Videos**, **Photos** (with live grid previews), **Audio**, and **Files** tabs. The first non-empty tab opens automatically, and audio MIME types such as `.aac`, `.ogg`, `.opus`, `.wav`, `.flac` and `.weba` are recognized.
- **Photo Gallery & Inline Audio Player**: Tap any detected photo for a full-screen viewer with swipe between photos, pinch and double-tap zoom, zoom reset, download and a clear load-error state. Audio files play inline with play/pause, previous/next track, a seek bar, download, a full player and close controls.
- **Multi-Connection Downloader**: Built-in parallel HTTP downloader with pause/resume, progress notifications, and optional handoff to external download managers (such as ADM or 1DM). Blob URLs are saved through a cached object-URL hook with a fetch fallback, `data:` downloads ask for confirmation before starting, MIME types are normalized for MediaStore, RFC 5987 `filename*` headers and charset headers are parsed, and download completion broadcasts are protected by a signature-level permission.
- **YouTube via Cryndal Tube**: The YouTube download button opens the video in **Cryndal Tube**, which resolves streams up to 4K and 320KBPS Audio. Stream resolution falls back across multiple clients (Android, VR, iOS, web embed, TV embed, testsuite and mobile web) with verification and format ranking. If the Tube app is not installed, the browser downloads its latest release from GitHub, checks the APK and offers to install it, with a progress bar, retry and cancel.

### Cryndal Watch & Site Notifications
- **Cryndal Watch page monitor**: Save a public page URL with a label and an interval from every 15 minutes to every 24 hours, and optionally enter a CSS selector or pick a section straight from the open page with a live preview. Each check keeps a snapshot and shows a before/after diff; ignore number-only noise, respect `robots.txt`, `Crawl-delay`, `Retry-After` and per-host cooldowns, use HTTP cache headers, and choose to check only on unmetered networks. WorkManager runs checks in the background and changes trigger a notification that opens the page; an optional AI summary describes what changed.
- **Website notifications manager**: Sites request notification permission with an **Allow / Block** prompt. A dedicated **Website notifications** screen lists allowed and blocked sites with search, lets you add a site as allow or block, change or reset each site, reset all sites, choose the default behavior (ask per site or block all), test notifications, and see OS permission status with shortcuts to system settings. A per-site switch also lives in the site panel, and the optional background keep-alive runs while granted tabs are open with a persistent status notification. Message notifications support silent, tag, re-notify and high-priority options; iframes, ServiceWorker and `navigator.permissions` are compatible, granted non-incognito tabs stay active for alerts while incognito tabs are never kept alive, and duplicate download toasts are gone.

### Privacy, Security & Developer Tools
- **Site Panel**: Shows the encrypted connection, blocked, popup and redirect counts, per-site switches to allow ads or redirects, JavaScript, images and desktop site toggles, reader mode, view source, save offline, clear site cookies and a shortcut to Block settings.
- **Inspector Tools**: Live **Network Log** (showing allowed vs. blocked requests) and **Resource Sniffer** for inspecting page assets.
- **SSL Certificate Warnings**: Alerts you before loading sites with untrusted or invalid certificates.
- **Hardened Web Bridges & Network Policy**: JavaScript bridges validate a fresh random token per tab and page-facing bridges are blocked in incognito where appropriate. App-owned update, translation and AI endpoints require HTTPS with system CAs, while normal browsing keeps cleartext HTTP and user-installed certificates such as AdGuard. Userscript and extension HTTP requests go through a pinned, DNS-rebinding-safe client that resolves DNS once, rejects private, loopback and reserved addresses and verifies TLS and hostnames without automatic redirects.
- **Encrypted Password Vault & Multi-Account Autofill**: Credentials are encrypted locally using the **Android Keystore**, protected behind **Biometric / Device Lock** authentication, with passphrase-encrypted full backups. Autofill shows a floating bar and account picker sheet with avatars or monograms, account search for four or more accounts, one-tap fill for username and password or each field alone, copy username or password, show/hide password, a Manage passwords shortcut, an update-existing-password prompt and an editable username in the save dialog. Credentials match by exact origin (scheme, host and port), blocking scheme downgrade, subdomain and port mismatches; legacy entries are limited to HTTPS port 443, Chrome CSV imports and backup/restore preserve distinct origins, login-field detection ignores search, newsletter, OTP and checkout fields, and Android 6+ Keystore guards, URL validation and confirm-lock fallback are tightened.
- **Keystore-Encrypted AI Keys & Hardened Backups**: Custom AI provider keys are stored with Android Keystore-backed encryption instead of plain preferences. System backup rules exclude sensitive preferences, app WebView data and databases, fewer components are exported, and the download inbox requires a signature-level permission.
- **Full Encrypted Backup**: One AES-256-GCM backup file, with each part chosen by you: settings, profile, passwords, bookmarks, history, tabs and site logins. Open it on a new phone to restore.
- **One-Tap Data Clear**: Wipe history, cookies, cache, and site data directly from Settings.
- **Guarded Startup & Crash Reports**: WorkManager initializes lazily instead of during startup, startup paths are guarded, and unexpected crashes are written to `Download/CryndalBrowser/Cryndal-Browser-crash.txt` with an internal copy.

### Productivity & BYOK AI Assistant
- **Bring-Your-Own-Key (BYOK) AI Assistant**: Connect your own API keys (stored locally on your device) across **72 supported providers** — including **OpenAI, Anthropic Claude, OpenRouter, DeepSeek, Groq, Mistral, xAI Grok, Perplexity, GitHub Models, Hugging Face, Cloudflare AI**, and custom OpenAI-compatible or local endpoints — with configurable thinking levels, page-context Q&A, prompt chips, start-page AI search, and file/image attachments.
- **Reading & Utility Toolkit**: Distraction-free **Reader Mode**, **Read Aloud** (Text-to-Speech), **Save Offline Pages**, **View Source**, **Find in Page**, **Page Stats**, **Page Screenshot**, **Extract Links**, **Eye-Care Filter**, **Auto-Scroll**, **Print / Save as PDF**, and **ZXing QR Scanner & Page QR Generator**.
- **In-App Update Checker**: Checks official GitHub Releases for newer APKs with verification before installation.

---

## Tech Stack & Architecture

| Layer | Technology |
| --- | --- |
| **Language** | Kotlin `2.2.21` |
| **UI Framework** | Jetpack Compose + Material Design 3 (`Compose BOM 2025.05.00`) |
| **Navigation** | Navigation Compose (`2.9.0`) with type-safe `@Serializable` routes |
| **Web Engine** | Android System WebView (hardware-accelerated, custom inset & client handling) |
| **Media Playback** | AndroidX Media3 (`ExoPlayer`, `HLS`, `DASH`, `1.7.1`) |
| **Media Extensions** | nextlib media3ext (`1.7.1-0.9.0`) native FFmpeg decoders: 10-bit video, 5.1 surround audio, more formats |
| **Background Work** | AndroidX WorkManager (`2.10.1`) for Cryndal Watch checks |
| **Security** | Android Keystore AES encryption + AndroidX Biometric (`1.1.0`) |
| **QR & Utilities** | ZXing Core (`3.5.3`), Kotlin Serialization (`1.8.1`), Coroutines / `StateFlow` |
| **Build System** | Gradle `9.9.3` (Kotlin DSL) · AGP `9.1.1` · Min SDK `21` · Target/Compile SDK `36` |

### Package Layout (`app/src/main/java/com/cryndal/browser/`)

- `ai/` — Multi-provider BYOK AI client, prompt context, and attachment handling (`AiAssistant.kt`)
- `core/` — Ad blocker, localization (`Lang.kt`, `Langs.kt`), preferences, favicon & QR helpers, APK `FileProvider`, display refresh rate
- `media/` — Media scanner (`MediaFinder.kt`), multi-threaded `Downloader.kt`, `DownloadService.kt`, `DownloadInbox.kt`, `WebNotificationService.kt`, YouTube resolver (`Tube.kt`), MP4 `Muxer.kt`, external downloaders, and GitHub `Updater.kt`
- `security/` — Keystore credential vault (`Creds.kt`), `Autofill.kt`, biometric `Lock.kt`, encrypted `Backup.kt`, `AiKeyStore.kt`, `PinnedHttpClient.kt`, `SystemTls.kt` and `WebSecurity.kt`
- `watch/` — Cryndal Watch engine, `WatchWorker.kt`, `WatchScheduler.kt`, `WatchStore.kt`, `WatchDiffEngine.kt`, `WatchHtmlExtractor.kt`, `WatchRobotsPolicy.kt` and `WatchAiSummarizer.kt`
- `ui/` — Compose screens & ViewModel (`browser/`, `settings/`, `profile/`, `passwords/`, `player/`, `watch/`, `theme/`), plus `CrashReporter.kt` at the root package

---

## Download & Installation

1. Visit the [**Releases**](https://github.com/cryndal-software/cryndal-browser/releases) page or [**cryndal.xyz/browser**](https://cryndal.xyz/browser).
2. Download the latest `CryndalBrowser-*.apk` asset.
3. Open the APK on your Android 5.0+ device and allow installation from your file manager or browser when prompted.

> [!IMPORTANT]
> Official releases are signed exclusively with the Cryndal Software release key. Never install modified APKs claiming to be Cryndal Browser from unverified third-party sources.

---

## Building from Source

### Prerequisites
- **JDK 17 or JDK 21** (CI runs on Temurin JDK 21)
- **Android SDK** with `platforms;android-36` and `build-tools;36.0.0`
- **Gradle 9.9.3** (or use the included Gradle wrapper `./gradlew`)

### Debug Build

```bash
git clone https://github.com/cryndal-software/cryndal-browser.git
cd cryndal-browser
./gradlew assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

### Release Build & CI

Release APKs enable R8 minification and resource shrinking (`isMinifyEnabled = true`, `isShrinkResources = true`). Signing configuration is read from environment variables or a gitignored `keystore.properties` file:

| Variable | Property Key | Description |
| --- | --- | --- |
| `CRYNDAL_STORE_FILE` | `storeFile` | Path to your `.jks` / keystore file |
| `CRYNDAL_STORE_PASSWORD` | `storePassword` | Keystore password |
| `CRYNDAL_KEY_ALIAS` | `keyAlias` | Signing key alias |
| `CRYNDAL_KEY_PASSWORD` | `keyPassword` | Key password |

```bash
./gradlew assembleRelease
```

Automated release builds also run on every push to `main` via [`.github/workflows/build.yml`](.github/workflows/build.yml), verifying `aapt2` metadata, `apksigner` certificates, and `SHA256SUMS.txt`. See [`DEVELOPMENT.md`](DEVELOPMENT.md) for detailed architecture and release notes.

---

## Repository Structure

```text
cryndal-browser/
├── app/                     # Main Android application (Kotlin, Compose, Material 3)
├── plugin/                  # Optional GPL-3.0-or-later YouTube helper plugin (NewPipeExtractor)
├── docs/                    # GitHub Pages site, banner, and architectural context
├── fastlane/                # Store metadata, changelogs, and descriptions
├── fdroid/                  # F-Droid build recipe metadata
├── tools/                   # Source maintenance utilities (license header helper)
├── .github/                 # CI workflows, issue templates, and PR template
├── CONTRIBUTING.md          # Contribution & fork guidelines
├── DEVELOPMENT.md           # Build, architecture, and release guide
├── SECURITY.md              # Security & vulnerability disclosure policy
├── LICENSE                  # Mozilla Public License 2.0 (MPL-2.0)
├── NOTICE                   # Copyright, license attribution, and third-party notices
└── TRADEMARK.md             # Cryndal Software brand & artwork policy
```

---

## Contributing & Community

Contributions, bug reports, and translations are welcome! Before opening a pull request:

1. Read [`CONTRIBUTING.md`](CONTRIBUTING.md).
2. Ensure every new or modified file includes the MPL-2.0 copyright header (`Copyright © 2026 Cryndal Software`).
3. Verify the project compiles cleanly with `./gradlew assembleDebug`.
4. Never commit keystores, `keystore.properties`, or personal API keys.

For security vulnerabilities, please follow [`SECURITY.md`](SECURITY.md) instead of opening a public issue.

---

## License, Copyright & Brand Policy

- **Main Application (`app/`)**: Licensed under the [**Mozilla Public License 2.0 (MPL-2.0)**](LICENSE). Under Section 3.3, the code is also compatible with Secondary Licenses (GPL, LGPL, AGPL).
- **Optional Helper Plugin (`plugin/`)**: Licensed separately under [**GPL-3.0-or-later**](plugin/LICENSE) because it bundles NewPipeExtractor; see [`plugin/README.md`](plugin/README.md) and [`plugin/NOTICE`](plugin/NOTICE).
- **Copyright & Attribution**: See [`NOTICE`](NOTICE) for copyright ownership and third-party open-source notices.
- **Trademarks & Brand Assets**: The **Cryndal** and **Cryndal Browser** names, logos, icons, banners, and the `com.cryndal.browser` application ID are **not** licensed under MPL-2.0 — all rights are reserved by **Cryndal Software**. Cryndal Browser is a Cryndal Software project. Redistribution of modified forks must follow [`TRADEMARK.md`](TRADEMARK.md). The central brand policy is maintained at the [Cryndal brand repository](https://github.com/cryndal-software/brand).

---

<div align="center">
  <sub>Copyright © 2026 <strong>Cryndal Software</strong> · Built for a fast, open, and private mobile web.</sub>
</div>
