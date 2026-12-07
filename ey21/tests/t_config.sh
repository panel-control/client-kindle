#!/bin/sh
# load_config against the contract's golden config fixtures (contract/config-file.md)
here=$(cd "$(dirname "$0")" && pwd)
FIX="$here/../../../contract/config-fixtures"
. "$here/../panel-control/bin/lib.sh" || exit 1
PATH="$here/stubs/busybox-tr:$PATH"
FAILS=0; N=0
for c in "$FIX"/*.conf; do
  n=$(basename "$c" .conf); N=$((N+1))
  if load_config "$c" >/dev/null; then
    act="url=$CFG_URL
token=$CFG_TOKEN
device_name=$CFG_NAME
send_serial=${CFG_SERIAL:-0}"
  else act=invalid; fi
  exp=$(cat "$FIX/$n.expected")
  if [ "$act" != "$exp" ]; then FAILS=$((FAILS+1)); printf 'FAIL %s\n  expected: [%s]\n  actual:   [%s]\n' "$n" "$exp" "$act"; fi
done
[ $N -gt 0 ] || { echo "no fixtures"; exit 1; }
echo "t_config: $N fixtures, $FAILS failed"
[ $FAILS = 0 ]
