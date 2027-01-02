# Vinarium

Standalone Android wine cellar manager: inventory, storage layout, tasting
journal and photos — usable fully offline, with an optional link to a
Nextcloud instance running the Vinarium app and an optional on-demand
Open Food Facts barcode lookup.

The app is **local-first**: it needs no account and makes no network request
on its own. The only network features are the optional Nextcloud link and an
explicit Open Food Facts lookup from the scan screen; see
[`docs/privacy.md`](docs/privacy.md). No ads, no analytics, no tracking.
Android backup is disabled. Open source under **AGPL-3.0-only**.

## Features (v1)

- **Full inventory**: producer → wine → vintage → purchase → bottles.
- **Multiple cellars**, each with its own location and ISO currency (CHF,
  EUR, USD, GBP or any 3-letter code; default EUR): cellar selector, create,
  rename, delete. The purchase form defaults to the active cellar currency.
- **Cellar designer**: storage units with a type (wine fridge, shelf, other),
  levels × bottles per level, optional double depth and a live grid preview;
  unit headers show an icon and the dimensions. Matches the Nextcloud
  Vinarium layout model: cellar → unit → compartment → level → slot. Bottles
  can be moved or swapped.
- **Local backup**: Settings → Local backup exports the whole cellar (cellars,
  structure, catalog, purchases, bottles, tastings, photos) into a single
  `.zip` through the system file picker — no network, no permission, no
  Nextcloud secret — and restores it after validation and confirmation.
- **Bottle lifecycle**: in storage, parked, consumed, gifted, lost; restore
  or delete a bottle.
- **Tasting journal**: date, rating from 0.5 to 10, notes, occasion,
  companions and "would buy again".
- **Local EAN barcode scanning** with the camera (CameraX + ZXing) to find a
  wine in your cellar, plus an explicit **Search online** button when an
  unknown code is scanned (sends only the barcode to Open Food Facts over
  HTTPS to prefill name, brand and suggested colour; never automatic).
- **Photos**: label photos (front and back) and tasting photos, stored in the
  app's private files.
- **Optional Nextcloud synchronization** with the Nextcloud Vinarium app:
  offline-first local SQLite mirror with an outbox queue; the login flow or a
  manual URL/login/app password over HTTPS. In standalone mode no network
  request is made at all.
- **Cellar inventory PDF**: generates a branded A4 PDF locally (no network,
  no permission) — summary, bottles grouped by producer → wine → vintage with
  format, quantity and purchase value when known. Saved or shared through the
  system share sheet, for insurance or a printed record.
- **CSV export**: Settings → Export CSV saves the active cellar or all cellars
  through the system file picker (no network, no storage permission, works in
  standalone and Nextcloud-linked modes). Format: UTF-8 with BOM, `;`
  separator, RFC 4180 escaping. Headers are stable English labels independent
  of the app language: `Producer`, `Wine`, `Color`, `Vintage`,
  `Grape Varieties`, `Drink from`, `Drink until`, `Purchase date`, `Vendor`,
  `Price`, `Currency`, `Bottle size (ml)`, `Status`, `Rating`, `Notes`,
  `Appellation`, `Country`, `Region`, `Location`. The first fifteen match the
  Nextcloud Vinarium CSV export; the drink window uses `Drink from`/`Drink
  until`. Values are stable codes (`red`, `in_storage`…), dates are
  `YYYY-MM-DD` and decimals use a dot. Active-cellar export lists bottles
  placed in that cellar (parked bottles excluded); all-cellars export includes
  every bottle, whatever its status.
- **Share as text**: a Share button on a wine/vintage sheet, a bottle or a
  tasting sends a plain-text summary through the Android share sheet — no
  network, no photo attached. Personal data (notes, storage location,
  purchase details, tasting companions, “would buy again”) is never included.
