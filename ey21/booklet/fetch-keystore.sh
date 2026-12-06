#!/bin/sh
# Usage: fetch-keystore.sh <ssh-host>   (env SSH overrides the ssh command; read-only on the device)
# Copies the device's trusted developer keystore (cat only, never written back) into keys/ (git-ignored); build.sh signs the jar with it.
case "$1" in ''|-*) echo "usage: $0 <ssh-host>" >&2; exit 1 ;; esac
HOST=$1; SSH=${SSH:-ssh}
HERE=$(cd "$(dirname "$0")" && pwd)
KS=/var/local/java/keystore/developer.keystore
mkdir -p "$HERE/keys" || exit 1
rm -f "$HERE/keys/developer.keystore"
$SSH -q -o ConnectTimeout=5 -- "$HOST" "cat $KS" > "$HERE/keys/developer.keystore" \
  || { rm -f "$HERE/keys/developer.keystore"; echo "fetch failed (ssh down or $KS missing)" >&2; exit 1; }
[ -s "$HERE/keys/developer.keystore" ] || { rm -f "$HERE/keys/developer.keystore"; echo "fetched keystore is empty" >&2; exit 1; }
[ "$(head -c 4 "$HERE/keys/developer.keystore" | od -An -tx1 | tr -d ' \n')" = feedfeed ] \
  || { rm -f "$HERE/keys/developer.keystore"; echo "not a JKS keystore (magic FEEDFEED missing)" >&2; exit 1; }
echo "developer.keystore $(wc -c < "$HERE/keys/developer.keystore") bytes"
