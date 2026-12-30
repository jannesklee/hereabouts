# Hereabouts

> **Status:** Actively developed. The Nextcloud app is available on the [Nextcloud App Store](https://apps.nextcloud.com/apps/hereabouts); the mobile apps are still built from source. Expect some rough edges as it heads toward a first stable release.

A minimal Nextcloud app for live location sharing — the self-hosted alternative to WhatsApp Live Location / Google Family Sharing. No third-party services: map tiles come straight from OpenStreetMap, and everything else — accounts, groups, positions — stays on your own Nextcloud.

## Screenshots

![Share your location](img/screenshot_share.png)
![A group's live map](img/screenshot_groups.png)
![Live viewer](img/screenshot_view.png)
![Live viewer on a phone](img/screenshot.png)

## Features

- **Groups** — invite family/friends into a group via a link; everyone in it can see everyone else's live position on a shared map. Create multiple groups, toggle your visibility per group, remove members, leave a group.
- **Timed share links** — for a quick one-off share instead of a group: create a link (15 min / 1 hr / 4 hr / no expiry), send it to anyone. They open it in a browser, no account needed, and watch your position on a live map until it expires.
- **Guests** — anyone with a group's invite link can join as a guest (just a name, no Nextcloud account) and both share their own position *and* see the rest of the group on a map, from a browser or the companion app.
- **Mobile apps** *(not yet available as downloads — build from source)* — for reliable background location sharing, since browser-based background GPS is limited, especially on iOS: a native Android app ([Android app](#android-app-not-yet-released), Kotlin, meant for F-Droid) and a React Native companion app for Android + iOS ([Companion app](#companion-app-not-yet-released)). Both support logged-in Nextcloud accounts and guest mode (join one or more groups by pasting an invite link).

## AI assistance

Large parts of this project — the server app, the web frontend, the native Android app, the companion app, tests and this documentation — were written with AI coding assistants.

## Data and privacy

Hereabouts stores as little as possible, and all of it stays on your own Nextcloud, in five tables: `hereabouts_groups`, `hereabouts_members`, `hereabouts_positions`, `hereabouts_guests`, `hereabouts_shares`.

- **Positions** — one row per person with their *latest* position only: no history, no movement profiles. A position stops being shown after 15 minutes without an update and is deleted by the hourly cleanup job.
- **Groups, members, guests, share links** — the sharing relationships themselves. Guests are identified by their name within a group; guest entries that are expired, removed or inactive for a day are deleted hourly, as are expired share links.
- **Nothing else leaves your server** — except map tiles, which the browser loads directly from OpenStreetMap: their servers see your IP address and the map area you request. No analytics, no statistics, nothing is sent to the developer.

**Where to look as a human** (for reviewers, admins and the curious):

| What | Where |
|---|---|
| The data model, table by table | `docs/project-notes.md` ("Current DB schema") |
| Exact table definitions | `lib/Migration/` |
| Every read and write query | `lib/Db/` (entity + mapper pairs) |
| What the HTTP endpoints accept and store | `lib/Controller/` (`PositionController`, `GroupController`, `ShareController`) |
| What is deleted, and when | `lib/BackgroundJob/CleanupExpiredGuests.php`; retention constants in `lib/AppInfo/Application.php` |
| What the Android app stores on the phone | login encrypted in the Android Keystore, positions sent straight to your server (`android/`) |

## Known limitations

- **Guests are identified by name alone** — there is no per-guest secret. Anyone who has the group's invite link and knows or guesses the name of a guest who is currently sharing can hand-build requests to read the group's positions without sharing themselves, or to post a position under that guest's name. Members with Nextcloud accounts are not affected — they always appear in the member list, so they cannot watch unseen. Closing this would take a per-guest secret; for now it is a deliberate decision, not an oversight.
- **Small groups only, so far** — the app has only been tested and used with a handful of people per group. No scaling or load tests exist; behavior with many members or many groups is untested.
- **No battery optimization yet** — while sharing, the browser pages re-send the position about every 30 seconds and the mobile apps request GPS about every 5 seconds. Battery use over hours of sharing has not been measured or optimized.

## Requirements

- Nextcloud 33–35

## Installation

**From the Nextcloud App Store (recommended):** open your Nextcloud's *Apps* page, search for **Hereabouts** and install it — or get it from [apps.nextcloud.com/apps/hereabouts](https://apps.nextcloud.com/apps/hereabouts).

**Manual installation:** place the `hereabouts` folder in your Nextcloud `apps/` (or `custom_apps/`) directory and enable it:

```bash
php occ app:enable hereabouts
php occ maintenance:repair
```

The release process is documented in `docs/app-store-release.md`.

## Development

```bash
npm ci
npm run dev        # watch mode
npm run build      # production build
```

Docker dev environment:

```bash
docker compose -f docker-compose.dev.yml up -d
docker exec --user www-data hereabouts-dev php occ app:enable hereabouts
```

Access at http://localhost:8080 (admin / admin123). See `docs/manual-testing.md` for the full manual test workflow and `docs/dev-notes.md` for non-obvious bugs/gotchas already root-caused.

## Mobile

**Browser (PWA):** log into your Nextcloud instance and navigate to Hereabouts — Android (Chrome) and iOS (Safari) will offer an install-to-home-screen prompt automatically; other browsers have an "Add to Home Screen" option in the menu. Good for quick, foreground sharing.

## Android app (not yet released)

A native Android app lives in `android/` (Kotlin, Jetpack Compose, MapLibre), meant for F-Droid: no Google services, works on phones without them. Same two modes as the companion app below (Nextcloud account or guest with invite links), background sharing, groups, map, share links. It is meant to replace the React Native companion on Android. Build: see `AGENTS.md`; F-Droid release: `docs/fdroid-release.md`.

## Companion app (not yet released)

A native Android/iOS app lives in `companion/` (React Native + Expo), for reliable background sharing that a browser tab can't provide. It supports two modes, chosen at setup:

- **Nextcloud login** — sign in with your server URL + username/app password, manage your groups and timed share links, share your position in the background.
- **Guest** — paste one or more invite links to join groups without an account, see the rest of each group on a map.

Verified working end-to-end (including background location) on Android via emulator and native builds; iOS is unbuilt/untested so far. Not yet published to any app store — build from source for now:

```bash
cd companion
npm ci
npx expo run:android   # or run:ios
```

See `docs/dev-notes.md` for the Android dev environment setup (emulator, Metro, common gotchas) and `docs/manual-testing.md` for the manual test workflow.

## License

[AGPL-3.0](LICENSE) — the same license used by Nextcloud itself. Covers the whole repository, including the companion app.
