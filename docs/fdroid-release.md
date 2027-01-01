# Releasing the Android app on F-Droid

The native Android app (`android/`) goes to the official F-Droid repository.
F-Droid builds it from this repository's source and signs it with its own key;
nothing is uploaded by hand. Prepared 2026-11-29, **not released yet**.

## What's in place

| What | Where |
|---|---|
| Recipe draft for fdroiddata (lint passes, in `fdroid rewritemeta` form) | `docs/fdroid/de.jannesklee.hereabouts.yml` |
| Store texts, icon, screenshots, changelogs (F-Droid only looks at the repository root) | `fastlane/metadata/android/en-US/` |
| Version and one-APK-per-processor switch | `android/app/build.gradle.kts` (`appVersionCode`, `appVersionName`, `-Phereabouts.abi=…`) |
| F-Droid's source scanner over `android/` | `scripts/fdroid-scan.sh` |
| F-Droid's build of one APK, as their server does it | `scripts/fdroid-test-build.sh [abi]` |
| Open-source license notices in the app (MapLibre's BSD-2-Clause requires them in a binary distribution) | Legal notices screen in `android/` (ⓘ in the home screens' header, and on the setup screen before login); exact texts in `android/app/src/main/res/raw/` |

`fastlane/` is in `.nextcloudignore`, so it stays out of the Nextcloud app package.

## Version codes

One APK per processor type, because MapLibre's map library is 8–11 MB per type
(one APK with all four: about 42 MB; one per type: about 13 MB). Each APK
needs its own version code: `appVersionCode × 10` plus

| | |
|---|---|
| 1 | `armeabi-v7a` (older 32-bit ARM phones) |
| 2 | `x86` |
| 3 | `arm64-v8a` (almost all current phones) |
| 4 | `x86_64` |

So `appVersionCode = 1` gives 11, 12, 13 and 14. A 64-bit ARM phone can also
run 32-bit ARM; F-Droid offers it the higher number, the 64-bit APK. A local
build without `-Phereabouts.abi` contains all four and ends in 0.

## First release

1. Decide the first version number. `0.1.0` is a placeholder; set
   `appVersionName` in `android/app/build.gradle.kts` (and in the recipe:
   `versionName`, `commit: android-v…`, `CurrentVersion`).
2. `scripts/fdroid-test-build.sh` must succeed (and `scripts/fdroid-scan.sh`
   report 0 problems).
3. Commit, then tag and push:
   ```bash
   git tag android-v0.1.0
   git push origin android-v0.1.0
   ```
   The `android-v` prefix keeps these tags apart from the Nextcloud app's
   `vX.Y.Z` tags, which start the GitHub package build. In the fdroiddata
   metadata, `commit:` must be the **full hash** of the tag (fdroiddata
   rejects tag or branch names there) — update it in
   `docs/fdroid/de.jannesklee.hereabouts.yml` after tagging.
4. Fork https://gitlab.com/fdroid/fdroiddata, copy the recipe to
   `metadata/de.jannesklee.hereabouts.yml`, run `fdroid lint
   de.jannesklee.hereabouts` and `fdroid rewritemeta de.jannesklee.hereabouts`
   there, and open a merge request with the "App inclusion" template. Mention
   in it that the app was written with AI assistance, and where the
   open-source license notices are (Legal notices screen, reachable from the
   setup screen before login).
5. The reviewers may ask for changes; their CI builds all four APKs. After the
   merge, the app shows up in F-Droid within a few days.

## Signing and reproducible builds

- The Android release key lives in `~/.config/hereabouts-android/release.jks.gpg`,
  GPG-encrypted to the Nitrokey's OpenPGP key, like the Nextcloud app key in
  `~/.nextcloud/certificates/` (`scripts/release-appstore.sh`). Back it up
  offline together with the keystore password (password manager).
