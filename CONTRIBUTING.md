# Contributing to Vinarium

Thanks for your interest! Vinarium is a standalone, local-first Android wine
cellar manager (Kotlin + Jetpack Compose, AGPL-3.0) with an optional
Nextcloud sync. Contributions are welcome: bug reports, fixes, translations
and small improvements.

## Before you start

- **Open an issue first** for anything non-trivial (new feature, behaviour
  change, refactor, new dependency). Small fixes (typos, obvious bugs) can go
  straight to a pull request.
- Check existing issues and pull requests to avoid duplicates.
- **One pull request = one topic.** Keep changes focused; split unrelated work
  into separate PRs.
- By contributing, you agree that your contribution is licensed under
  **AGPL-3.0-only** (see `LICENSE`). **No CLA** is required: inbound =
  outbound.
- A `Signed-off-by` line (`git commit -s`) is recommended (Developer
  Certificate of Origin) but not required.

## Workflow

1. Fork the repository (or create a branch in the repository if you have
   write access).
2. Branch from the latest `main`: `git switch -c fix/my-change main`.
3. Make your change, add or update tests and docs when relevant.
4. Run the tests and build locally (see below).
5. Open a pull request against `main` using the PR template. Link the related
   issue (`Fixes #123`).
6. The `Unit tests` check must be green and the branch must be up to date
   with `main` before merge.
7. Maintainers review and merge with **squash merge**; the branch is deleted
   after merge.

## Review criteria

A pull request is reviewed against:

- **Tests**: unit tests must pass (`./gradlew :app:testDebugUnitTest`) and new
  logic must come with tests. Pure logic lives in `core/` and must stay
  testable on the JVM.
- **Kotlin/Compose conventions**: match the existing structure, naming and
  Material 3 patterns; keep it simple (KISS); no unnecessary dependencies or
  abstractions.
- **Local-first and privacy**: standalone mode stays fully offline — no
  network requests, no telemetry, no analytics, no ads, no account, no
  tracking. Network code is limited to the optional user-configured Nextcloud
  sync (HTTPS only, no cleartext traffic).
- **Permissions**: the app already declares `INTERNET` (optional Nextcloud
  link) and `CAMERA` (local barcode scan and photos). No new Android
  permission without a clear justification in the PR description.
- **No secrets**: never commit keystores, passwords, tokens or personal
  cellar data.
- **License**: contributions are accepted under AGPL-3.0-only.
- **Documentation**: public docs are in English; user-visible strings live in
  `res/values/strings.xml` (French default) and `res/values-en/strings.xml`
  (see [`docs/i18n.md`](docs/i18n.md)).
- **Scope**: one topic per PR, small readable diffs.

Maintainers may ask for changes, or close a PR that does not meet these
criteria. There is no guaranteed response time — this is a small
volunteer-run project.

## Local build and tests

Prerequisites: JDK 17 and an Android SDK with platform API 37.2
(`platforms;android-37.2`) and `build-tools;36.0.0`.

```bash
./gradlew :app:testDebugUnitTest    # JVM unit tests
./gradlew :app:assembleDebug        # debug APK in app/build/outputs/apk/debug/
```

Useful checks before opening a PR:

- `git status` — no generated files, no secrets, no local `local.properties`.
- Run the app on a device or emulator if your change affects the UI
  (`adb install -r app/build/outputs/apk/debug/app-debug.apk`).

## Continuous integration

- Pull requests run the `test` job (`Unit tests`) and the `security` job
  (`OSV vulnerability scan`) on `ubuntu-latest`; no secrets are exposed to
  pull requests. The OSV job scans `app/gradle.lockfile` and blocks on
  critical/high vulnerabilities.
- When you change dependencies, regenerate and commit the lockfile:
  `./gradlew :app:dependencies --write-locks` (see
  [`docs/security-audit.md`](docs/security-audit.md)).
- The `build` (debug APK) and `release` (signed APK) jobs run on the
  self-hosted runner `vinarium-vth` only on `push` to `main` and on `v*` tags
  — never on pull requests.
- Maintainers can run the workflow manually on `main`
  (`workflow_dispatch`) to build a signed candidate APK artifact for the
  internal pre-release smoke test on an emulator; it creates no tag or
  release.
- What CI does **not** do: it does not run instrumented or device tests, does
  not build a release for PRs, and does not publish anything from a PR.
  Maintainers validate the release candidate and test release builds on a
  real device before tagging (see [`docs/releases.md`](docs/releases.md)).

## Releases

Releases, versioning and the signing policy are documented in
[`docs/releases.md`](docs/releases.md) (maintainers only). Version bump pull
requests must add the user-facing `CHANGELOG.md` section for the new version;
it becomes the GitHub release notes.

## Reporting security issues

Do not open a public issue for a vulnerability — see
[`SECURITY.md`](SECURITY.md).

## Code of conduct

Be respectful and constructive. Harassment, discrimination or personal attacks
are not tolerated.
