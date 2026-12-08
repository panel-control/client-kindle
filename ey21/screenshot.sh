#!/bin/sh
# Usage: screenshot.sh <ssh-host> [out.png]   (env SSH overrides the ssh command; needs ImageMagick `magick` on this host)
# Saves what the e-ink panel currently shows as a grayscale PNG (default ./ey21-screen.png). Read-only on the device.
case "$1" in ''|-*) echo "usage: $0 <ssh-host> [out.png]" >&2; exit 1 ;; esac
HOST=$1; OUT=${2:-ey21-screen.png}; SSH=${SSH:-ssh}
RAW=$(mktemp) || exit 1
trap 'rm -f "$RAW"' EXIT
# geometry comes from the device, so a landscape rotation is captured as 1024x758
GEO=$($SSH -q -- "$HOST" '/usr/sbin/fbset | awk "/geometry/{print \$2, \$3, \$6}"; cat /sys/class/graphics/fb0/stride /sys/class/graphics/fb0/pan') \
  || { echo "ssh failed (device asleep or unreachable?)" >&2; exit 1; }
set -- $GEO   # W H BPP STRIDE XOFF,YOFF
[ "$3" = 8 ] || { echo "unexpected framebuffer geometry: $GEO" >&2; exit 1; }
W=$1 H=$2 STRIDE=$4 YOFF=${5#*,}
$SSH -q -- "$HOST" "dd if=/dev/fb0 bs=$STRIDE skip=$YOFF count=$H 2>/dev/null" > "$RAW" \
  && [ "$(wc -c < "$RAW")" -eq $((STRIDE * H)) ] || { echo "framebuffer read failed" >&2; exit 1; }
magick -size "${STRIDE}x$H" -depth 8 "gray:$RAW" -crop "${W}x$H+0+0" +repage "$OUT" || exit 1
echo "$OUT (${W}x$H)"