- `scripts/sign-android-release.sh <unsigned.apk> <signed.apk> [...]` decrypts
  the keystore to tmpfs (Nitrokey PIN prompt), asks the keystore password once,
  signs all given APKs with apksigner, checks automatically that all carry the
  same certificate, writes `AllowedAPKSigningKeys` into the fdroiddata recipe,
  extracts the signatures into `metadata/<appid>/signatures/<code>/` (via
  `fdroid signatures`, run from the clone root derived from the recipe path),
  canonicalizes and validates the recipe (`fdroid rewritemeta`, then
  `fdroid lint`) and prints the APK hashes. Afterwards only git commands
  remain in the clone. apksigner's and fdroidserver's warnings
  are only shown on failure. Env overrides: `ANDROID_KEYSTORE_GPG`,
  `ANDROID_APKSIGNER`, `ANDROID_KEY_ALIAS`, `FDROID_RECIPE` (default
  `~/fdroiddata/metadata/de.jannesklee.hereabouts.yml`; point it at your own
  clone's recipe), `FDROID_BIN`.
- Reproducible builds: the signed APK must be byte-identical to what
  fdroidserver builds. fdroidserver derives `SOURCE_DATE_EPOCH` from the source
  commit's timestamp, so build the reference APKs with
  `SOURCE_DATE_EPOCH=$(git log -1 --format=%ct <tag>)` and run
  `scripts/fdroid-test-build.sh <abi>` with `GIT_AUTHOR_DATE`/`GIT_COMMITTER_DATE`
  set to the same timestamp (its throwaway commit would otherwise get "now").
  Compare both unsigned APKs with `sha256sum`; use `diffoscope` if they differ.
  Staging area for unsigned/signed APKs: `android/build/signing/` (gitignored).
- After the script run, only git remains in the fdroiddata clone:
  `git add metadata/<appid>.yml metadata/<appid>/signatures`, commit, push
  (review `git diff` first — rewritemeta may have reformatted the recipe).
  For the first release all of this goes into the inclusion MR. How signatures
  for *later* releases reach fdroiddata (the update-check bot cannot sign) is
  to be clarified with the reviewers during the first MR.

## Every later release

1. Raise `appVersionCode` by one and set `appVersionName` in
   `android/app/build.gradle.kts`.
2. Write what changed, in user terms, into one changelog per version code, e.g.
   for `appVersionCode = 2`: `fastlane/metadata/android/en-US/changelogs/21.txt`
   … `24.txt` (same text, at most 500 characters). `default.txt` is only used
   when there's none for a version.
3. `scripts/fdroid-test-build.sh`, commit, tag `android-vX.Y.Z`, push the tag.

No merge request needed: F-Droid's update check finds the new tag, reads both
values from `build.gradle.kts` (`UpdateCheckData`) and adds the builds itself
(`AutoUpdateMode: Version`, version codes via `VercodeOperation`).

## Good to know

- **Gradle versions:** F-Droid's server runs Gradle through `gradlew-fdroid`
  (https://gitlab.com/fdroid/gradlew-fdroid), which only accepts versions in
  F-Droid's Gradle transparency log. 9.9.3 is listed (checksum identical to
  `distributionSha256Sum` in `gradle-wrapper.properties`). After a Gradle
  update, check that the new version is in
  https://gitlab.com/fdroid/gradle-transparency-log/-/raw/master/checksums.json.
- **Libraries** come only from Google's Maven repository and Maven Central;
  MapLibre's native library is a prebuilt binary from Maven Central. F-Droid
  generally accepts free libraries from these trusted repositories; the
  reviewers have the last word.
- **Scanner:** over the whole repository (Nextcloud app and React Native
  companion included) it only removes `gradle-wrapper.jar`, as for every app.
- **Anti-features:** none expected. The map tiles come from OpenStreetMap, a
  free service. F-Droid's reviewers decide.
- **Screenshots** were taken on the emulator with demo people in the dev
  server's group and Android's demo mode for the status bar.
