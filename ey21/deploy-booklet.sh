#!/bin/sh
# Usage: deploy-booklet.sh <ssh-host>   (env SSH overrides the ssh command)
# Stages booklet/dist/update_panel-control-booklet.bin in /mnt/us/mrpackages/ and checks its sha256. Builds nothing, writes nothing else on the device.
case "$1" in ''|-*) echo "usage: $0 <ssh-host>" >&2; exit 1 ;; esac
HOST=$1; SSH=${SSH:-ssh}
HERE=$(cd "$(dirname "$0")" && pwd)
BIN=$HERE/booklet/dist/update_panel-control-booklet.bin
DEST=/mnt/us/mrpackages
[ -f "$BIN" ] || { echo "$BIN missing: run 'sh $HERE/booklet/build.sh' first" >&2; exit 1; }
LOCAL=$(sha256sum "$BIN" | cut -d' ' -f1)
$SSH -q -- "$HOST" "mkdir -p $DEST && cat > $DEST/update_panel-control-booklet.bin" < "$BIN" || { echo "deploy failed" >&2; exit 1; }
REMOTE=$($SSH -q -- "$HOST" "sha256sum $DEST/update_panel-control-booklet.bin" | cut -d' ' -f1)
[ "$LOCAL" = "$REMOTE" ] || { echo "sha256 mismatch: local $LOCAL, device '$REMOTE'" >&2; exit 1; }
echo "staged update_panel-control-booklet.bin in $HOST:$DEST (sha256 $LOCAL ok)"
echo "next: type ;log mrpi in the Kindle search bar (or KUAL, Helper, Install MR Packages), then open Panel Control from the library"
