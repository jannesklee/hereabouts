# Native Android app: plan

Status: **approved 2026-11-29**, all decisions as recommended except
decision 4 (see there).

Progress:
- **Milestone 1 done (2026-11-29):** builds with AGP 9.5 / Kotlin 2.4 /
  Compose BOM 2026.11 (compileSdk 37.2, see `docs/dev-notes.md`); login
  through the browser and with an app password both work against the dev
  server on the emulator; settings stored encrypted (checked: no user name
  or server readable in the file); `scripts/fdroid-scan.sh` reports 0
  problems; release APK 1.3 MB without the map. The home screen is a
  stand-in that lists the groups.
- **Milestone 2 done (2026-11-29):** background sharing with an account.
  Tested on the Pixel 4 emulator (Android 17, with Google) and on one
  without Google services (Android 16, only GPS, no network location):
  permission steps incl. refusals, positions reach the server, 30-second
  heartbeat, app swiped away, restart of the phone, app update, stop when
  the last group is switched off. Release APK 1.4 MB, scanner 0 problems.
  The home screen is still a stand-in (status card, one switch per group).
  To check later: battery use. The app asks for high accuracy (GPS) every
  5 seconds, because "balanced" gives nothing on phones without Google
  services (see `docs/dev-notes.md`); the React Native app with Google's
  location used "balanced".
- **Milestone 3 done (2026-11-29):** groups, map, group settings, creating
  and joining groups, share links. Tested on both emulators against the dev
  server, also as a shrunk release build and in landscape: open a group's
  map (everyone in view, follow a person from the chip or marker, the map
  follows them as they move), nickname, invite link through Android's share
  menu, remove a member, leave a group, create and delete a group, join by
  pasting an invite link, create and stop a share link. The map uses
  MapLibre 13.8.0 (OpenGL build). The markers show initials like the React
  Native app, not profile pictures. One APK per processor type is about
  12.5 MB.
