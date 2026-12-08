#!/bin/sh
. "$(dirname "$0")/launch-lib.sh"
# The booklet runs as the framework user and can only stop agents of that user, and a root-owned tmp dir locks that user out
# of the agent's curl config. So a root start (ssh, deploy) clears everything while root, then continues as framework.
if [ "${PANEL_UID:-$(id -u)}" = 0 ] && id "${PANEL_USER:=framework}" >/dev/null 2>&1; then
  kill_strays || exit 1
  rm -rf "$PANEL_TMP" "$PANEL_STATUS" "$PANEL_PID" "$PANEL_PID.lock" "$PANEL_LOG"
  PANEL_UID=$(id -u "$PANEL_USER") exec ${PANEL_SU:-su} -s /bin/sh "$PANEL_USER" -c 'exec sh "$0"' "$BIN/start.sh"
fi
LOCK="$PANEL_PID.lock"
_i=0
while ! mkdir "$LOCK" 2>/dev/null; do
  _i=$((_i+1))
  if [ $_i -gt 6 ]; then rmdir "$LOCK" 2>/dev/null; [ $_i -gt 8 ] && { say "start busy"; exit 1; }; fi
  sleep 1
done
trap 'rmdir "$LOCK" 2>/dev/null' EXIT
pid=$(agent_pid) && { say "Panel Control already running (pid $pid)"; exit 0; }
kill_strays || exit 1   # an agent whose pid file was lost would otherwise run twice
. "$BIN/lib.sh"
why=$(load_config "$PANEL_CONFIG") || { say "Not started: $why"; say "Create config from config.sample"; exit 1; }
rm -rf "$PANEL_TMP" "$PANEL_STATUS" "$PANEL_PID" "$PANEL_LOG"
# the agent writes its own pid to $PANEL_PID: on BusyBox `sh agent.sh &` makes $! a forked wrapper, not the agent
export PANEL_PID PANEL_CONFIG PANEL_STATUS PANEL_TMP PANEL_LOG
sh "$AGENT" >/dev/null 2>&1 &
_i=0
while { [ ! -s "$PANEL_STATUS" ] || [ ! -s "$PANEL_PID" ]; } && [ $_i -lt 3 ]; do sleep 1; _i=$((_i+1)); done
st=$(sed -n 's/^state=//p' "$PANEL_STATUS" 2>/dev/null)
say "Panel Control started: ${st:-no status yet}"
