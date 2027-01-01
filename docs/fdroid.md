# F-Droid

Vinarium is published on F-Droid through a direct merge request on the
[fdroiddata](https://gitlab.com/fdroid/fdroiddata) repository. F-Droid builds
the app from source and signs it with its own signing key. Release signing
properties are optional in `app/build.gradle.kts`; on the F-Droid build server
they are absent, so `assembleRelease` produces an unsigned APK that F-Droid
then signs.

## Store metadata (fastlane)

F-Droid reads the localized metadata from the source repository under
`fastlane/metadata/android/<locale>/`:

```
fastlane/metadata/android/
├── en-US/   (F-Droid fallback locale, required)
├── fr/
├── de/
├── it/
└── es/
```

Each locale contains:

- `short_description.txt` — at most 80 characters, no trailing period;
- `full_description.txt` — at most 4000 characters, plain text;
- `changelogs/<versionCode>.txt` — at most 500 characters, user-facing notes;
- `images/icon.png` — 512×512 PNG derived from the adaptive launcher icon;
- `images/phoneScreenshots/` — real screenshots (1080×2400) captured in the
  app language; to be added once the final UI is merged (the folder is
  tracked with a `.gitkeep` placeholder until then).

Bare language folders (`fr`, `de`, `it`, `es`) match every regional variant
(for example `fr-CH`), while `en-US` is the fallback locale F-Droid requires.

## fdroiddata recipe

File to add in the fdroiddata fork: `metadata/ch.cluf.vinarium.yml`.

```yaml
Categories:
  - Inventory
License: AGPL-3.0-only
AuthorName: Lucas Salamin
WebSite: https://github.com/cluf29/vinarium-android
SourceCode: https://github.com/cluf29/vinarium-android
IssueTracker: https://github.com/cluf29/vinarium-android/issues
Changelog: https://github.com/cluf29/vinarium-android/releases
Donate: https://revolut.me/lucasp1e

RepoType: git
Repo: https://github.com/cluf29/vinarium-android.git

Builds:
  - versionName: 0.1.0
    versionCode: 1
    commit: <full commit hash of the tagged v0.1.0 release>
    subdir: app
    gradle:
      - yes

AutoUpdateMode: Version
UpdateCheckMode: Tags
UpdateCheckData: 'app/build.gradle.kts|versionCode\s=\s(\d+)|.|versionName\s=\s"(.*)"'
CurrentVersion: 0.1.0
CurrentVersionCode: 1
```

Notes on the fields:

- `UpdateCheckMode: Tags` with `UpdateCheckData` reads `versionCode` and
  `versionName` from `app/build.gradle.kts` at each tag. `AutoUpdateMode:
  Version` picks up every release tag `vX.Y.Z` automatically.
- `subdir: app` points at the Android module where Gradle generates
  `build/outputs/apk/release/`; `gradle: - yes` runs `assembleRelease` with no
  product flavour. No `output:` is needed for this standard layout.
- `commit:` must be the full 40-character hash of the tagged public release
  commit once the public repository is populated (the public branch excludes
  internal docs, notes and the emulator script).
- `Summary`, `Description`, images and changelogs are deliberately **not**
  duplicated in the recipe: F-Droid uses the fastlane metadata from the
  source repository.
- `AllowedAPKSigningKeys` is omitted: F-Droid signs its own source build.
- `Donate:` is the Revolut support link, the same one exposed in
  `FUNDING.yml` and in Settings → Support Vinarium. Add it when opening the
  fdroiddata merge request so the F-Droid listing shows the donation link.

## Opening the merge request

1. Fork `fdroid/fdroiddata` on GitLab (public fork, non-protected branch).
2. Add `metadata/ch.cluf.vinarium.yml` on a branch (for example
   `new-app/vinarium`): one app per MR, LF line endings, full commit hash in
   `commit:`, only the latest version, squash commits.
3. Open a merge request against `master`:
   - title: `New app: Vinarium`
   - label `New App` (for example with `/label ~"New App"` in the
     description);
   - fill the default MR template.
4. F-Droid CI runs on any MR touching `metadata/**`: `checkupdates`,
   `fdroid lint`, `fdroid rewritemeta`, YAML 1.2 and schema validation,
   `fdroid build` (source build), fastlane metadata report (lengths, `en-US`
   presence, locale tags), and app source/APK checks. Fix or explain any
   report warnings.
5. After merge, the F-Droid build cycle builds and publishes the app; later
   releases are picked up from their tags.

## Release checklist for F-Droid

- Add `fastlane/metadata/android/<locale>/changelogs/<versionCode>.txt` for
  all five locales (`en-US`, `fr`, `de`, `it`, `es`), at most 500 characters
  and written for end users.
- The release tag is enough for F-Droid to detect the new version
  (`UpdateCheckMode: Tags`); the recipe only changes if the version file or
  Gradle layout changes.
- If a locale is added to the app, add the matching fastlane folder as well.

## Signing and install note

F-Droid signs its APK with its own key, different from the GitHub release
keystore. The applicationId is the same, so Android cannot update a
GitHub-signed install with the F-Droid build (or the reverse): users choose
one installation source, or uninstall and reinstall to switch (local cellar
data is lost on uninstall unless exported/backed up).
