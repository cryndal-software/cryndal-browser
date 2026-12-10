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

# Contributing to Cryndal Browser

Thank you for your interest in improving **Cryndal Browser**! Contributions of all kinds — bug fixes, performance improvements, UI polish, translations, and documentation updates — are welcome.

---

## Before You Start

1. Read the [`CODE_OF_CONDUCT.md`](CODE_OF_CONDUCT.md).
2. Review [`DEVELOPMENT.md`](DEVELOPMENT.md) to set up the Android SDK and Gradle environment.
3. Review [`TRADEMARK.md`](TRADEMARK.md) if you plan to redistribute forks or modified builds.

---

## Development Workflow

1. **Fork** the repository on GitHub and clone your fork locally.
2. Create a descriptive branch from `main`:
   ```bash
   git checkout -b fix/media-sniffer-cors
   ```
3. Make focused, well-tested changes following the project conventions:
   - Write UI using **Jetpack Compose** and **Material Design 3**.
   - Keep `minSdk = 21` compatibility in mind when using newer Android framework APIs.
   - If adding or changing user-visible text, keep Bengali source literals and English mappings in `Lang.kt` in sync, and update `res/values/strings.xml` for accessibility descriptions.
   - Start every new or edited source file with the **Cryndal Software MPL-2.0** license header (you can check headers with `tools/add-headers.sh`).
4. Verify your build locally before pushing:
   ```bash
   ./gradlew assembleDebug
   ```
5. Open a Pull Request targeting `main` and complete the checklist in the PR template.

---

## Licensing & Contributor Rights

- Contributions to `app/` and core repository files are licensed under the **Mozilla Public License 2.0 (`LICENSE`)**.
- Contributions inside `plugin/` are licensed under **GPL-3.0-or-later (`plugin/LICENSE`)**.
- By submitting a pull request, you confirm that your contribution is your original work (or you have the right to submit it) under the applicable repository license.

---

## Questions or Feature Ideas?

- Open a [**Bug Report**](https://github.com/cryndal-software/cryndal-browser/issues/new?template=bug_report.yml) for reproducible issues.
- Open a [**Feature Request**](https://github.com/cryndal-software/cryndal-browser/issues/new?template=feature_request.yml) before starting large architectural changes so we can align on design and scope.
