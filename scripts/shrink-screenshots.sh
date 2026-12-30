#!/bin/bash
# Shrinks the app store screenshots in img/ below the Nextcloud App Store's
# 2 MB per-image limit, in place. The originals stay recoverable through git.
#
# Usage: scripts/shrink-screenshots.sh [image ...]
# Without arguments, processes the three store screenshots in img/.
#
# How it shrinks:
# - Images with real transparency (rounded corners, shadows) keep their size
#   and alpha channel; only the colours are reduced (PIL, FASTOCTREE).
# - Opaque images are resized to at most 2560 px wide and reduced to 255
#   colours (ImageMagick). Map screenshots compress poorly, so the colour
#   reduction is what brings them under the limit.
#
# Needs ImageMagick (magick) and Python 3 with Pillow.
set -euo pipefail

REPO=$(cd "$(dirname "$0")/.." && pwd)
LIMIT=2000000

if [ $# -gt 0 ]; then
	FILES=("$@")
else
	FILES=("$REPO/img/screenshot.png" "$REPO/img/screenshot_share.png" "$REPO/img/screenshot_view.png")
fi

for f in "${FILES[@]}"; do
	if [ ! -f "$f" ]; then
		echo "SKIP $f (not found)"
		continue
	fi
	before=$(stat -c %s "$f")

	# Meaningful transparency: any pixel not fully opaque.
	alpha_min=$(magick "$f" -alpha extract -format "%[fx:minima*255]" info:)
	if [ "$alpha_min" -lt 255 ]; then
		python3 - "$f" <<'EOF'
import sys
from PIL import Image
path = sys.argv[1]
im = Image.open(path).convert('RGBA')
im.quantize(colors=256, method=Image.FASTOCTREE).save(path, optimize=True)
EOF
	else
		magick "$f" -alpha off -resize '2560x>' -strip -colors 255 \
			-define png:compression-level=9 "$f"
	fi

	after=$(stat -c %s "$f")
	if [ "$after" -ge "$LIMIT" ]; then
		echo "FAIL $f: $before -> $after bytes, still over the 2 MB limit"
		exit 1
	fi
	echo "OK   $f: $before -> $after bytes"
done
