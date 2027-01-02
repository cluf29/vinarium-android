# Changelog

All notable user-visible changes to Vinarium are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/).

## [Unreleased]

## [1.7.0] - 2027-01-02

### Changed

- **Nextcloud sync uses the new app ID** `vinarium_app`
  (`/index.php/apps/vinarium_app/api/v1`), matching the Nextcloud Vinarium
  app renamed for publication on the Nextcloud App Store. Update the Nextcloud
  Vinarium app to a version that provides `vinarium_app` before syncing.

**Full Changelog**: https://github.com/cluf29/vinarium-android/compare/v1.6.0...v1.7.0

## [1.6.0] - 2027-01-02

### Added

- **CSV export** (#18): Settings → Export CSV saves the active cellar or all
  cellars through the system file picker — no network, no storage permission,
  in standalone and Nextcloud-linked modes. UTF-8 with BOM, `;` separator,
  RFC 4180 escaping and formula injection neutralized; 19 stable English
  column headers, the first fifteen matching the Nextcloud Vinarium CSV
  export, plus appellation, country, region and location.
- **Share a wine sheet or a tasting as text** (#20): a Share button on the
  wine/vintage sheet, the bottle sheet and the tasting screen sends a plain
  text summary through the Android share sheet (no network, no photo
  attached). Personal data stays private: notes, storage location, purchase
  details, tasting companions and the “would buy again” flag are never
  included.
- **OLED black theme** (#22): a fourth theme, “Black (OLED)”, uses a true
  #000000 background with the dark palette; applied immediately and persisted
  like the other modes. Text and accent colours meet WCAG AA contrast.

**Full Changelog**: https://github.com/cluf29/vinarium-android/compare/v1.5.0...v1.6.0

## [1.5.0] - 2027-01-01

### Added

- **Support link in Settings** (#16): a discreet “Support Vinarium” card
  explains that Vinarium is free, with no account and no data collection, and
  offers to send a tip via Revolut. The link opens in the browser only on
  tap — no network request in the app, no tracking, no UTM parameters — and a
  clean message is shown when no browser is available. Added `FUNDING.yml`,
  a README support section and the `Donate:` field in the F-Droid recipe doc.

## [1.4.0] - 2027-01-01

### Added

- **Cellar designer — storage units with kind and dimensions** (#15): storage
  units now have a type (`fridge`, `shelf`, `other`, default `shelf`, database
  migrated v2 → v3). Creating a unit opens a two-step wizard: type cards
  (localized numbered default name per type), then levels (1–10) × bottles per
  level (1–30), a double depth toggle and a live grid preview, with a
  collapsible advanced section for compartments and per-level layout. Unit
  headers show an icon per type plus dimensions (`6 × 6`, `36 places`); units
  can change type when edited. Sync payloads carry `kind` (older servers omit
  it and fall back to `shelf`).
- **Local backup export and restore** (#10): Settings → Local backup exports
  all cellars, storage structure, catalog, purchases, bottles, tastings and
  label/tasting photos into a single `.zip` file (`manifest.json`,
  `data.json`, `photos/…`) saved through the system file picker, with no
  network and no new permission. Restoring validates the archive (schema
  version, JSON, referential integrity, counters and size limits), shows the
  backup counters against the current data, then replaces local data and
  photos transactionally after explicit confirmation. Nextcloud credentials,
  sync cursor and outbox never appear in the file; restore is refused while
  linked to Nextcloud.

## [1.3.0] - 2027-01-01

### Added

- **Multiple cellars with a currency and a location per cellar** (#14):
  create, rename, edit and delete cellars from the Cellar screen (selector in
  the header, delete disabled when only one cellar remains); each cellar has
  its own ISO currency (CHF, EUR, USD, GBP or any 3-letter code, default EUR)
  and an optional location. The Add wizard defaults the purchase currency to
  the active cellar's currency, and the insurance inventory PDF is scoped to
  the active cellar. Existing databases migrate automatically (v1 → v2).
- **Cellar management in linked mode** (#13): renaming, changing currency or
  location, creating and deleting a cellar now go through the Nextcloud API
  (`POST/PATCH/DELETE /api/v1/cellars`), and `PUSH_LOCAL` pushes every local
  cellar and its shelves to Nextcloud Vinarium 0.10.0+.

## [1.2.0] - 2027-01-01

### Added

- **Cellar inventory PDF for insurance** (`Settings → Cellar inventory`):
  generates a branded A4 PDF locally (no network, no new permission) with a
  summary (bottles, wines, producers, vintages, known purchase value) and a
  table grouped by producer → wine → vintage showing bottle format, quantity
  and purchase value when a price is recorded (blank otherwise, totals only
  include known prices). Multi-page output with repeated table header, page
  numbers and date footer; saved/shared through the system share sheet (#11).

### Fixed

- Default compartment labels created by the Nextcloud app in French
  (`Compartiment N`) are recognized as default labels again when compartments
  are renumbered (#12).

## [1.1.2] - 2027-01-01

### Fixed

- Default cellar, shelf and compartment names are now localized in all five
  languages instead of being hard-coded in French, and default compartment
  labels in any supported language (French, English, German, Italian, Spanish)
  are recognized when renumbering compartments (#9).

## [1.1.1] - 2027-01-01

### Changed

- Updated the barcode scanning library (ZXing core 3.6.0). No functional
  change.
- `SECURITY.md`: supported versions now track 1.1.x.

## [1.1.0] - 2026-12-31

### Added

- **In-app language selector**: choose System, Français, English, Deutsch,
  Italiano or Español in Settings → Appearance. On Android 13+ it uses the
  platform per-app locale; on older versions the language is applied
  immediately. System follows the Android system language (French default).
- **Theme selector**: choose System, Light or Dark in Settings → Appearance.
  The choice is saved and applied immediately.

## [1.0.0] - 2026-12-31

First stable release. Includes everything from 0.1.0 and 0.2.0 (standalone
cellar manager, cellar layout, tasting journal, scan, optional Nextcloud sync
— now automatic — and optional Open Food Facts barcode lookup).

### Added

- **German, Italian and Spanish interface translations**: all 378 strings are
  translated; the app follows the Android system language or the per-app
  language setting (Android 13+). French remains the default.
- Locale parity unit test (`I18nParityTest`): every locale must keep the same
  string keys and format placeholders as the French reference.

## [0.2.0] - 2026-12-31

### Added

- **Optional online barcode lookup (Open Food Facts)**: when a scanned code is
  unknown in the cellar, an explicit "Search online" button queries Open Food
  Facts over HTTPS with the barcode only and prefills the add form (name,
  brand, suggested colour). Never called automatically; manual entry always
  remains available. An Open Food Facts front-label photo can optionally be
  downloaded (CC BY-SA) after a separate explicit action. See
  `docs/privacy.md`.
- **Automatic Nextcloud sync**: once linked, the app syncs in the background
  every hour while a network is connected, when it comes to the foreground
  and when the network comes back. No new setting and no notification; manual
  sync remains available. Standalone mode never touches the network.

## [0.1.0] - 2026-12-31

### Added

- **Standalone wine cellar manager**: keep your inventory on your phone,
  without an account or a server. Works fully offline in standalone mode.
- **Complete inventory**: producer, wine, vintage, purchase and individual
  bottles.
- **Cellar layout**: cellar → shelf → compartment → level → slot (five
  levels), matching the Nextcloud Vinarium app, with bottle move and swap.
- **Bottle lifecycle**: in storage, parked, consumed, gifted or lost;
  restore a bottle, or record a consumption as a tasting.
- **Tasting journal**: date, rating from 0.5 to 10, notes, occasion,
  companions and "would buy again".
- **Local barcode scanning**: scan EAN barcodes with the camera to find a
  wine in your cellar; no external lookup.
- **Photos**: label photos (front and back) and tasting photos stored
  locally in the app's private storage.
- **Optional Nextcloud sync**: link the app to a Nextcloud server running
  the Vinarium app (login flow or manual URL/login/app password over HTTPS)
  with an offline-first local mirror and outbox.
- **French and English interface** (French default, English localization).
- **Local-first and private**: no ads, no analytics, no tracking, no data
  collection; Android backup is disabled.
