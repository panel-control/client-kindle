#!/bin/sh
# Usage: tap.sh <ssh-host> <x> <y> [hold-seconds]   (env SSH overrides the ssh command; needs python3 on this host)
# Injects one finger tap into the touchscreen (/dev/input/event0, cyttsp) as if a person touched the panel.
# x/y are screen pixels in portrait orientation (0..757, 0..1023), the same as in a screenshot.sh PNG.
case "$1" in ''|-*) echo "usage: $0 <ssh-host> <x> <y> [hold-seconds]" >&2; exit 1 ;; esac
HOST=$1; X=$2; Y=$3; HOLD=${4:-0.15}; SSH=${SSH:-ssh}
case "$X$Y" in *[!0-9]*|'') echo "x and y must be non-negative integers" >&2; exit 1 ;; esac
[ "$X" -le 757 ] && [ "$Y" -le 1023 ] || { echo "out of screen: 0..757 x 0..1023" >&2; exit 1; }
# struct input_event on 32-bit ARM: timeval (2 x u32, the kernel stamps its own time), u16 type, u16 code, s32 value.
# Multitouch protocol B: slot 0, tracking id, MT and single-touch positions, BTN_TOUCH + BTN_TOOL_FINGER, SYN_REPORT.
ev() { python3 -c '
import struct, sys
x, y, down = int(sys.argv[1]), int(sys.argv[2]), sys.argv[3] == "down"
evs = [(3, 0x2f, 0), (3, 0x39, 1 if down else -1)]
if down: evs += [(3, 0x35, x), (3, 0x36, y), (3, 0, x), (3, 1, y)]
evs += [(1, 0x14a, int(down)), (1, 0x145, int(down)), (0, 0, 0)]
sys.stdout.buffer.write(b"".join(struct.pack("<IIHHi", 0, 0, *e) for e in evs))
' "$X" "$Y" "$1"; }
{ ev down && sleep "$HOLD" && ev up; } | $SSH -q -- "$HOST" 'cat > /dev/input/event0' || { echo "tap failed" >&2; exit 1; }
echo "tapped $X,$Y"
