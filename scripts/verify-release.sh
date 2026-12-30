#!/bin/bash
# Compares a GitHub-built release tarball with the local tree, so nothing is
# signed unseen. Run it as a one-liner before publishing:
#
#   scripts/verify-release.sh 0.2.1
#
# or let release-appstore.sh call it automatically (it passes its download).
#
# Usage: scripts/verify-release.sh <version> [tarball]
#   version   e.g. 0.2.1; the GitHub release v<version> must exist
#   tarball   optional path to an already downloaded hereabouts-<version>.tar.gz;
#             without it the archive is downloaded from the GitHub release
#
# What it compares (the archive is what the App Store and your users get):
# - File list: the archive must contain exactly the files the local tree
#   produces through .nextcloudignore - the same filter the release workflow
#   uses. Differences mean uncommitted local changes or a stale tag.
# - Contents: everything must match the local tree exactly (PHP, templates,
#   info.xml, ...).
# - js/ and css/ are excluded on both sides: they are gitignored build output.
#   The workflow rebuilds them from the tagged sources, while a local tree
#   accumulates stale chunks from older builds (content-hashed file names),
#   so comparing them would only report false mismatches. The archive is
#   checked to contain freshly built js/ and css/ at all.
#   Limitation: this cannot detect injected build output - that would need a
#   reproducible build compared against the archive.
#
# Exits 1 on any difference; release-appstore.sh then refuses to sign.
set -euo pipefail

app=hereabouts
version="${1:?usage: scripts/verify-release.sh <version> [tarball]}"
repo=$(cd "$(dirname "$0")/.." && pwd)
download_base="${HEREABOUTS_DOWNLOAD_BASE:-https://github.com/jannesklee/$app/releases/download}"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

archive="${2:-}"
if [[ -z "$archive" ]]; then
	archive="$work/$app-$version.tar.gz"
	url="$download_base/v$version/$app-$version.tar.gz"
	echo "Downloading $url"
	curl -fsSL -o "$archive" "$url" \
		|| { echo "Download failed - has the GitHub release v$version finished building?" >&2; exit 1; }
fi

mkdir "$work/x" "$work/local"
tar -xzf "$archive" -C "$work/x"
# Same filter as the release workflow: rsync --exclude-from=.nextcloudignore
rsync -a --exclude-from="$repo/.nextcloudignore" "$repo/" "$work/local/"
# js/ and css/ are gitignored build output (see header) - drop them locally;
# the archive side excludes them in the find/diff commands below.
rm -rf "$work/local/js" "$work/local/css"

fail=0

# 1. File list (relative paths on both sides, build output excluded)
(cd "$work/local" && find . -type f | sort) > "$work/local-files"
(cd "$work/x/$app" && find . -type f -not -path './js/*' -not -path './css/*' | sort) > "$work/archive-files"
if ! diff -u "$work/local-files" "$work/archive-files" > "$work/listdiff"; then
	echo "File list differs (local tree vs archive, js/ and css/ excluded):" >&2
	cat "$work/listdiff" >&2
	fail=1
fi

# Sanity: the archive must contain the freshly built js/ and css/
for d in js css; do
	if ! find "$work/x/$app/$d" -type f 2>/dev/null | grep -q .; then
		echo "Archive contains no built files in $d/ - did the GitHub build fail?" >&2
		fail=1
	fi
done

# 2. Contents, except build output (js/ and css/ can differ between builds)
if ! diff -r -x js -x css "$work/local" "$work/x/$app" > "$work/contentdiff" 2>&1; then
	echo "File contents differ (local tree vs archive, js/ and css/ excluded):" >&2
	head -40 "$work/contentdiff" >&2
	fail=1
fi

if (( fail )); then
	echo >&2
	echo "MISMATCH: the archive differs from the local tree - not signing." >&2
	echo "Differences outside js//css/ mean uncommitted local changes or a stale tag:" >&2
	echo "commit everything before tagging; if you changed things after tagging, move the tag." >&2
	exit 1
fi
echo "OK: archive matches the local tree (file list and contents, built js//css/ excluded)."
