#!/bin/sh
# Usage: fetch-kdk.sh <ssh-host>   (env SSH overrides the ssh command; read-only on the device)
# Copies the Kindlet API jar (compile-time only, not redistributable) into kdk/ next to this script.
case "$1" in ''|-*) echo "usage: $0 <ssh-host>" >&2; exit 1 ;; esac
HOST=$1; SSH=${SSH:-ssh}
HERE=$(cd "$(dirname "$0")" && pwd)
LIB=/opt/amazon/ebook/lib
mkdir -p "$HERE/kdk" || exit 1
rm -f "$HERE"/kdk/Kindlet-*.jar
$SSH -q -- "$HOST" "cd $LIB && tar cf - Kindlet-*.jar" | tar xf - -C "$HERE/kdk" \
  || { echo "fetch failed (ssh down or no Kindlet-*.jar in $LIB)" >&2; exit 1; }
set -- "$HERE"/kdk/Kindlet-*.jar
[ -f "$1" ] || { echo "no Kindlet-*.jar fetched" >&2; exit 1; }
for f in "$@"; do echo "$(basename "$f") $(wc -c < "$f") bytes"; done