- **Milestone 4 done (2026-11-29):** guest mode and invites from the web
  page. Tested on the Google-free emulator against the dev server, also as
  a shrunk release build: open an invite from the web page's link (guest
  form filled in), join as a guest and share, see the others on the map,
  get removed by the owner (the map closes, the group says "The group owner
  removed you", sharing stops), join again, a second group, switching one
  group off, the owner deletes a group, taking an ended group off the list.
  With an account: an invite to a group you're in opens its map, a new one
  asks first ("Bob invited you…"), one for another server offers the
  browser. The React Native module now also asks for high accuracy (GPS).
- **Milestone 5, my part done (2026-11-29):** compared screen by screen
  with the React Native app on the same emulator: same layout, texts and
  icon; the colours now match too (white cards, Nextcloud blue, no Material
  purple). Dark mode is new: the React Native app is light only. Checked
  with larger text (1.3×). Left for you: use it on your phone instead of
  the React Native app and decide whether it replaces it on Android.
  Difference on purpose: markers show initials, not profile pictures.
  (Groups came before share links at first; on your wish, 2026-11-30, share
  links are on top again, as in the React Native app.)
- **Milestone 6 done (2026-11-29), not released:** recipe draft
  `docs/fdroid/de.jannesklee.hereabouts.yml` (passes `fdroid lint`, category
  "Location Tracker & Sharer"), store texts, icon and four screenshots in
  `fastlane/` at the repo root, one APK per processor type (about 13 MB
  each), `scripts/fdroid-test-build.sh` (F-Droid's build of the arm64 APK
  succeeds; the scanner only removes the Gradle wrapper jar, also over the
  React Native companion), `docs/fdroid-release.md` with the release steps.
  Open: the first version number (0.1.0 is a placeholder).

## Goal

A small native Android app that does what the React Native companion does,
built only from Android's own tools and a handful of free libraries. F-Droid
can then build it with a plain recipe, and every library can be checked by
hand.

The React Native app in `companion/` stays: it's the way to an iPhone app,
and on Android it's the reference to compare the new app against, side by
side on the same phone or emulator.

## What stays the same

- **Server:** no changes. The new app uses the same requests as the React
  Native app (`companion/src/api.ts`, `companion/src/loginFlow.ts`), with the
  `OCS-APIRequest: true` header that keeps Nextcloud's CSRF check working.
- **Name and ID:** "Hereabouts", app ID `de.jannesklee.hereabouts`. The
  invite page's "Open in the Hereabouts app" link already points to this ID
  (`src/join.js`, ships with server 0.2.0).
- **Licence:** AGPL-3.0-or-later, as the README already says for the whole
  repository.

## What the app does

The same as the React Native app today. Anything listed here and missing in
the new app is a bug.

**Setup**
- Log in through the Nextcloud login page in the browser (Login Flow v2; the
  app password shows up as "Hereabouts (Android)" under Settings → Security),
  or type server, user name and app password.
- Or join as a guest: paste an invite link, enter a name and how long to share.
- One mode at a time (account *or* guest), as now. Switching is possible
  from the home screen.

**With an account**
- Share switch: shares in the background, with a "Sharing your location…"
  notification, every 5 seconds.
- Groups: name (or your own nickname for it), avatars, how many are sharing,
  invite button (Android share menu), tap to open the map.
- Group map: everyone's avatar on an OpenStreetMap map, a row of member chips,
  tap one to follow that person, refreshes every 15 seconds, OSM attribution.
- Group settings: share my location here (on/off per group), nickname (only
  on this phone), invite link, members with "remove" (owner), delete group
  (owner) or leave group (member).
- Create a group, join one by pasting an invite link.
- Share links: a temporary link one person can open to watch you (with a
  choice of durations), the list of active links, share or revoke each.
- Opened from the web invite page (`hereabouts://join?url=…`): asks before
  joining.

**As a guest**
- Several groups at once, each with its own name, duration and on/off switch.
  The group's real name is fetched from the server.
- When the owner removes you or deletes the group: the link switches off and
  says so in red. Sharing stops when no link is left. Joining again lifts the
  removal (`rejoin`).
- Group map only while you share yourself ("Turn on sharing to see the
  others", "Waiting for your location…"), as the server requires.
- Switching a link off tells the server right away (`stop=1`).

**Both**
- Keeps sharing when the app is swiped away, and starts again after the phone
  restarts.

## Building blocks

About six direct libraries, all free, all from the two repositories F-Droid
trusts most (Google's Maven repository and Maven Central). The React Native
app needs about 630 npm packages.

| For | Uses | Licence | Why |
|---|---|---|---|
| Screens | Jetpack Compose + Material 3 (AndroidX) | Apache-2.0 | Android's standard toolkit for new apps, less code than the older XML layouts |
| Map | MapLibre Android (OpenGL build) | BSD-2-Clause | Same map engine as the web app and the React Native app, no API key, OSM tiles as now. Biggest part of the app. Brings OkHttp, Okio, Gson and Timber along (Apache-2.0, Maven Central), which it uses for tiles and logging |
| Background work | kotlinx-coroutines | Apache-2.0 | Comes with Compose anyway |
| Server requests | `HttpURLConnection` + `org.json` | part of Android | About 15 requests; no library needed |
| Login storage | Android Keystore + SharedPreferences | part of Android | The app password is encrypted with a key that never leaves the phone (`androidx.security-crypto` is deprecated, so not that) |
| Location | `LocationManager` | part of Android | Android's own "fused" provider on Android 12+, otherwise GPS + network location. No Google Play services |
| Avatars | initials drawn by the app | part of Android | Like the React Native app; profile pictures could come later |
| Tests | JUnit 4 | EPL-1.0 | Only for unit tests, not in the app |

Not used: Google Play services, Firebase, analytics, crash reporting,
Retrofit/OkHttp, dependency injection frameworks.

All code is written from scratch against Android's documentation. No code is
copied or adapted from other projects. If that ever seems worth it, I'll ask
first.

Expected size: about 10–15 MB per phone, most of it MapLibre's map engine
(an estimate, to be measured in milestone 1). The React Native app is 108 MB
with all four processor types in one APK.

## Technical settings

- **Folder:** `android/` at the top of the repository, next to `companion/`.
  Added to `.nextcloudignore` so it stays out of the server package.
- **Kotlin package:** `de.jannesklee.hereabouts`.
- **Android versions:** from Android 8 (minSdk 26), built against Android 16
  (compileSdk/targetSdk 36). The React Native app starts at Android 7 (24).
  Starting at 8 saves special cases in the background-sharing code, and very
  few phones still run Android 7.
- **Build:** Gradle wrapper, Kotlin build scripts, versions in one catalog
  file. Java 17 bytecode, so it builds with the JDK on F-Droid's build server.
- **Release builds:** shrunk with R8; one APK per processor type
  (arm64-v8a, armeabi-v7a, x86_64), each with its own versionCode, as F-Droid
  usually does it for apps with native libraries.
- **Version:** starts at 0.1.0. Git tags `android-vX.Y.Z`. They don't
  trigger the server release workflow, which only reacts to `v*.*.*`.
- **Texts:** all in `strings.xml` from the start (English), so translations
  can be added later without code changes.
- **F-Droid check from day one:** a script runs F-Droid's own scanner
  (fdroidserver) on `android/`, so a problem shows up when it's introduced,
  not at release time.

## Background sharing: how it works

This is why the app exists, so it gets built and tested first (milestone 2).

1. Turning sharing on asks for location access, then for "Allow all the time"
   (Android 10+, in the system settings), and on Android 13+ for
   notifications (needed to show "Sharing your location…").
2. A foreground service of type "location" runs while sharing. It shows the
   notification, gets a location from `LocationManager` about every 5 seconds,
   and sends it straight to the server: `POST /position` with an account, or
   `POST /guest/{token}` for each switched-on guest link.
3. If the server says a guest link was removed or its group deleted, the
   service switches that link off and stops when none is left. The open
   screen sees the change right away.
4. Swiping the app away doesn't stop the service. After a restart of the
   phone, a boot receiver starts it again if sharing was on.

To check in testing: what happens indoors on a phone without Google services
and without network location (no GPS fix, so no positions; the React Native
app behaves the same), and phones that kill background apps (Samsung,
Xiaomi).

## Milestones

Each one ends with something you can try. Estimated in working sessions like
the ones we've been having.

| # | What | You can then | Sessions |
|---|---|---|---|
| 1 | Project skeleton, F-Droid scanner script, login (browser and app password), encrypted storage | log in to the dev server and to alkione; see the APK size | 1–1.5 |
| 2 | Background sharing with an account | turn sharing on, watch yourself move on the web map; swipe the app away; restart the phone; same on an emulator without Google | 1.5–2 |
| 3 | Groups, map, group settings, create/join, share links | use the app in place of the React Native one on your phone | 2 |
| 4 | Guest mode, invite links from the web page | join as a guest from an invite, get removed, join again | 1.5 |
| 5 | Side-by-side check against the React Native app (`docs/manual-testing.md`), fixes, icon, dark mode | decide whether it replaces the React Native app on Android | 1.5–2 |
| 6 | Ready for F-Droid, **no release**: store texts and screenshots (fastlane), recipe draft for fdroiddata, test build with fdroidserver, docs | release whenever you want | 0.5–1 |

Total: about **8–10 sessions**. Most of your time goes into milestones 2 and
5, testing on real phones.

## Decisions

Answered 2026-11-29: 1, 2, 3, 5 and 6 as recommended. 4: the module was
already committed and **stays**: fewer Google dependencies and endpoints are
preferred wherever nothing larger speaks against it. That preference applies
to the native app too.

1. **Folder `android/`.** Recommended.
2. **From Android 8 (minSdk 26)**, or Android 7 like the React Native app?
   Recommended: 8.
3. **React Native app's Android ID back to `com.hereabouts.companion`**, so
   both apps can be installed side by side and your phone keeps its current
   app and login until you switch. Its iOS ID stays `de.jannesklee.hereabouts`.
   Recommended.
4. **Yesterday's uncommitted Google-free location module in the React Native
   app** (`companion/modules/hereabouts-location/`, adapted from Expo's code,
   hence `LICENSE-expo`): with the native app taking over Android, it's no
   longer needed. Recommended: drop it and go back to expo-location there, so
   the Expo-derived code and the extra licence file go away. The React Native
   app then needs Google services on Android again, which is fine for a
   comparison build. The server change in `src/join.js` stays either way.
5. **Licence AGPL-3.0-or-later** for the new app, as the README says for the
   whole repository. Please confirm.
6. **One mode at a time** (account *or* guest), as now. Recommended for the
   first version; allowing both could come later.

## Later, not in the first version

- A "Stop sharing" button in the notification.
- Join notifications inside the app.
- Account and guest links at the same time.
- Own signing key and reproducible builds (F-Droid checks that your build and
  theirs match).
- A configurable map tile server.
- German and other translations.
