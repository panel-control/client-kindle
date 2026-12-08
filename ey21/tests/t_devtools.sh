#!/bin/sh
# tap.sh and screenshot.sh with an ssh stub (no device needed).
here=$(cd "$(dirname "$0")" && pwd)
T=$(mktemp -d); FAILS=0
trap 'rm -rf "$T"' EXIT
ok() { _n=$1; shift; "$@" >/dev/null 2>&1 || { FAILS=$((FAILS+1)); echo "FAIL $_n"; }; }

# tap: stub stores what would be written to /dev/input/event0
printf '#!/bin/sh\ncat > "%s/ev.bin"\n' "$T" > "$T/ssh"; chmod +x "$T/ssh"
SSH="$T/ssh" sh "$here/../tap.sh" dev 300 700 0 >/dev/null
ok tap_event_count test "$(wc -c < "$T/ev.bin")" -eq $((14 * 16))
# third event: ABS_MT_POSITION_X (type 3, code 0x35) = 300 (0x12c)
ok tap_x_event test "$(dd if="$T/ev.bin" bs=16 skip=2 count=1 2>/dev/null | hexdump -v -e '16/1 "%02x"')" = 0000000000000000030035002c010000
# down events end with SYN, up starts with slot 0 then tracking id -1
ok tap_release test "$(dd if="$T/ev.bin" bs=16 skip=10 count=1 2>/dev/null | hexdump -v -e '16/1 "%02x"')" = 000000000000000003003900ffffffff
rm -f "$T/ev.bin"
SSH="$T/ssh" sh "$here/../tap.sh" dev 758 0 >/dev/null 2>&1; ok tap_rejects_offscreen test $? -ne 0
SSH="$T/ssh" sh "$here/../tap.sh" dev 1x 2 >/dev/null 2>&1; ok tap_rejects_non_number test $? -ne 0
ok tap_sends_nothing_on_bad_input test ! -e "$T/ev.bin"

# screenshot: 4x3 visible, stride 6, second buffer (yoffset 3); visible pixels 0x80, padding 0xff
cat > "$T/ssh" <<'EOT'
#!/bin/sh
case "$4" in
  *fbset*) printf '4 3 8\n6\n0,3\n' ;;
  *"skip=3 count=3"*) for r in 1 2 3; do printf '\200\200\200\200\377\377'; done ;;
  *) exit 1 ;;
esac
EOT
if command -v magick >/dev/null; then
  SSH="$T/ssh" sh "$here/../screenshot.sh" dev "$T/s.png" >/dev/null
  ok shot_size test "$(magick identify -format '%wx%h' "$T/s.png")" = 4x3
  ok shot_crops_padding test "$(magick "$T/s.png" -format '%[fx:maxima.r*255]' info:)" = 128
else echo "skip screenshot (no magick)"; fi

[ $FAILS = 0 ] && echo "devtools ok" || { echo "$FAILS failures"; exit 1; }
