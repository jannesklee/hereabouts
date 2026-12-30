#!/usr/bin/env bash
# Sign a Hereabouts release and publish it in the Nextcloud App Store.
#
# Usage: scripts/release-appstore.sh <version> [--dry-run]
#   version    e.g. 0.2.0. The GitHub release v<version> must exist already:
#              the release workflow creates it when you push the tag.
#   --dry-run  everything except asking for the token and uploading
#
# What it does:
#   1. downloads hereabouts-<version>.tar.gz from that GitHub release, which
#      is the file the App Store will download too
#   2. checks it: one top folder "hereabouts", the right version in
#      appinfo/info.xml, built JavaScript included, at most 20 MB
#   2b. compares it with the local tree (scripts/verify-release.sh), so
#      nothing is signed that differs from what was tested locally
#   3. signs it with your private key. gpg decrypts the key (the Nitrokey
#      asks for its PIN) straight into openssl: the plain key is never written
#      to a file
#   4. checks the signature against your certificate, so a wrong key fails
#      here and not at the App Store
#   5. asks once, then sends the download link and the signature to
#      apps.nextcloud.com, which downloads the file and checks the signature
#
# Files, each can be changed with the environment variable next to it:
#   ~/.nextcloud/certificates/hereabouts.key.gpg   HEREABOUTS_KEY_GPG
#       your private key, encrypted with gpg
#   ~/.nextcloud/certificates/hereabouts.crt       HEREABOUTS_CRT
#       the certificate Nextcloud signed (public, not secret)
#   ~/.nextcloud/certificates/appstore-token.gpg   HEREABOUTS_TOKEN_GPG
#       optional: your App Store API token, encrypted with gpg. Without it
#       the script asks for the token (input hidden).
set -euo pipefail

app=hereabouts
certs="$HOME/.nextcloud/certificates"
key_gpg="${HEREABOUTS_KEY_GPG:-$certs/$app.key.gpg}"
crt="${HEREABOUTS_CRT:-$certs/$app.crt}"
token_gpg="${HEREABOUTS_TOKEN_GPG:-$certs/appstore-token.gpg}"
# Only changed for testing the script against a local fake server
download_base="${HEREABOUTS_DOWNLOAD_BASE:-https://github.com/jannesklee/$app/releases/download}"
api="${HEREABOUTS_APPSTORE_API:-https://apps.nextcloud.com/api/v1/apps/releases}"

die() { echo "Error: $*" >&2; exit 1; }

version="${1:-}"
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] \
	|| die "usage: scripts/release-appstore.sh <version, e.g. 0.2.0> [--dry-run]"
dry_run=false
case "${2:-}" in
	'') ;;
	--dry-run) dry_run=true ;;
	*) die "unknown option: $2" ;;
esac

[[ -f "$key_gpg" ]] || die "encrypted private key not found: $key_gpg"
[[ -f "$crt" ]] || die "certificate not found: $crt"
subject="$(openssl x509 -in "$crt" -noout -subject)" || die "$crt is not a readable certificate"
[[ "$subject" =~ CN\ ?=\ ?$app(,|$) ]] || die "$crt is not the certificate for $app ($subject)"

archive="$app-$version.tar.gz"
url="$download_base/v$version/$archive"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# 1. Download
echo "Downloading $url"
curl -fsSL -o "$work/$archive" "$url" \
	|| die "download failed. Has the GitHub release v$version finished building?"

# 2. Check the archive. (Lists and extracted files go to $work first:
# "tar | grep -q" can fail under pipefail when grep stops reading early.)
tar -tzf "$work/$archive" > "$work/files" || die "$archive is not a readable .tar.gz"
top="$(cut -d/ -f1 "$work/files" | sort -u | tr '\n' ' ')"
[[ "$top" == "$app " ]] || die "the archive must have exactly one top folder '$app', found: $top"
grep -qx "$app/js/$app-main.mjs" "$work/files" \
	|| die "the archive has no built JavaScript ($app/js/$app-main.mjs)"
