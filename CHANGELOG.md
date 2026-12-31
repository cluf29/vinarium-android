# Changelog

All notable user-visible changes to Vinarium are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/).

## [Unreleased]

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
