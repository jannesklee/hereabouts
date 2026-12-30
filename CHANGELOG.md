# Changelog

## 0.2.1 – unreleased

First release in the Nextcloud App Store.

### Added
- Link previews in chat apps (WhatsApp, Signal, Telegram, ...): group invites and share links each get their own title, text and image
- "Open in the Hereabouts app" on the invite page on Android, which opens the companion app (it asks before joining). Off by default while the app isn't in any store; an admin turns it on with `occ config:app:set hereabouts app_link --value=true --type=boolean`
- Nextcloud notifications when someone joins a group (member or guest), sent to everyone else in it; clicking one opens the group
- Members can leave a group they don't own ("Leave group" in the group settings, web and companion app)

### Changed
- Guests see the others on the map only while they share their own location there. Someone with the invite link can no longer watch without showing up in the group (for example a removed guest, or a guest who switched sharing off). The companion app says "Turn on sharing to see the others" for such a group. Members with an account are unchanged
- Invite button for each group directly in the group list (web: copies the link; app: opens the Android share menu)
- Companion app: share links and invites are sent with the Android share menu, which also offers "Copy"; a new share link opens it right away
- Simpler, consistent icons: ✕ for removing people and stopping links (instead of a bin), three dots for a group's settings (instead of a gear); the app's emoji buttons are now regular icons
- Stopping a share link asks first
- Group map, guest page and share-link page now use the same full-screen live map
- Redesigned guest sign-up form on the invite page
- New App Store description
- People who stop sending updates count as not sharing after 15 minutes: guests drop out of the group, members stay but their position is hidden
- The guest page names the reason when sharing cannot start (location permission blocked, location switched off on the phone, no GPS fix, page not opened via https) instead of a generic error message

### Fixed
- Chrome and Edge could not share a location from the browser at all: Nextcloud's default Feature-Policy header forbids geolocation on app pages ("geolocation 'none'"). The main and invite pages now allow it for their own origin; the browser still asks for permission. Firefox was unaffected (it ignores the legacy header)
- Opening a revoked or expired share link shows the viewer's "This link is no longer active" message instead of Nextcloud's error page (a page that was already open when the link ended always showed it)
- Security: while you're logged in to Nextcloud, another website can no longer make your browser act in Hereabouts for you (for example delete a group, remove someone, hide your position or send a fake one). These actions use Nextcloud's protection against such requests again
- The group owner can now remove guests (the remove button did nothing for them); a removed guest's open page stops sharing
- Companion app as a guest: when the owner removes you or deletes the group, the app stops sending there, says so in the group list, and stops location updates if nothing else is shared (it used to keep sending every 5 s)

## 0.1.0 – 2026-03-20

### Added
- Timed share links (15 min / 1 hr / 4 hr / no expiry) with live map viewer
- Automatic cleanup of expired share links