mkdir "$work/x"
tar -xzf "$work/$archive" -C "$work/x" "$app/appinfo/info.xml"
in_xml="$(sed -n '/<version>/{s|.*<version>\(.*\)</version>.*|\1|p;q}' "$work/x/$app/appinfo/info.xml")"
[[ "$in_xml" == "$version" ]] || die "appinfo/info.xml in the archive says version '$in_xml', not $version"
size="$(stat -c %s "$work/$archive")"
(( size <= 20 * 1024 * 1024 )) || die "the archive is $((size / 1024 / 1024)) MB, the App Store allows 20 MB"
changelog_ok=false
if grep -qx "$app/CHANGELOG.md" "$work/files"; then
	tar -xzf "$work/$archive" -C "$work/x" "$app/CHANGELOG.md"
	# Same heading rule as the App Store's parser: "## 0.2.0 ...", "## [0.2.0]", "## v0.2.0"
	grep -Eq "^## \[?v?${version//./\\.}\]?([^0-9.]|$)" "$work/x/$app/CHANGELOG.md" && changelog_ok=true
fi
$changelog_ok || echo "Warning: CHANGELOG.md has no heading for $version, so the App Store shows no changes for it." >&2
echo "Archive OK: $archive, $((size / 1024)) KB"

# 2b. Compare with the local tree, so nothing is signed unseen. Exits 1 on
# any difference, which stops this script before signing (set -e).
"$(cd "$(dirname "$0")/.." && pwd)/scripts/verify-release.sh" "$version" "$work/$archive"

# 3. Sign. gpg asks for the Nitrokey PIN (or the passphrase of the file).
echo "Signing: gpg will ask to decrypt your key"
openssl dgst -sha512 -sign <(gpg --quiet --decrypt "$key_gpg") \
	-out "$work/signature.bin" "$work/$archive" \
	|| die "signing failed (was the key decrypted?)"

# 4. Verify against the certificate
openssl x509 -in "$crt" -pubkey -noout > "$work/public.pem"
openssl dgst -sha512 -verify "$work/public.pem" -signature "$work/signature.bin" "$work/$archive" >/dev/null 2>&1 \
	|| die "the signature doesn't match $crt: is $key_gpg the key that belongs to this certificate?"
signature="$(openssl base64 -A -in "$work/signature.bin")"
echo "Signature OK (checked against $crt)"

if $dry_run; then
	echo "Dry run: not uploaded. Without --dry-run the App Store would get:"
	echo "  download:  $url"
	echo "  signature: ${signature:0:24}..."
	exit 0
fi

# 5. Upload
if [[ -f "$token_gpg" ]]; then
	token="$(gpg --quiet --decrypt "$token_gpg")"
else
	read -rsp "App Store API token (apps.nextcloud.com, Account, API Token): " token
	echo
fi
[[ -n "$token" ]] || die "no App Store token"

echo
echo "Ready to publish $app $version in the Nextcloud App Store."
echo "  download: $url"
read -rp "Upload now? [y/N] " answer
[[ "$answer" == [yY] ]] || { echo "Not uploaded."; exit 0; }

jq -n --arg download "$url" --arg signature "$signature" \
	'{download: $download, signature: $signature, nightly: false}' > "$work/body.json"
# The token goes to curl on stdin, not on the command line, where other
# programs could see it in the process list.
status="$(printf 'header = "Authorization: Token %s"\n' "$token" \
	| curl -sS --config - -o "$work/response" -w '%{http_code}' \
		-X POST -H 'Content-Type: application/json' \
		--data-binary @"$work/body.json" "$api")" || die "could not reach $api"

case "$status" in
	201) echo "Published $app $version in the App Store." ;;
	200) echo "Updated the existing $app $version release in the App Store." ;;
	*)
		echo "Upload failed (HTTP $status). The App Store said:" >&2
		cat "$work/response" >&2
		echo >&2
		case "$status" in
			400) echo "400: rejected archive, info.xml, or signature, or the app isn't registered yet." >&2 ;;
			401) echo "401: the token is wrong or expired." >&2 ;;
			403) echo "403: this account may not publish $app." >&2 ;;
		esac
		exit 1
		;;
esac
