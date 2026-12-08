#!/bin/sh
# Usage: keep-awake.sh <ssh-host> on|off   (env SSH overrides the ssh command)
# Stops the Kindle from locking and suspending by itself (powerd preventScreenSaver), for development and testing sessions.
# Turn it off when done: with "on" the device never sleeps. HA's keep_awake switch and the Sleep button change the same value.
case "$1" in ''|-*) echo "usage: $0 <ssh-host> on|off" >&2; exit 1 ;; esac
case "$2" in on) V=1 ;; off) V=0 ;; *) echo "usage: $0 <ssh-host> on|off" >&2; exit 1 ;; esac
GOT=$(${SSH:-ssh} -q -o ConnectTimeout=10 -- "$1" "lipc-set-prop com.lab126.powerd preventScreenSaver $V; lipc-get-prop com.lab126.powerd preventScreenSaver") \
  || { echo "ssh failed (device asleep? press the power button)" >&2; exit 1; }
[ "$GOT" = "$V" ] || { echo "preventScreenSaver reads '$GOT', expected $V" >&2; exit 1; }
echo "keep-awake $2"
