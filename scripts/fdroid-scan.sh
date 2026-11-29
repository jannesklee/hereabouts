#!/bin/bash
# Runs F-Droid's source scanner (the check every F-Droid build starts with)
# over the native Android app in android/, as F-Droid's build server would see
# it: only files git knows about (committed or new and not ignored), no build
# output. Exits with 1 if the scanner finds a problem.
#
# Usage: scripts/fdroid-scan.sh
#
# The first run installs fdroidserver from PyPI into
# ~/.cache/hereabouts/fdroid-venv (a separate Python environment, nothing
# system-wide).
set -euo pipefail

REPO=$(cd "$(dirname "$0")/.." && pwd)
VENV=${XDG_CACHE_HOME:-$HOME/.cache}/hereabouts/fdroid-venv

if [ ! -x "$VENV/bin/fdroid" ]; then
	echo "Installing fdroidserver into $VENV ..."
	python3 -m venv "$VENV"
	"$VENV/bin/pip" install --quiet fdroidserver
fi

WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
cd "$REPO"
git ls-files -z --cached --others --exclude-standard android \
	| rsync -a --from0 --files-from=- ./ "$WORK/"

"$VENV/bin/python3" -I "$REPO/scripts/fdroid_scan.py" "$WORK/android"
