#!/bin/bash
# Sign unsigned Hereabouts Android APKs with the release key and prepare the
# fdroiddata side of a release.
#
# Usage: scripts/sign-android-release.sh <unsigned.apk> <signed.apk> [<unsigned.apk> <signed.apk> ...]
#
# Like scripts/release-appstore.sh for the Nextcloud app: the keystore stays
# GPG-encrypted at rest (encrypted to the Nitrokey's OpenPGP key) and can only
# be decrypted with the Nitrokey PIN. apksigner needs the
# keystore as a file, so it is decrypted to tmpfs (/dev/shm = RAM, never
# disk) and shredded afterwards. One decryption and one password prompt per
# invocation, however many APK pairs are given - each APK still gets its own
# signature (a v2/v3 signature covers the whole APK, and every processor
# type build has different bytes).
#
# What it does, in order (each step prints where it writes):
#   1. decrypts the keystore to a tmpfs temp file (Nitrokey PIN prompt,
#      unless gpg-agent cached it)
#   2. asks for the keystore password once (hidden input, never stored)
#   3. signs every given pair with apksigner (minSdk 26 -> v2/v3 only,
#      one deterministic sign operation per APK)
#   4. checks automatically that all APKs carry the same certificate
#      (fails loudly on mismatch)
#   5. writes AllowedAPKSigningKeys into the fdroiddata recipe
#   6. extracts the signatures into the fdroiddata clone
#      (metadata/<appid>/signatures/<versionCode>/) via `fdroid signatures`
#   7. canonicalizes and validates the recipe (`fdroid rewritemeta`, then
#      `fdroid lint` on exactly what will be committed)
#   8. prints the APK hashes
# Afterwards only git commands remain in the fdroiddata clone:
#   git add metadata/<appid>.yml metadata/<appid>/signatures
#   git commit / git push
#
# Output is kept short: one line per signed APK and per extracted signature
# set, plus info lines naming the files/directories each step writes to.
# Warnings from apksigner and fdroidserver are captured and only shown when
# a command fails - set VERBOSE=1 to see them also on success.
# Steps 5-7 are skipped with a manual hint when the recipe or fdroidserver
# is not found.
#
# Files, each changeable via the env var next to it:
#   ~/.config/hereabouts-android/release.jks.gpg   ANDROID_KEYSTORE_GPG
#       the release keystore, GPG-encrypted to your Nitrokey's OpenPGP key
#   ~/Android/Sdk/build-tools/37.0.0/apksigner       ANDROID_APKSIGNER
#   key alias "hereabouts"                           ANDROID_KEY_ALIAS
#   ~/fdroiddata/metadata/de.jannesklee.hereabouts.yml  FDROID_RECIPE
#       recipe that receives AllowedAPKSigningKeys; its grandparent directory
#       is used as the fdroiddata root for signature extraction
#   ~/.cache/hereabouts/fdroid-venv/bin/fdroid        FDROID_BIN
#   VERBOSE=1                                        show captured logs also on success
set -euo pipefail

keystore_gpg="${ANDROID_KEYSTORE_GPG:-$HOME/.config/hereabouts-android/release.jks.gpg}"
apksigner="${ANDROID_APKSIGNER:-$HOME/Android/Sdk/build-tools/37.0.0/apksigner}"
alias_name="${ANDROID_KEY_ALIAS:-hereabouts}"
recipe="${FDROID_RECIPE:-$HOME/fdroiddata/metadata/de.jannesklee.hereabouts.yml}"
fdroid_bin="${FDROID_BIN:-$HOME/.cache/hereabouts/fdroid-venv/bin/fdroid}"

die() { echo "Error: $*" >&2; exit 1; }
# Show a captured log when VERBOSE=1 (warnings are hidden on success otherwise)
show_log() { [[ -z "${VERBOSE:-}" ]] || cat "$1"; return 0; }

