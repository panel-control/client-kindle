#!/bin/sh
# Runs on the Kindle as the MRPI/OTA update script: copy the booklet into the library.
HERE=$(cd "$(dirname "$0")" && pwd)
cp "$HERE/panel-control-booklet.azw2" /mnt/us/documents/panel-control-booklet.azw2
exit 0
