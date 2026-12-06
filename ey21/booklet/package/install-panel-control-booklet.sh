#!/bin/sh
# Runs on the Kindle as the MRPI/OTA update script: copy the booklet into the library.
HERE=$(cd "$(dirname "$0")" && pwd)
SRC="$HERE/panel-control-booklet.azw2"
DST=/mnt/us/documents/panel-control-booklet.azw2
if [ ! -f "$SRC" ]; then echo "panel-control-booklet: $SRC missing"; exit 1; fi
if cp "$SRC" "$DST"; then echo "panel-control-booklet: installed $DST"; else echo "panel-control-booklet: copy to $DST failed"; exit 1; fi
exit 0
