<!--
  Copyright (c) 2026 Cryndal Software

  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at https://mozilla.org/MPL/2.0/.

  The MPL-2.0 also grants the rights of the GNU GPL, LGPL and AGPL
  licences under its Secondary Licences terms. Distributed as is,
  without warranty of any kind. Cryndal Software, the Cryndal name and
  the Cryndal logo are trademarks of Cryndal Software.
-->

# Cryndal Browser — Project Context

Architecture, build, and maintenance notes for **Cryndal Browser v3.0**.

## Snapshot

- **Repository**: `cryndal-software/cryndal-browser` (public, MPL-2.0; brand assets reserved in `TRADEMARK.md`)
- **Current Version**: **3.0** (`versionCode = 301`, tag `v3.0`), package/applicationId `com.cryndal.browser`
- **Previous Releases**: `v1.0.1` through `v2.0.0` (legacy Java/plain-SDK era)
- **Website**: <https://cryndal-software.github.io/cryndal-browser/> (GitHub Pages from `docs/`)
- **Toolchain**: Gradle `9.9.3`, AGP `9.1.1`, Kotlin `2.2.21`, Compose BOM `2025.05.00`, `minSdk = 21`, `targetSdk = 36`, `compileSdk = 36`

## Product Overview

An open-source Android browser powered by the system WebView instead of bundling Chromium, rebuilt in v3.0 with Kotlin, Jetpack Compose, and Material Design 3:

- **Browsing**: Unlimited tabs with thumbnail previews, incognito tabs, persistent session restore, start page (`home.html`), history/bookmark search suggestions, custom User-Agent presets, desktop mode, and hideable Chrome-style top/bottom bars.
- **Privacy & Inspector**: Ad/tracker host blocking (`adblock.txt`), custom element ad-marking, live Network Log, Resource Sniffer, SSL error prompts, and zero telemetry/analytics SDKs.
- **Security**: Android Keystore-encrypted password vault (`Creds`), biometric/device-lock gate (`Lock`), autofill bar, Chrome CSV import, and passphrase-encrypted backups (`Backup`).
- **Media & Downloads**: Built-in Media3 ExoPlayer (`PlayerActivity` supporting MP4/WebM/MKV/MOV/MP3/M4A/HLS/DASH with gesture controls), categorized webpage media scanner (`MediaFinder` for Videos, Photos, Audio, and Files), multi-connection HTTP downloader (`Downloader` / `DownloadService`), YouTube resolution + on-device MP4 muxing (`Tube` / `Muxer`), plus optional GPL-3.0 `plugin/` helper support.
- **AI & Reading**: Multi-provider BYOK AI assistant (`AiAssistant`), Reader Mode, Read Aloud (TTS), page translation (`translate.js`), View Source, Find in Page, Offline Saved Pages, Page Stats, Eye-Care Filter, Auto-Scroll, and ZXing QR Scanner.
- **Appearance & Updates**: Light, Dark, System, Material You (Android 12+), forced page dark mode (`dark.js`), English + Bengali UI (`Lang`), and GitHub Releases in-app updater (`Updater`).

## Build & Signing

- Debug build: `./gradlew assembleDebug`
- Release build: `./gradlew assembleRelease` (R8 minification + resource shrinking enabled)
- CI pipeline: `.github/workflows/build.yml` builds on `ubuntu-latest` with JDK 21, Gradle 9.9.3, Android SDK 36, injects signing secrets (`CRYNDAL_KEYSTORE_BASE64`, `CRYNDAL_KEYSTORE_PASSWORD`, `CRYNDAL_KEY_ALIAS`, `CRYNDAL_KEY_PASSWORD`), verifies `aapt2` & `apksigner`, and uploads `CryndalBrowser-<version>.apk` + `SHA256SUMS.txt`.

## Source Map (`app/src/main/java/com/cryndal/browser/`)

- `MainActivity.kt` / `CryndalApp.kt` — Activity host, Navigation Compose router, permission/intent wiring, application setup.
- `ai/AiAssistant.kt` — BYOK multi-provider LLM client & page-context/attachment integration.
- `core/` — `AdBlock.kt`, `ApkProvider.kt`, `BrowserRole.kt`, `Favicon.kt`, `Lang.kt`, `Langs.kt`, `PrefsStore.kt`, `QrHelper.kt`, `RefreshRate.kt`, `Trace.kt`.
- `media/` — `Downloader.kt`, `DownloadService.kt`, `DownloadApps.kt`, `DownloadInbox.kt`, `MediaFinder.kt`, `Muxer.kt`, `Notify.kt`, `Pot.kt`, `Tube.kt`, `Updater.kt`.
- `security/` — `Autofill.kt`, `Backup.kt`, `Creds.kt`, `Lock.kt`.
- `ui/` — `NavRoutes.kt`, `browser/` (`BrowserViewModel.kt`, `BrowserScreen.kt`, `BrowserDialogs.kt`, `BrowserOverlays.kt`, `BrowserModels.kt`), `settings/` (`SettingsScreen.kt`), `profile/` (`ProfileScreen.kt`), `passwords/` (`PasswordsScreen.kt`), `player/` (`PlayerActivity.kt`), `theme/` (`Theme.kt`).
