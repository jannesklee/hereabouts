#!/bin/bash
# Builds the native Android app the way F-Droid's build server does, from the
# recipe draft docs/fdroid/de.jannesklee.hereabouts.yml: a fresh clone, F-Droid's
# source scanner, then the Gradle build of one APK. Run it before tagging a
# release to see that F-Droid will be able to build it.
#
# Usage: scripts/fdroid-test-build.sh [abi]    (default: arm64-v8a)
#
# It builds what's in the working tree right now, committed or not: the files
# are copied into a throwaway clone in a temporary folder and committed there
# (your repository isn't touched). The unsigned APK ends up in
# android/build/fdroid/. Needs the fdroidserver environment that
# scripts/fdroid-scan.sh installs, and the Android SDK in ~/Android/Sdk.
#
# Differences to F-Droid's server: no virtual machine, and Gradle comes from
# the Gradle wrapper's download (checked against the SHA-256 in
# android/gradle/wrapper/gradle-wrapper.properties) instead of F-Droid's
# gradlew-fdroid. F-Droid only accepts Gradle versions listed in its
# transparency log (https://gitlab.com/fdroid/gradle-transparency-log).
set -euo pipefail

ABI=${1:-arm64-v8a}
APP=de.jannesklee.hereabouts
REPO=$(cd "$(dirname "$0")/.." && pwd)
VENV=${XDG_CACHE_HOME:-$HOME/.cache}/hereabouts/fdroid-venv
RECIPE=$REPO/docs/fdroid/$APP.yml
export JAVA_HOME=${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk}

if [ ! -x "$VENV/bin/fdroid" ]; then
	echo "fdroidserver missing: run scripts/fdroid-scan.sh once first" >&2
	exit 1
fi

# The recipe's version code for this processor type
CODE=$("$VENV/bin/python3" -I - "$RECIPE" "$ABI" <<'EOF'
import sys
from ruamel.yaml import YAML
recipe = YAML(typ='safe').load(open(sys.argv[1]))
codes = [b['versionCode'] for b in recipe['Builds'] if f'hereabouts.abi={sys.argv[2]}' in b.get('gradleprops', [])]
print(codes[-1] if codes else '')
EOF
)
if [ -z "$CODE" ]; then
	echo "No build for '$ABI' in $RECIPE" >&2
	exit 1
fi

# Gradle as the wrapper downloaded and checked it
VERSION=$(sed -n 's/^distributionUrl=.*gradle-\(.*\)-bin\.zip$/\1/p' "$REPO/android/gradle/wrapper/gradle-wrapper.properties")
(cd "$REPO/android" && ./gradlew --version > /dev/null)
GRADLE=$(ls -d "$HOME"/.gradle/wrapper/dists/gradle-"$VERSION"-bin/*/gradle-"$VERSION"/bin/gradle | head -1)

WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
git_test() { git -c user.name=test -c user.email=test@example.invalid "$@"; }

echo "Copying the working tree into a throwaway clone ..."
git clone -q "$REPO" "$WORK/source"
cd "$REPO"
git ls-files -z --cached --others --exclude-standard | rsync -a --from0 --files-from=- ./ "$WORK/source/"
git ls-files -z --deleted | (cd "$WORK/source" && xargs -0 -r rm -f)
(cd "$WORK/source" && git add -A && git_test commit -q --allow-empty -m "test build")
COMMIT=$(git -C "$WORK/source" rev-parse HEAD)

# A minimal fdroiddata: fdroidserver expects it to be a git repository
mkdir -p "$WORK/fdroiddata/metadata"
cd "$WORK/fdroiddata"
sed -e "s|^Repo: .*|Repo: $WORK/source|" -e "s|^    commit: .*|    commit: $COMMIT|" "$RECIPE" > "metadata/$APP.yml"
printf 'sdk_path: %s\ngradle: %s\n' "$HOME/Android/Sdk" "$GRADLE" > config.yml
chmod 600 config.yml
printf 'build/\ntmp/\nlogs/\nunsigned/\nrepo/\nsrclibs/\nconfig.yml\n' > .gitignore
git init -q && git add metadata .gitignore && git_test commit -q -m "test build"

echo "Building $APP:$CODE ($ABI) with fdroidserver, log in android/build/fdroid/build.log ..."
mkdir -p "$REPO/android/build/fdroid"
if ! "$VENV/bin/fdroid" build -v "$APP:$CODE" > "$REPO/android/build/fdroid/build.log" 2>&1 \
	|| [ ! -f "unsigned/${APP}_$CODE.apk" ]; then
	grep -E "ERROR|CRITICAL|BUILD FAILED" "$REPO/android/build/fdroid/build.log" >&2 || true
	echo "Build failed, see android/build/fdroid/build.log" >&2
	exit 1
fi
grep -E "Removing|problem" "$REPO/android/build/fdroid/build.log" || true
cp "unsigned/${APP}_$CODE.apk" "$REPO/android/build/fdroid/"
echo "Built android/build/fdroid/${APP}_$CODE.apk ($(du -h "unsigned/${APP}_$CODE.apk" | cut -f1))"
