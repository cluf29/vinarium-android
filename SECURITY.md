# Security

## Reporting a vulnerability

Please **do not open a public issue** for a vulnerability. Use the
repository's *GitHub Security Advisories* (**Security** tab → **Report a
vulnerability**, or
<https://github.com/cluf29/vinarium-android/security/advisories/new>) for a
private report. Please include a description, reproduction steps and the
affected version (and Android version/device when relevant).

We aim to acknowledge reports within 3 working days. Please allow us a
reasonable time to fix the issue before any public disclosure; we will
coordinate disclosure with you in the private advisory.

## Response process

- **Critical or high severity** (for example a vulnerability exploitable by a
  malicious input, file, intent or Nextcloud response, or affecting user
  data): we target a patch and a new signed release within **a few days**
  (7 days at most), published as a PATCH version with a GitHub Security
  Advisory and user-facing release notes.
- **Moderate or low severity**: fixed in the next regular release.
- Once a fixed release is available, a GitHub Security Advisory is published
  and users are informed through GitHub Releases (and Obtainium).
- Dependency vulnerabilities are watched continuously: CI runs `osv-scanner`
  on the Gradle dependency lockfile (`app/gradle.lockfile`), Dependabot
  watches declared dependencies and GitHub Actions, and a monthly audit
  follows the checklist in [`docs/security-audit.md`](docs/security-audit.md).

## Supported versions

| Version | Supported |
| --- | --- |
| 1.3.x (current: 1.3.0) | Yes — security fixes |
| < 1.3 | No |

Only the latest released minor version receives security fixes. Upgrade to
the latest release (GitHub Releases, Obtainium or F-Droid) to stay supported.

## Scope

- Vinarium is a **local-first** Android app. It makes no network request on
  its own: no account, no ads, no analytics, no tracking, no data collected or
  transmitted. Two optional features run only on explicit user action: the
  Nextcloud link and an Open Food Facts barcode lookup (which sends only the
  scanned barcode over HTTPS); see [`docs/privacy.md`](docs/privacy.md).
- The `INTERNET` permission is declared for the **optional** Nextcloud link
  and the explicit Open Food Facts lookup. Network traffic uses HTTPS only
  (`usesCleartextTraffic=false`). Nextcloud credentials (URL, login, app
  password) are kept in the app's private `SharedPreferences`
  (`MODE_PRIVATE`), never logged, and cleared when the link is removed.
- The `CAMERA` permission is used only for local barcode scanning and label
  or tasting photos. Photos are stored in the app's private files directory;
  EXIF orientation is not processed and photos are never uploaded unless the
  user links the app to their own Nextcloud server.
- All cellar data (inventory, tasting journal, photos) stays on the device in
  the app's private storage. Android backup is disabled
  (`allowBackup=false`).
- No keystore, password or secret should ever be present in the repository.
