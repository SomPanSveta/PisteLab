# Security Policy

## Supported Versions

Security fixes are delivered via the latest release on [GitHub Releases](https://github.com/SomPanSveta/PisteLab/releases/latest) and Google Play.

| Version | Supported |
| :--- | :---: |
| Latest (`0.28.x`) | ✅ |
| Older releases | ❌ |

## Privacy & Cryptographic Architecture

- **No user accounts or telemetry servers:** Ski sessions, GPS tracks, and heart-rate metrics stay on-device in Room / DataStore.
- **E2EE Live Ski Groups ("Where are you?"):** Group room payloads are encrypted end-to-end with **AES-256-GCM** using keys derived from the 6-character room code before leaving the device.
- **APK Integrity:** The GitHub flavor self-updater verifies SHA-256 checksums before prompting Android's package installer.
- **Auto Cloud Backup (WebDAV):** Optional WebDAV credentials are encrypted locally via Android Keystore (`AES-256-GCM`).

## Reporting a Vulnerability

Please **do not** open a public GitHub issue for security vulnerabilities (especially anything involving E2EE group encryption, APK update verification, or credential storage).

Instead, use **GitHub Private Vulnerability Reporting** under the repository's **Security → Advisories** tab, or email the maintainer with steps to reproduce and impact details. We aim to acknowledge reports within 48 hours.