- **Appearance**: French (default), English, German, Italian and Spanish with
  an in-app language selector (user-visible strings are externalized, see
  [`docs/i18n.md`](docs/i18n.md)), and a theme selector: System, Light, Dark
  or Black (OLED, true #000000 background).

## Architecture

A single Gradle module `app`, Kotlin + Jetpack Compose (Material 3), local
SQLite via `SQLiteOpenHelper`, `HttpURLConnection` + `org.json` for the
optional Nextcloud sync and Open Food Facts lookup, CameraX + ZXing core for
scanning.

```
app/src/main/java/ch/cluf/vinarium/
├── MainActivity.kt              Compose entry point
├── AppContainer.kt              singleton db / prefs / photo store / repository
├── core/                        pure Kotlin logic (dates, validation, filters, stats)
├── data/model/                  entities, enums, inputs, views
├── data/db/                     SQLiteOpenHelper, mappers, sync helpers
├── data/outbox/                 outbox operations and JSON payloads
├── data/net/                    HTTP clients (Nextcloud sync, Open Food Facts lookup)
├── data/photo/                  local photo storage
├── data/repo/                   VinariumRepository (high-level API for the UI)
├── data/sync/                   Nextcloud sync engine
├── settings/                    local preferences (Nextcloud link)
└── ui/                          Compose screens and bordeaux theme
```

## Installation

- **GitHub release**: download the APK from
  [the latest release](https://github.com/cluf29/vinarium-android/releases/latest)
  (signed release APK, same signature for life for updates).
- **Obtainium**: paste `https://github.com/cluf29/vinarium-android` into
  *Add App*.
  - Deep link: `obtainium://add/https://github.com/cluf29/vinarium-android`
- **F-Droid**: localized metadata and the fdroiddata recipe are prepared in
  `fastlane/` and [`docs/fdroid.md`](docs/fdroid.md); the app is available on
  F-Droid once its submission is accepted.
- **Zapstore**: distributed through Zapstore (`zapstore.yaml`).

Release versioning and signing policy are documented in
[`docs/releases.md`](docs/releases.md).

## Build and tests

Prerequisites: JDK 17 and Android SDK with platform **API 37.2**
(`platforms;android-37.2`) and `build-tools;36.0.0`.

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/Android/Sdk
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`.
Install on a connected device or emulator:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The Gradle wrapper (9.9.4) is bundled and pinned by
`distributionSha256Sum`. Versions: AGP 9.5.3, Gradle 9.9.4, Kotlin 2.5.0,
Compose BOM 2026.12.00, `core-ktx` 1.20.0, `activity-compose` 1.13.1,
`coroutines` 1.11.0; `compileSdk = 37` (`compileSdkMinor = 2`),
`targetSdk = 36`, `minSdk = 26` (Android 8.0). `local.properties`
(`sdk.dir=...`) is not versioned.

Dependencies are locked in `app/gradle.lockfile`; regenerate it after a
dependency change with `./gradlew :app:dependencies --write-locks`.

## Contributing

Contributions are welcome! Open an issue first for non-trivial changes, then
open a pull request against `main`. See [`CONTRIBUTING.md`](CONTRIBUTING.md)
for guidelines and review criteria.

## Security

Vinarium collects no data and makes no network request on its own. It only
contacts your own Nextcloud server after you link it, or Open Food Facts when
you explicitly ask to look up a barcode (see
[`docs/privacy.md`](docs/privacy.md)). To report a vulnerability, see
[`SECURITY.md`](SECURITY.md). Dependencies are scanned by `osv-scanner` in
CI; the maintainer checklist is in
[`docs/security-audit.md`](docs/security-audit.md).

## Support

Vinarium is free, with no account and no data collection. If you would like to
support its development, you can send a tip via
[Revolut](https://revolut.me/lucasp1e). The link opens in your browser on tap
only — the app makes no network request and uses no tracking.

## License

Vinarium is distributed under the **GNU Affero General Public License v3.0**
(`AGPL-3.0-only`). See the full text in [`LICENSE`](LICENSE).
