#!/usr/bin/env bash
# Turns the PNGs of a screenshot run into the pictures README.md and docs/shepit/guide.md show.
#
#   tools/screenshots/compose.sh <directory with the run's PNGs>
#
# Each screen is scaled down and gets round corners and a hairline, so a paper-coloured screen keeps
# its edge on a white page; nothing inside a screen is touched. The two hero pictures put four screens
# side by side on a transparent background, for GitHub's light and dark themes.
# Needs ImageMagick (`convert`). Writes to docs/shepit/screenshots/, replacing what is there.
set -euo pipefail

raw=${1:?usage: compose.sh <directory with the PNGs of a screenshot run>}
root=$(cd "$(dirname "$0")/../.." && pwd)
out="$root/docs/shepit/screenshots"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# The screens the docs use. A run leaves more: debug-*.png, and screens no page shows yet.
screens=(
  welcome first-run-keyboard first-run-permissions first-run-provider first-run-folder-chosen
  first-run-quick-launch-done
  home recording notification lock-screen tile widgets widgets-recording widget-editor
  keyboard keyboard-recording voice-notes home-dark
)

# frame <in> <out> <width> <corner radius>
frame() {
  local width=$3 radius=$4 height
  convert "$1" -resize "${width}x" -strip "$tmp/scaled.png"
  height=$(identify -format '%h' "$tmp/scaled.png")
  convert -size "${width}x${height}" xc:none -fill white \
    -draw "roundrectangle 0,0 $((width - 1)),$((height - 1)) $radius,$radius" "$tmp/mask.png"
  convert "$tmp/scaled.png" "$tmp/mask.png" -alpha off -compose CopyOpacity -composite \
    -compose Over -fill none -stroke 'rgba(120,118,110,0.45)' -strokewidth 2 \
    -draw "roundrectangle 1,1 $((width - 2)),$((height - 2)) $radius,$radius" \
    -define png:compression-level=9 "$2"
}

# hero <out> <screen> <screen> <screen> <screen>: every second screen sits a little lower.
hero() {
  local target=$1 i=0 height args=()
  shift
  for name in "$@"; do
    frame "$raw/$name.png" "$tmp/hero-$i.png" 420 30
    height=$(identify -format '%h' "$tmp/hero-$i.png")
    if (( i % 2 )); then gravity=south; else gravity=north; fi
    convert "$tmp/hero-$i.png" -background none -gravity "$gravity" -extent "420x$((height + 56))" "$tmp/hero-$i.png"
    args+=("$tmp/hero-$i.png")
    i=$((i + 1))
  done
  convert -background none "${args[@]}" +smush 36 -define png:compression-level=9 "$target"
}

mkdir -p "$out"
rm -f "$out"/*.png
missing=0
for name in "${screens[@]}"; do
  if [[ -f "$raw/$name.png" ]]; then
    frame "$raw/$name.png" "$out/$name.png" 720 48
  else
    echo "missing: $name.png" >&2
    missing=1
  fi
done

hero "$out/hero.png" home recording keyboard-recording widgets
hero "$out/hero-dark.png" home-dark recording-dark keyboard-recording-dark widgets

du -ch "$out"/*.png | tail -1
exit "$missing"