args=("$@")
[[ ${#args[@]} -ge 2 && $(( ${#args[@]} % 2 )) -eq 0 ]] \
	|| die "usage: scripts/sign-android-release.sh <unsigned.apk> <signed.apk> [<unsigned.apk> <signed.apk> ...]"
for ((i = 0; i < ${#args[@]}; i += 2)); do
	[[ -f "${args[i]}" ]] || die "unsigned APK not found: ${args[i]}"
done
[[ -f "$keystore_gpg" ]] || die "encrypted keystore not found: $keystore_gpg"
[[ -x "$apksigner" ]] || die "apksigner not found or not executable: $apksigner (set ANDROID_APKSIGNER)"

echo "info: keystore = $keystore_gpg"
echo "info: recipe   = $recipe"

work="$(mktemp -d /dev/shm/hereabouts-sign.XXXXXX)"
trap 'shred -u "$work/release.jks" 2>/dev/null || true; rm -rf "$work"' EXIT

echo "Decrypting keystore (Nitrokey PIN prompt, unless gpg-agent cached it) ..."
gpg --quiet --decrypt "$keystore_gpg" > "$work/release.jks" \
	|| die "keystore decryption failed - is the Nitrokey plugged in?"

read -r -s -p "Keystore password (chosen at keytool creation, see your password manager): " kspass; echo
[[ -n "$kspass" ]] || die "empty password"
export HEREABOUTS_KS_PASS="$kspass"

fingerprints=()
for ((i = 0; i < ${#args[@]}; i += 2)); do
	in="${args[i]}"; out="${args[i+1]}"
	if ! "$apksigner" sign \
		--ks "$work/release.jks" --ks-key-alias "$alias_name" \
		--ks-pass env:HEREABOUTS_KS_PASS --key-pass env:HEREABOUTS_KS_PASS \
		--out "$out" "$in" 2>"$work/stderr.log"; then
		cat "$work/stderr.log" >&2
		die "signing failed: $in"
	fi
	show_log "$work/stderr.log"
	echo "signed: $out"
	if ! fp="$("$apksigner" verify --print-certs "$out" 2>"$work/stderr.log" | sed -n 's/.*SHA-256 digest: //p' | head -1)"; then
		cat "$work/stderr.log" >&2
		die "verification failed: $out"
	fi
	show_log "$work/stderr.log"
	[[ -n "$fp" ]] || die "could not read certificate fingerprint of $out"
	fingerprints+=("$fp")
done
unset HEREABOUTS_KS_PASS kspass

# All APKs must carry the same certificate - checked automatically
first="${fingerprints[0]}"
for fp in "${fingerprints[@]}"; do
	[[ "$fp" == "$first" ]] \
		|| die "certificate mismatch between APKs: $first vs $fp"
done
echo "certificate identical on all ${#fingerprints[@]} APKs: $first"

if [[ -f "$recipe" ]]; then
	# AllowedAPKSigningKeys into the recipe (replace or insert before Builds:)
	if grep -q '^AllowedAPKSigningKeys:' "$recipe"; then
		sed -i "s|^AllowedAPKSigningKeys:.*|AllowedAPKSigningKeys: $first|" "$recipe"
	else
		sed -i "s|^Builds:|AllowedAPKSigningKeys: $first\n\nBuilds:|" "$recipe"
	fi
	echo "AllowedAPKSigningKeys written to: $recipe"

	# Extract the signatures into the fdroiddata clone
	appid="$(basename "$recipe" .yml)"
	fdroiddata_root="$(dirname "$(dirname "$recipe")")"
	if [[ -x "$fdroid_bin" ]]; then
		echo "info: extracting signatures into $fdroiddata_root/metadata/$appid/signatures/"
		for ((i = 1; i < ${#args[@]}; i += 2)); do
			out="${args[i]}"
			if (cd "$fdroiddata_root" && "$fdroid_bin" signatures "$out") >"$work/sig.log" 2>&1; then
				show_log "$work/sig.log"
				sigdir="$(grep -o "metadata/[^']*/signatures/[0-9]*" "$work/sig.log" | head -1)"
				echo "signatures: ${sigdir:-metadata/$appid/signatures/}"
			else
				cat "$work/sig.log" >&2
				die "signature extraction failed: $out"
			fi
		done
		# Canonicalize first, then lint exactly what will be committed
		if (cd "$fdroiddata_root" && "$fdroid_bin" rewritemeta "$appid") >"$work/rw.log" 2>&1; then
			show_log "$work/rw.log"
			echo "rewritemeta: ok (recipe canonicalized in $fdroiddata_root)"
		else
			cat "$work/rw.log" >&2
			die "rewritemeta failed"
		fi
		echo "lint (in $fdroiddata_root):"
		if ! (cd "$fdroiddata_root" && "$fdroid_bin" lint "$appid") 2>&1; then
			die "lint reported problems - fix them and re-run the script"
		fi
	else
		echo "fdroidserver not found at $fdroid_bin - manual steps in $fdroiddata_root:"
		echo "  fdroid signatures <signed.apk>   (once per APK)"
		echo "  fdroid rewritemeta $appid && fdroid lint $appid"
	fi
else
	echo "recipe not found at $recipe - manual steps:"
	echo "  1. add 'AllowedAPKSigningKeys: $first' to the recipe (top level)"
	echo "  2. cd <fdroiddata> && fdroid signatures <signed.apk>   (once per APK)"
	echo "  3. fdroid rewritemeta <appid> && fdroid lint <appid>"
fi

echo "APK hashes:"
for ((i = 1; i < ${#args[@]}; i += 2)); do
	printf '  %s  %s\n' "$(sha256sum "${args[i]}" | cut -d' ' -f1)" "$(basename "${args[i]}")"
done
