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

# Cryndal Browser — Development Guide

Cryndal Browser v3.0 is built in **Kotlin**, **Jetpack Compose (Material Design 3)**, and **Gradle (Kotlin DSL)** using the Android System WebView (API 21–36).

Deep architecture notes: [`docs/PROJECT_CONTEXT.md`](docs/PROJECT_CONTEXT.md).

---

## Prerequisites

- **JDK 17 or JDK 21** (GitHub Actions CI uses Temurin JDK 21)
- **Android SDK** with:
  - `platforms;android-36`
  - `build-tools;36.0.0`
  - `platform-tools`
- **Gradle 9.9.3** (managed via `gradle/wrapper/gradle-wrapper.properties` / `./gradlew`)

---

## Building

### Debug APK

```bash
./gradlew assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk` (signed with `debug.keystore`).

### Release APK

Release builds enable R8 code shrinking and resource shrinking (`isMinifyEnabled = true`, `isShrinkResources = true`).

Signing values are resolved from environment variables or a gitignored `keystore.properties` file in the repository root:

| Environment Variable | `keystore.properties` Key | Purpose |
| --- | --- | --- |
| `CRYNDAL_STORE_FILE` | `storeFile` | Path to release `.jks` keystore |
| `CRYNDAL_STORE_PASSWORD` | `storePassword` | Keystore password |
| `CRYNDAL_KEY_ALIAS` | `keyAlias` | Release key alias |
| `CRYNDAL_KEY_PASSWORD` | `keyPassword` | Release key password |

```bash
./gradlew assembleRelease --no-daemon --stacktrace
```

- Never commit `.jks` files, passwords, or `keystore.properties` (all gitignored).
- Never publish an APK signed with a different release key than the Cryndal release key; existing installs will reject signature mismatches.

---

## Repository Layout

| Path | Purpose |
| --- | --- |
| `app/src/main/java/com/cryndal/browser/MainActivity.kt` | Single-activity entry point, edge-to-edge host, navigation graph, permission & intent dispatch |
| `app/src/main/java/com/cryndal/browser/CryndalApp.kt` | Application initialization (trace logger, `Lang`, background `AdBlock` init) |
| `app/src/main/java/com/cryndal/browser/ai/AiAssistant.kt` | Multi-provider BYOK AI assistant (OpenAI, Anthropic, OpenRouter, DeepSeek, Groq, etc.) |
| `app/src/main/java/com/cryndal/browser/core/` | `AdBlock`, `Lang`/`Langs`, `PrefsStore`, `Favicon`, `QrHelper`, `RefreshRate`, `BrowserRole`, `ApkProvider`, `Trace` |
| `app/src/main/java/com/cryndal/browser/media/` | `MediaFinder`, `Downloader`, `DownloadService`, `DownloadApps`, `DownloadInbox`, `Muxer`, `Pot`, `Tube`, `Notify`, `Updater` |
| `app/src/main/java/com/cryndal/browser/security/` | `Creds` (Android Keystore vault), `Autofill`, `Lock` (biometric/device lock), `Backup` (encrypted backup) |
| `app/src/main/java/com/cryndal/browser/ui/` | Jetpack Compose screens & ViewModels (`browser/`, `settings/`, `profile/`, `passwords/`, `player/`, `theme/`) |
| `app/src/main/assets/` | `home.html`, `dark.js`, `translate.js`, `player.js`, `adblock.txt`, `icon.png` |
| `app/src/main/res/` | Material 3 themes, adaptive icons, vector icons, `strings.xml` |
| `plugin/` | Optional GPL-3.0-or-later YouTube helper app (NewPipeExtractor) |
| `docs/` | GitHub Pages website (`main:/docs`) and architecture notes |
| `fastlane/` | Store metadata, changelogs, and descriptions |
| `fdroid/` | F-Droid recipe metadata |
| `tools/` | Maintenance scripts (e.g., `tools/add-headers.sh` for MPL-2.0 headers) |

---

## Coding Conventions

1. **License Header (Mandatory)**: Every source, resource, script, and doc file must carry the Cryndal Software MPL-2.0 header. You can check/apply missing headers using `tools/add-headers.sh` (or add the standard header manually).
2. **Bilingual Strings (`Lang.kt`)**: User-facing strings inside Compose/Kotlin are written in Bengali as source literals with matching English translations in `Lang.kt` (`EN[...]` map), alongside `res/values/strings.xml` for Android resource accessibility labels.
3. **Architecture**: Follow MVVM (`BrowserViewModel` + `StateFlow`) with Jetpack Compose + Material Design 3 (`MaterialTheme.colorScheme`).
4. **API 21 Compatibility**: Respect `minSdk = 21` and wrap newer Android APIs (`Build.VERSION.SDK_INT` checks) cleanly.
5. **License Separation**: Main app code is `MPL-2.0`, `plugin/` is `GPL-3.0-or-later`, and brand assets are reserved under `TRADEMARK.md`.

---

## Version Bump Checklist

When preparing a release, update all version references together:

1. `app/build.gradle.kts` → increment `versionCode` and update `versionName`
2. `docs/index.html` / `docs/bn.html` / `docs/download.html` → update displayed version text
3. `fastlane/metadata/android/en-US/changelogs/` → add `<versionCode>.txt` release notes
4. `fdroid/com.cryndal.browser.yml` → update when submitting F-Droid metadata updates

---

## Release Checklist

1. Build & verify release APK (`./gradlew assembleRelease`), check `apksigner verify --print-certs`.
2. Verify `.github/workflows/build.yml` passes on `main`.
3. Tag `v<versionName>` and push `main` + tag.
4. Create a GitHub Release titled `Cryndal Browser <versionName>` and attach `CryndalBrowser-<versionName>.apk` + `SHA256SUMS.txt`. (`Updater.kt` queries `releases/latest` and selects the `.apk` asset.)
5. GitHub Pages (`docs/`) automatically deploys from `main`.
