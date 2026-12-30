#!/usr/bin/env bash
# Smoke test of Hereabouts on the fresh Nextcloud containers from
# docker-compose.compat.yml. Talks only to those local containers.
#
#   scripts/compat-test.sh          # Nextcloud 33, 34 and 35
#   scripts/compat-test.sh 33       # just one
#
# Checks that the app enables; the main page, invite page and share-link page
# load; members and guests can send positions and see each other; a second
# user can join and the owner gets notifications; the owner can remove a
# guest; "Open in the Hereabouts app" follows the app_link setting; the
# background job runs; and nextcloud.log has no errors from the app.
# Can be run again on the same containers.

set -uo pipefail

VERSIONS=("$@")
[ ${#VERSIONS[@]} -eq 0 ] && VERSIONS=(33 34 35)

BOB_PASS='Hb-test-7Qx2-pass'
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
fails=0

ok()   { printf '  \e[32mok\e[0m    %s\n' "$1"; }
info() { printf '  \e[33minfo\e[0m  %s\n' "$1"; }
fail() {
	printf '  \e[31mFAIL\e[0m  %s\n' "$1"
	if [ -n "${2:-}" ]; then printf '        %s\n' "$2"; fi
	fails=$((fails + 1))
}

# check <expected HTTP status> <what> <curl args...>
# The response body is kept in $TMP/body for the checks after it.
check() {
	local want=$1 what=$2 got
	shift 2
	got=$(curl -s -o "$TMP/body" -w '%{http_code}' "$@")
	if [ "$got" = "$want" ]; then
		ok "$what"
		return 0
	fi
	fail "$what (HTTP $got, expected $want)" "$(head -c 300 "$TMP/body")"
	return 1
}

# requesttoken: Nextcloud's CSRF token from the last body (the <head> of a page)
requesttoken() { grep -o 'data-requesttoken="[^"]*"' "$TMP/body" | head -1 | cut -d'"' -f2; }

# json <jq expression> <what>: passes if the expression is true for the last body
json() {
	if jq -e "$1" "$TMP/body" >/dev/null 2>&1; then ok "$2"; else fail "$2" "$(head -c 300 "$TMP/body")"; fi
}
# contains / lacks <text> <what>: looks for plain text in the last body
contains() { if grep -qF "$1" "$TMP/body"; then ok "$2"; else fail "$2"; fi; }
lacks()    { if grep -qF "$1" "$TMP/body"; then fail "$2"; else ok "$2"; fi; }

run_one() {
	local v=$1
	local C="hereabouts-nc$v" B="http://localhost:80$v"
	local APP="$B/index.php/apps/hereabouts"
	local ADMIN=(-u admin:admin123 -H 'OCS-APIRequest: true')
	local BOB=(-u "bob:$BOB_PASS" -H 'OCS-APIRequest: true')
	local GUEST="Testguest$(date +%s)"
	occ() { docker exec -u www-data "$C" php occ "$@"; }

	echo
	echo "== Nextcloud $v ($B)"

	local i
	for i in $(seq 60); do
		curl -s "$B/status.php" | grep -q '"installed":true' && break
		sleep 3
	done
	if ! curl -s "$B/status.php" | grep -q '"installed":true'; then
		fail "Nextcloud $v isn't installed after 3 minutes (docker logs $C)"
		return
	fi
	ok "Nextcloud $(curl -s "$B/status.php" | jq -r .versionstring) is up"

	local out
	if out=$(occ app:enable hereabouts 2>&1); then ok "app:enable hereabouts"; else fail "app:enable hereabouts" "$out"; return; fi
	# Apache caches the list of enabled apps for a while, and occ (command
	# line) can't clear that cache: right after app:enable, the app's URLs
	# answer 404 for a bit
	local code
	for i in $(seq 60); do
		code=$(curl -s -o /dev/null -w '%{http_code}' "${ADMIN[@]}" "$APP/api/groups")
		[ "$code" != 404 ] && break
		sleep 2
	done
	if [ "$code" = 404 ]; then fail "the app's URLs still answer 404 two minutes after app:enable"; return; fi
	docker exec -u www-data -e OC_PASS="$BOB_PASS" "$C" php occ user:add --password-from-env bob >/dev/null 2>&1

	# Admin: main page (creates the admin's first group), group list, position
	if check 200 "main page" "${ADMIN[@]}" "$APP/"; then
		contains 'hereabouts-main' "  main page loads the app's script"
	fi
	check 200 "group list" "${ADMIN[@]}" "$APP/api/groups" || return
	local GID TOKEN
	GID=$(jq -r '.groups[0].id' "$TMP/body")
	TOKEN=$(jq -r '.groups[0].token' "$TMP/body")
	if [ "$GID" = null ]; then fail "no group was created for admin"; return; fi
	ok "  admin has a group (id $GID)"
	check 200 "admin sends a position" "${ADMIN[@]}" -X POST -d lat=52.52 -d lon=13.40 -d acc=10 "$APP/position"

	# Invite page and the app_link setting
	if check 200 "invite page (no login)" "$APP/join/$TOKEN"; then
		lacks 'ls-open-app' "  no 'Open in the Hereabouts app' while app_link is off"
	fi
	# Chromium refuses the browser location API when the Feature-Policy
	# header says geolocation 'none' (Nextcloud's default) - our pages must
	# opt in, or sharing from Chrome/Edge cannot work.
	if curl -s -D - -o /dev/null "$APP/join/$TOKEN" | grep -qi "geolocation 'none'"; then
		fail "invite page blocks browser geolocation (Feature-Policy header)"
	else
		ok "invite page allows browser geolocation (Feature-Policy header)"
	fi
	# The web server's config cache takes a few seconds to see a value set by occ
	occ config:app:set hereabouts app_link --value=true --type=boolean >/dev/null
	for i in $(seq 15); do
		curl -s "$APP/join/$TOKEN" | grep -qF 'ls-open-app' && break
		sleep 2
	done
	if check 200 "invite page with app_link on" "$APP/join/$TOKEN"; then
		contains 'ls-open-app' "  'Open in the Hereabouts app' is there"
	fi
	occ config:app:delete hereabouts app_link >/dev/null

	# Guest joins by sending a position, then sees the group
	check 200 "guest sends a position" -X POST -d "name=$GUEST" -d lat=52.50 -d lon=13.38 "$APP/guest/$TOKEN"
	if check 200 "guest asks for the group's positions" "$APP/guest/$TOKEN/positions?name=$GUEST"; then
		json 'any(.[]; .userId == "admin" and .hasPosition)' "  guest sees admin on the map"
	fi
	check 403 "someone who isn't sharing can't see the group" "$APP/guest/$TOKEN/positions?name=Nobody"

	# Second user joins in the browser: logged in through the login form, so
	# the session cookie goes along with every request. Without Nextcloud's
	# CSRF token, a request must be refused: that's what a request another
	# website makes the browser send looks like.
	local JAR="$TMP/bob-$v.cookies" RT
	local WEB=(-c "$JAR" -b "$JAR")
	rm -f "$JAR"
	curl -s -o "$TMP/body" "${WEB[@]}" "$B/index.php/login"
	RT=$(requesttoken)
	# (Nextcloud refuses a login POST without the Origin header a browser sends)
	curl -s -o /dev/null "${WEB[@]}" -H "Origin: $B" -X POST --data-urlencode user=bob --data-urlencode "password=$BOB_PASS" --data-urlencode "requesttoken=$RT" "$B/index.php/login"
	if check 200 "bob logs in through the login form" "${WEB[@]}" "$APP/api/groups"; then
		if check 200 "bob opens the invite page" "${WEB[@]}" "$APP/join/$TOKEN"; then
			RT=$(requesttoken)
			if [ -n "$RT" ]; then ok "  the page has a CSRF token for the Join button"; else fail "  the invite page has no CSRF token"; fi
			check 412 "another website can't make bob join (cookie, no token)" "${WEB[@]}" -X POST "$APP/join/$TOKEN/accept"
			check 200 "bob joins from the invite page (cookie + token)" "${WEB[@]}" -H "requesttoken: $RT" -X POST "$APP/join/$TOKEN/accept"
			check 412 "another website can't hide bob's position (cookie, no token)" "${WEB[@]}" -X POST "$APP/group/$GID/visibility?visible=1"
			check 412 "another website can't post a position for bob (cookie, no token)" "${WEB[@]}" -X POST -d lat=1 -d lon=1 "$APP/position"
			check 200 "bob's own page can change his visibility (cookie + token)" "${WEB[@]}" -H "requesttoken: $RT" -X POST "$APP/group/$GID/visibility?visible=1"
		fi
	fi

	# Second user joins with the companion app (app password, OCS-APIRequest header)
	check 200 "bob accepts the invite (companion app)" "${BOB[@]}" -X POST "$APP/join/$TOKEN/accept"
	local GUEST_ID=null
	if check 200 "admin asks for the group's positions" "${ADMIN[@]}" "$APP/group/$GID/positions"; then
		json 'any(.[]; .userId == "bob")' "  bob is a member"
		json 'any(.[]; .type == "guest" and .hasPosition)' "  the guest is on the map"
		GUEST_ID=$(jq -r --arg n "$GUEST" '.[] | select(.type == "guest" and .displayName == $n) | .userId' "$TMP/body")
	fi
	if check 200 "admin's notifications" "${ADMIN[@]}" -H 'Accept: application/json' "$B/ocs/v2.php/apps/notifications/api/v2/notifications"; then
		json '[.ocs.data[] | select(.app == "hereabouts")] | length >= 2' "  admin was told about the guest and bob joining"
	fi

	# Share link
	local STOK=null
	if check 200 "admin creates a share link" "${ADMIN[@]}" -X POST -d duration=15 "$APP/share"; then
		STOK=$(jq -r .token "$TMP/body")
	fi
	if [ "$STOK" != null ]; then
		check 200 "share-link page (no login)" "$APP/view/$STOK"
		check 200 "share-link position (no login)" "$APP/view/$STOK/position"
	fi

	# Owner removes the guest, bob leaves
	if [ -n "$GUEST_ID" ] && [ "$GUEST_ID" != null ]; then
		check 200 "owner removes the guest" "${ADMIN[@]}" -X POST "$APP/group/$GID/members/$GUEST_ID/remove"
		check 403 "removed guest's next update is refused" -X POST -d "name=$GUEST" -d lat=1 -d lon=1 "$APP/guest/$TOKEN"
		check 403 "removed guest can't see the group" "$APP/guest/$TOKEN/positions?name=$GUEST"
	else
		fail "couldn't find the guest's id, skipped removing"
	fi
	check 200 "bob leaves the group" "${BOB[@]}" -X POST "$APP/group/$GID/leave"

	# Background job
	local JOB
	JOB=$(occ background-job:list --class='OCA\Hereabouts\BackgroundJob\CleanupExpiredGuests' --output=json 2>/dev/null | jq -r '.[0].id // empty' 2>/dev/null)
	if [ -z "$JOB" ]; then
		fail "background job CleanupExpiredGuests isn't registered"
	elif out=$(occ background-job:execute "$JOB" --force-execute 2>&1); then
		ok "background job CleanupExpiredGuests runs"
	else
		fail "background job CleanupExpiredGuests" "$(echo "$out" | tail -3)"
	fi

	# nextcloud.log: errors (level 3+) that mention the app fail the test,
	# warnings are only shown
	docker exec "$C" cat /var/www/html/data/nextcloud.log 2>/dev/null | grep -i hereabouts >"$TMP/log"
	local errors warnings
	errors=$(jq -r 'select(.level >= 3) | .message' "$TMP/log" 2>/dev/null | sort | uniq -c)
	warnings=$(jq -r 'select(.level == 2) | .message' "$TMP/log" 2>/dev/null | sort | uniq -c)
	if [ -z "$errors" ]; then ok "no errors from Hereabouts in nextcloud.log"; else fail "errors in nextcloud.log" "$errors"; fi
	if [ -n "$warnings" ]; then info "warnings in nextcloud.log:"; echo "$warnings" | sed 's/^/        /'; fi
}

for v in "${VERSIONS[@]}"; do
	run_one "$v"
done

echo
if [ "$fails" -eq 0 ]; then echo "All checks passed."; else echo "$fails check(s) failed."; fi
[ "$fails" -eq 0 ]
