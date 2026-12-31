# Monthly security audit

Maintainer checklist to run once a month. A finding that affects users is
handled privately as described in [`SECURITY.md`](../SECURITY.md).

## 1. Automated checks and dependencies

- [ ] CI is green on `main`, including `Unit tests` and the OSV dependency
      scan (`security` job — blocks on critical/high vulnerabilities).
- [ ] Review Dependabot alerts (GitHub → Security → Dependabot alerts) and open
      Dependabot pull requests; merge dependency updates once CI is green.
- [ ] Run the dependency scan locally when needed:
      ```bash
      osv-scanner scan --lockfile app/gradle.lockfile
      ```
- [ ] When a dependency changes in `app/build.gradle.kts` or
      `build.gradle.kts`, regenerate and commit the lockfile:
      ```bash
      ./gradlew :app:dependencies --write-locks
      ```
      The lockfile covers the app compile/runtime classpaths and unit-test
      classpaths. Android lint and other build-tool classpaths are excluded:
      they are not shipped in the APK and their versions are controlled by the
      Android Gradle Plugin.
- [ ] Check for newer Gradle wrapper, AGP, Kotlin, Compose BOM, AndroidX,
      CameraX, ZXing and coroutines versions; read release notes before
      updating. Keep the Gradle wrapper `distributionSha256Sum` pinned to the
      official checksum.
- [ ] Check the Android lint/build-tool classpath for advisories separately
      (not shipped, so not blocking CI):
      ```bash
      ./gradlew :app:dependencies --configuration androidLintTool
      ```
      Prefer an AGP update over forcing transitive versions.
- [ ] Confirm no new dependency or Maven repository was added without
      justification (`settings.gradle.kts` stays on `google()` and
      `mavenCentral()`).

## 2. Android manifest and permissions

- [ ] `app/src/main/AndroidManifest.xml` declares only the expected
      permissions: `INTERNET` (optional Nextcloud link and explicit Open Food
      Facts barcode lookup) and `CAMERA`
      (local barcode scan and photos). **No location, storage, contacts or
      notification permission.** Expected from the WorkManager library
      manifest (background Nextcloud sync): `ACCESS_NETWORK_STATE`,
      `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED` and `FOREGROUND_SERVICE`; no
      notification permission is merged and no foreground service is started
      by the app.
- [ ] Inspect the permissions of a freshly built APK to catch permissions
      merged from dependencies:
      ```bash
      ./gradlew :app:assembleDebug
      "$ANDROID_HOME/build-tools/36.0.0/aapt2" dump permissions \
        app/build/outputs/apk/debug/app-debug.apk
      ```
- [ ] Components: only the launcher activity is exported; the FileProvider
      and any other component stay `exported="false"`; no new deep link or
      URI handling without review; `allowBackup="false"`,
      `fullBackupContent="false"`, `dataExtractionRules` excluding all
      backup/device-transfer domains, `usesCleartextTraffic="false"`, release
      `isDebuggable = false`.

## 3. Code, data and secrets review

- [ ] The app makes **no network request on its own**: network calls are
      reachable only after an explicit user action — linking a Nextcloud
      server (sync client), or pressing "Search online" / "Use the Open Food
      Facts photo" in the scan flow (Open Food Facts client, HTTPS only,
      barcode and product image only). Target URLs must be HTTPS
      (`usesCleartextTraffic=false`).
      ```bash
      git grep -nE 'HttpURLConnection|URL\(|Socket|WebView' app/src/main
      ```
      Review every hit: expected only in the sync client and the Open Food
      Facts client; no WebView, ads, analytics or crash reporter.
- [ ] Nextcloud credentials (URL, login, app password) stay in private
      `SharedPreferences` (`MODE_PRIVATE`), are never logged and are cleared
      when unlinking. Check that no log statement prints credentials, tokens,
      server URLs with secrets, or cellar data.
      ```bash
      git grep -nE 'Log\.[vdiew]\(|println\(' app/src/main
      ```
- [ ] Sync inputs (server JSON, HTTP status, photo responses) are validated
      and bounded; TLS errors are not silently bypassed (no custom
      `TrustManager` / `HostnameVerifier` accepting everything).
- [ ] Photos and cellar data stay in the app's private files directory and
      SQLite database; no EXIF or personal data is uploaded unless linked to
      the user's own Nextcloud. FileProvider paths are limited to
      `files/photos` and cache.
- [ ] Inputs stay bounded (text lengths, quantity, rating, years, alcohol
      percent, etc.) as defined in `core/Validation.kt`.
- [ ] No keystore, password, token or environment file is versioned:
      ```bash
      git ls-files | grep -E '\.(jks|keystore|p12|pem|key)$|(^|/)(\.env.*|keystore\.properties|key\.properties|local\.properties)$'
      ```
      (no output expected). GitHub secret scanning and push protection are
      enabled on the repository.

## 4. Follow-up

- [ ] If a vulnerability affects users: follow the response process in
      [`SECURITY.md`](../SECURITY.md) — private advisory, patch and PATCH
      release with `CHANGELOG.md` notes, then coordinated disclosure.
- [ ] For non-sensitive hardening items, open a GitHub issue with the finding
      and the planned fix.
