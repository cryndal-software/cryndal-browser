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

# Security Policy

**Cryndal Software** takes user privacy and application security seriously. Because Cryndal Browser handles web content, local credentials, encrypted backups, and downloads, we appreciate responsible disclosure of security issues.

---

## Supported Versions

| Version | Status |
| --- | --- |
| `3.x` (Testing / `main`) | Actively supported |
| `2.x` and earlier | End of life — please upgrade to `3.x` |

---

## Reporting a Vulnerability

**Please do not report security vulnerabilities through public GitHub Issues.**

Instead, report vulnerabilities privately using one of the following methods:

1. **GitHub Security Advisories (Preferred):** Use the **Security → Advisories → Report a vulnerability** button on this repository.
2. **Email:** Send a detailed report to **contact.cryndal@gmail.com** with the subject `[Security] Cryndal Browser — <brief summary>`.

Please include in your report:
- Affected version and Android OS version / device model
- Component involved (e.g., WebView handling, SSL warnings, Password Vault / Keystore, `Backup`, `DownloadInbox`, `ApkProvider`, or `Updater`)
- Clear step-by-step reproduction instructions or proof of concept
- Potential security impact and any suggested remediation

---

## Response Timeline

- **Acknowledgment:** Within 72 hours of receiving your report
- **Assessment & Fix:** We will triage severity, coordinate a fix on a private branch, and keep you updated prior to public disclosure
- **Credit:** Coordinated disclosure credit will be offered upon release of a patched build (unless anonymity is preferred)

---

## Security Architecture Highlights

- **Zero Telemetry:** No third-party analytics, crash-reporting trackers, or advertising SDKs are included.
- **On-Device Credential Vault:** Saved logins are encrypted using the Android Keystore and gated behind device lock / biometric authentication.
- **Encrypted Backups:** Exported backups are encrypted with a user-supplied passphrase.
- **Official Signatures:** Official release APKs are signed exclusively by the Cryndal Software release key and verified via `apksigner` in CI.
