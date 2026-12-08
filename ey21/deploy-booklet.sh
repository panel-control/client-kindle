#!/bin/sh
# Usage: deploy-booklet.sh <ssh-host> [--stage-only]   (env SSH overrides the ssh command)
# Stages booklet/dist/update_panel-control-booklet.bin in /mnt/us/mrpackages/ (sha256 checked), then runs MRPI over SSH
# exactly like ";log mrpi" does, waits for it and for the Kindle UI to come back, and checks the installed .azw2 against the build.
# The Kindle UI restarts during the install (about 1-2 minutes); a running agent is started again, then the booklet is opened. Builds nothing.
case "$1" in ''|-*) echo "usage: $0 <ssh-host> [--stage-only]" >&2; exit 1 ;; esac
HOST=$1; SSH=${SSH:-ssh}; WAIT=${WAIT:-300}; POLL=${POLL:-5}
HERE=$(cd "$(dirname "$0")" && pwd)
BIN=$HERE/booklet/dist/update_panel-control-booklet.bin
AZW=$HERE/booklet/dist/pkg/panel-control-booklet.azw2
DEST=/mnt/us/mrpackages
MRPI=/mnt/us/extensions/MRInstaller
[ -f "$BIN" ] && [ -f "$AZW" ] || { echo "$BIN missing: run 'sh $HERE/booklet/build.sh' first" >&2; exit 1; }
r() { $SSH -q -o ConnectTimeout=10 -- "$HOST" "$@"; }
# MRPI installs every staged .bin and must not run twice: refuse rather than install something we did not build
BUSY=$(r "pgrep -f '[m]rinstaller.sh'; ls $DEST/*.bin 2>/dev/null | grep -v /update_panel-control-booklet.bin") \
  || [ $? = 1 ] || { echo "ssh failed (device asleep or unreachable?)" >&2; exit 1; }
[ -z "$BUSY" ] || { printf 'MRPI is running or other packages are staged, nothing done:\n%s\n' "$BUSY" >&2; exit 1; }
LOCAL=$(sha256sum "$BIN" | cut -d' ' -f1)
r "mkdir -p $DEST && cat > $DEST/update_panel-control-booklet.bin" < "$BIN" || { echo "deploy failed" >&2; exit 1; }
REMOTE=$(r "sha256sum $DEST/update_panel-control-booklet.bin" | cut -d' ' -f1)
[ "$LOCAL" = "$REMOTE" ] || { echo "sha256 mismatch: local $LOCAL, device '$REMOTE'" >&2; exit 1; }
echo "staged update_panel-control-booklet.bin (sha256 $LOCAL ok)"
[ "$2" = --stage-only ] && { echo "next: type ;log mrpi in the Kindle search bar (or KUAL, Helper, Install MR Packages)"; exit 0; }

LOG=$MRPI/log/mrinstaller.log
# the UI restart kills an agent started from KUAL or the booklet: remember it and start it again afterwards
AGENT=$(r 'p=$(cat /tmp/panel-control.pid 2>/dev/null) && kill -0 "$p" 2>/dev/null && echo running')
N=$(r "cat $LOG 2>/dev/null | wc -l") || N=0
# what ";log mrpi" runs; upstart start/stop live in /sbin, which is not on the SSH PATH
r "PATH=/sbin:/usr/sbin:/usr/bin:/bin; sh $MRPI/bin/mrinstaller.sh launch_installer >/dev/null 2>&1 </dev/null &" \
  || { echo "could not start MRPI" >&2; exit 1; }
echo "MRPI started, the Kindle UI restarts now (up to ${WAIT}s)"
t=0; STATE=
while [ $t -lt "$WAIT" ]; do
  sleep "$POLL"; t=$((t + POLL))
  # done = installer gone, GUI job running and the home screen is the active app again
  STATE=$(r "pgrep -f '[m]rinstaller.sh' >/dev/null && echo mrpi; /sbin/status lab126_gui; lipc-get-prop com.lab126.appmgrd activeApp 2>/dev/null" | tr '\n' ' ')
  case "$STATE" in *mrpi*) ;; *start/running*booklet.home*) break ;; esac
done
case "$STATE" in *start/running*booklet.home*) ;; *) echo "timeout after ${WAIT}s, device state: $STATE" >&2; exit 1 ;; esac
WANT=$(sha256sum "$AZW" | cut -d' ' -f1)
GOT=$(r "sha256sum /mnt/us/documents/panel-control-booklet.azw2" | cut -d' ' -f1)
NEW=$(r "L=\$(wc -l < $LOG); n=$N; [ \$L -lt \$n ] && n=0; tail -n +\$((n + 1)) $LOG")  # MRPI gzips the log at 1 MB
if [ "$WANT" != "$GOT" ] || ! printf '%s\n' "$NEW" | grep -q 'Success! :)'; then
  echo "install failed: device .azw2 '$GOT', build $WANT, MRPI log of this run:" >&2
  printf '%s\n' "$NEW" | tail -15 >&2; exit 1
fi
echo "installed panel-control-booklet.azw2 (sha256 ok) after ${t}s, UI is back"
# only if it died, and as the framework user (uid 9000) like the booklet: a root agent is invisible to the booklet's kill -0
if [ "$AGENT" = running ] && [ -z "$(r 'p=$(cat /tmp/panel-control.pid 2>/dev/null) && kill -0 "$p" 2>/dev/null && echo running')" ]; then
  r "su -s /bin/sh framework -c 'sh /mnt/us/extensions/panel-control/bin/start.sh >/dev/null 2>&1 </dev/null'" \
    && echo "agent restarted" || echo "agent restart failed: start it from KUAL" >&2
fi
# open it like a library tap would, so screenshot.sh/tap.sh can go on from here
# after the UI restart the booklet can take a minute to appear (activeApp stays home meanwhile), and a second request while it
# loads shows "Application Error": send exactly one request and wait
r "lipc-set-prop com.lab126.appmgrd start app://com.lab126.booklet.kindlet/mnt/us/documents/panel-control-booklet.azw2"
t=0
while [ $t -lt 120 ]; do
  sleep "$POLL"; t=$((t + POLL))
  case "$(r 'lipc-get-prop com.lab126.appmgrd activeApp')" in *booklet.kindlet*) echo "booklet opened after ${t}s"; exit 0 ;; esac
done
echo "booklet not open after 120s: open it from the library" >&2
