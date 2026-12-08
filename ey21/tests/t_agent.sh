#!/bin/sh
# Agent loop against the reference server (../server-reference, installed in .venv: PATH=.venv/bin:$PATH).
# Scripted faults the real server cannot produce come from "panel_control_server fault" (see its README).
here=$(cd "$(dirname "$0")" && pwd)
AGENT="$here/../panel-control/bin/agent.sh"
T=$(mktemp -d); MOCK_PID=; AGENT_PID=; TOKEN=; CFG_TOKEN=
FAILS=0; N=0
kill_tree() { for _c in $(pgrep -P "$1" 2>/dev/null); do kill_tree "$_c"; done; kill "$1" 2>/dev/null; }
kill_agent() { [ -n "$AGENT_PID" ] || return 0; kill -STOP "$AGENT_PID" 2>/dev/null; kill_tree "$AGENT_PID"; kill -CONT "$AGENT_PID" 2>/dev/null; }
cleanup() { kill_agent; [ -n "$MOCK_PID" ] && kill "$MOCK_PID" 2>/dev/null; rm -rf "$T"; }
trap cleanup EXIT
check() { N=$((N+1)); _n=$1; shift; if ! "$@" >/dev/null 2>&1; then FAILS=$((FAILS+1)); echo "FAIL $_n"; [ -f "$LOG" ] && sed 's/^/    log: /' "$LOG" | head -20; fi; }
cnt() { grep -c -e "$1" "$LOG" 2>/dev/null || true; }
has() { grep -q -e "$1" "$LOG"; }
hasnt() { ! grep -q -e "$1" "$LOG"; }
ge() { [ "$1" -ge "$2" ]; }
eq() { [ "$1" = "$2" ]; }
statusHas() { grep -q -e "$1" "$STATUS"; }
wait_for() { # <grep pattern in $LOG> <secs>
  _i=0; while [ $_i -lt $(($2*10)) ]; do grep -q -e "$1" "$LOG" 2>/dev/null && return 0; sleep 0.1; _i=$((_i+1)); done; return 1; }
wait_status() { _i=0; while [ $_i -lt $(($2*10)) ]; do grep -q -e "$1" "$STATUS" 2>/dev/null && return 0; sleep 0.1; _i=$((_i+1)); done; return 1; }

# pieces for scenarios (server side): mk <enabled ids>; fl <endpoint> <json fault list>; fh <json fault entries before the hello timing patch>
HELLO_PATCH='{"heartbeat_s":2,"poll_wait_s":1}'
mk() { ENABLED=$1; }
fl() { printf '%s %s\n' "$1" "$2" >> "$D/faults"; }
fh() { HELLO_PRE=$1; }
PCS() { python3 -m panel_control_server --server "http://127.0.0.1:$PORT" "$@"; }

begin() { # <name>: new case dir, exports env for the agent
  D="$T/$1"; mkdir -p "$D/fake"; LOG="$D/log"; STATUS="$D/status"; : > "$LOG"
  export FAKE_DIR="$D/fake" PANEL_STATUS="$STATUS" PANEL_TMP="$D/tmp" PANEL_CONFIG="$D/config" \
    PANEL_LOG="$D/panel.log" PANEL_DISPLAY_FLAG="$D/display.on" PANEL_DISPLAY_MIN=1 \
    DEVICE_LAYER="$here/fake_device.sh" PANEL_BACKOFF_BASE=1 PANEL_LOCKOUT_WAIT=2 PANEL_AUTH_WAIT=30 \
    PROC_ROOT="$D/proc" PANEL_DEVICE_ID="$D/device.id"
  mkdir -p "$D/proc/sys/kernel/random"; cp "$here/fixtures/proc/sys/kernel/random/uuid" "$D/proc/sys/kernel/random/uuid"
  unset FAKE_FAIL_GET; : > "$D/faults"; ENABLED=brightness; HELLO_PRE=; HELLO_PATCH='{"heartbeat_s":2,"poll_wait_s":1}'; CFG_TOKEN=
}
start_srv() { # fresh state file, free port, paired entry e1 -> $PORT $TOKEN
  PORT=$(python3 -c 'import socket;s=socket.socket();s.bind(("127.0.0.1",0));print(s.getsockname()[1])'); rm -f "$D/state.json"
  python3 -m panel_control_server run --host 127.0.0.1 --port "$PORT" --state "$D/state.json" --request-log "$LOG" >"$D/srv.out" 2>&1 & MOCK_PID=$!
  _i=0; while ! PCS devices >/dev/null 2>&1 && [ $_i -lt 100 ]; do sleep 0.1; _i=$((_i+1)); done
  TOKEN=$(PCS pair | sed -n 's/^token=//p')
  PCS enable e1 $ENABLED >/dev/null
  PCS fault hello "[${HELLO_PRE:+$HELLO_PRE,}{\"patch\":$HELLO_PATCH,\"times\":null}]" >/dev/null
  while read -r _ep _js; do [ -n "$_ep" ] && PCS fault "$_ep" "$_js" >/dev/null; done < "$D/faults"
}
write_cfg() { printf 'url = http://127.0.0.1:%s/\ntoken = %s\n%s' "$PORT" "${CFG_TOKEN:-$TOKEN}" "$1" > "$PANEL_CONFIG"; }
start_agent() { sh "$AGENT" >"$D/agent.out" 2>&1 & AGENT_PID=$!; }
stop_all() {
  kill_agent; [ -n "$MOCK_PID" ] && kill "$MOCK_PID" 2>/dev/null
  wait 2>/dev/null; AGENT_PID=; MOCK_PID=; }
run() { start_srv; write_cfg "$1"; start_agent; }  # <extra config lines>
alive() { kill -0 "$AGENT_PID" 2>/dev/null; }
before() { # line number of first match
  grep -n -e "$1" "$LOG" | head -n 1 | cut -d: -f1; }
lt() { [ -n "$1" ] && [ -n "$2" ] && [ "$1" -lt "$2" ]; }

test_hello_then_state() {
  begin hello_state; mk brightness; run
  wait_for '^POST .*/state ' 6; wait_for '^GET .*/commands?wait=' 3
  check hello_first eq "$(head -n 1 "$LOG" | cut -c1-4)" POST
  check hello_path has "^POST /api/panel_control/hello auth=Bearer $TOKEN body="
  check hello_before_state lt "$(before '/hello ')" "$(before '/state ')"
  check status_running statusHas '^state=running'
  check status_version statusHas '^agent_version=0.3.1'
  check status_contact statusHas '^last_contact=[0-9]'
  check commands_after_state has '^GET /api/panel_control/commands?wait='
  stop_all
}
test_hello_body_has_catalog_ids_only_and_no_warmth() {
  begin hello_body; mk brightness; run; wait_for '/hello ' 5
  check hello_ids has 'body={"contract":2,"agent_version":"0.3.1","device":{"manufacturer":"Amazon".*"capabilities":\[{"id":"brightness"},{"id":"battery_level"},{"id":"cpu_load"},{"id":"refresh_screen"},{"id":"sleep"},{"id":"clock_offset"}\]}'
  check no_warmth hasnt warmth
  check no_serial hasnt serial_number
  stop_all
}
test_state_only_enabled_ids() {
  begin only_enabled; mk brightness; run; wait_for '/state ' 6
  check only_brightness has '/state .*"values":{"brightness":10}'
  check no_battery hasnt '/state .*battery_level'
  check no_cpu hasnt '/state .*cpu_load'
  stop_all
}
test_state_includes_time_and_not_virtual_or_write_only() {
  begin time_virtual; mk "brightness battery_level cpu_load refresh_screen clock_offset"; run; wait_for '/state .*battery_level' 6
  check has_time has '/state .*body={"time":[0-9]\{9,\},"values":{'
  check no_clock_offset hasnt '/state .*clock_offset'
  check no_refresh hasnt '/state .*refresh_screen'
  stop_all
}
test_interval_respected() {
  begin interval; mk cpu_load; run; wait_for '/state .*cpu_load' 6
  sleep 4
  check once eq "$(cnt '/state .*cpu_load')" 1
  check heartbeats ge "$(cnt 'POST .*/state ')" 2
  stop_all
}
test_sleep_command_press_and_ack() {
  begin cmd_sleep; mk "brightness sleep"; run
  wait_for '/state ' 6; PCS send e1 sleep >/dev/null
  wait_for '"acks":\[{"id":"c1","ok":true}\]' 8
  check set_called grep -q '^sleep press$' "$FAKE_DIR/set.log"
  check ack_state has '/state .*"acks":\[{"id":"c1","ok":true}\]'
  check log_line grep -q 'cmd sleep ok' "$PANEL_LOG"
  stop_all
}
test_command_applied_and_acked() {
  begin cmd_ok; mk brightness; run
  wait_for '/state ' 6; PCS send e1 brightness 40 >/dev/null
  wait_for '"acks":\[{"id":"c1","ok":true}\]' 8
  check set_called grep -q '^brightness 40$' "$FAKE_DIR/set.log"
  check ack_state has '/state .*"values":{"brightness":40},"acks":\[{"id":"c1","ok":true}\]'
  stop_all
}
test_undeclared_command_acked_not_ok() {
  begin cmd_bad; mk brightness  # warmth is undeclared, the server refuses to queue it: inject it into the reply
  fl commands '[{"nowait":true,"patch":{"commands":[{"id":"c1","capability":"warmth","value":5,"issued_at":1763200000}]}}]'
  run; wait_for '"acks":\[{"id":"c1","ok":false,"error":"' 8
  check not_ok has '"acks":\[{"id":"c1","ok":false,"error":"[^"]\+"}\]'
  check no_set eq "$(cat "$FAKE_DIR/set.log" 2>/dev/null | wc -l | tr -d ' ')" 0
  stop_all
}
test_dev_get_failure_sends_null() {
  begin get_fail; mk "battery_level brightness"; export FAKE_FAIL_GET=battery_level; run
  wait_for '/state ' 6
  check null_sent has '/state .*"battery_level":null'
  check others_ok has '/state .*"brightness":10'
  check alive alive
  stop_all
}
test_config_rev_change_fetches_config() {
  begin cfg_rev; mk brightness; run
  wait_for '/state ' 6; PCS enable e1 brightness battery_level >/dev/null   # enabled set changes -> new config_rev
  wait_for '/state .*"battery_level":80' 8
  check config_fetched has '^GET /api/panel_control/config '
  check new_set has '/state .*"battery_level":80'
  stop_all
}
test_409_triggers_new_hello() {
  begin conflict; mk brightness; fl state '[{"status":409,"body":{"error":"hello_required"}}]'; run
  _i=0; while [ "$(cnt '/hello ')" -lt 2 ] && [ $_i -lt 80 ]; do sleep 0.1; _i=$((_i+1)); done
  check second_hello ge "$(cnt '/hello ')" 2
  stop_all
}
test_html_error_body_backoff_no_crash() {
  begin html502; E='{"status":502,"body":"<html>bad gateway</html>","times":null}'; fh "$E"; for _e in state commands config; do fl $_e "[$E]"; done; run
  wait_status '^state=backoff' 6
  check backoff statusHas '^state=backoff'
  sleep 2
  check alive alive
  check retried ge "$(cnt '/hello ')" 2
  stop_all
}
test_unreachable_server_backoff() {
  begin unreachable; PORT=1; TOKEN=x; write_cfg ""; start_agent
  wait_status '^state=backoff' 8
  check backoff statusHas '^state=backoff'
  check has_error statusHas '^last_error=.\+'
  check alive alive
  stop_all
}
test_401_sets_error_status() {
  begin auth401; CFG_TOKEN=Not-A-Paired-Token; run   # a real 401
  wait_status '^state=error' 6
  check error statusHas '^state=error'
  check alive alive
  stop_all
}
test_401_reloads_edited_token() {
  begin auth_reload; export PANEL_AUTH_WAIT=1
  CFG_TOKEN=Stale-Token-Before-Edit; run
  wait_for 'POST /api/panel_control/hello' 6   # agent has started with the old token
  sed "s/^token = .*/token = $TOKEN/" "$PANEL_CONFIG" > "$PANEL_CONFIG.n" && mv "$PANEL_CONFIG.n" "$PANEL_CONFIG"
  wait_for "auth=Bearer $TOKEN" 8
  check new_token_used has "auth=Bearer $TOKEN"
  wait_for '/state ' 6
  check bound_after_reload has '^POST .*/state ' 
  export PANEL_AUTH_WAIT=30
  stop_all
}
test_bad_config_exit_2() {
  begin badcfg; printf 'url = http://x\n' > "$PANEL_CONFIG"
  sh "$AGENT" >"$D/agent.out" 2>&1; rc=$?
  check exit2 eq "$rc" 2
  check error_status statusHas '^state=error'
  check reason statusHas '^last_error=.*token'
}
test_429_waits() {
  begin lock429; fh '{"status":429,"body":{"error":"locked_out"}}'; run
  sleep 1
  check one_hello eq "$(cnt '/hello ')" 1
  wait_for '/state ' 8
  check recovered ge "$(cnt '/state ')" 1
  stop_all
}
test_poll_wait_never_zero() {
  # interval 1 s but the state post takes 1.5 s: the unclamped wait would be <= 0
  begin wait_min; mk cpu_load; HELLO_PATCH='{"heartbeat_s":60,"poll_wait_s":25,"config":{"interval_s":{"cpu_load":1}}}'
  fl state '[{"delay":1.5,"times":null}]'; run
  _i=0; while [ "$(cnt 'GET .*commands?')" -lt 2 ] && [ $_i -lt 80 ]; do sleep 0.1; _i=$((_i+1)); done
  check polled ge "$(cnt 'GET .*commands?')" 2
  check first_wait_is_1 has '^GET [^ ]*commands?wait=1 '
  check no_zero_or_neg hasnt 'commands?wait=\(0\|-\)'
  stop_all
}
test_serial_only_with_opt_in() {
  begin serial_no; mk brightness; run ""; wait_for '/hello ' 5
  check no_serial hasnt 'B0TESTSERIAL'; stop_all
  begin serial_yes; mk brightness; run "send_serial = 1
"; wait_for '/hello ' 5
  check serial has 'B0TESTSERIAL'; stop_all
}
test_crlf_config() {
  begin crlf; mk brightness; start_srv
  printf '\357\273\277# c\r\nurl = http://127.0.0.1:%s/\r\ntoken = %s\r\n' "$PORT" "$TOKEN" > "$PANEL_CONFIG"
  start_agent; wait_for '/state ' 6
  check crlf_state has "^POST .*/state auth=Bearer $TOKEN body="
  stop_all
}
test_command_forces_reread() {
  begin cmd_same; mk brightness; run   # same value as the current one (10)
  wait_for '/state ' 6; PCS send e1 brightness 10 >/dev/null
  wait_for '"acks":\[{"id":"c1","ok":true}\]' 8
  check set_called grep -q '^brightness 10$' "$FAKE_DIR/set.log"
  check value_sent_with_ack has '/state .*"values":{"brightness":10},"acks":\[{"id":"c1","ok":true}\]'
  stop_all
}
test_command_with_new_config_rev_not_lost() {
  begin cmd_rev; mk brightness; run
  wait_for '/state ' 6; PCS enable e1 brightness battery_level >/dev/null; PCS send e1 brightness 40 >/dev/null   # command reply carries the new config_rev
  wait_for '"acks":\[{"id":"c1","ok":true}\]' 8
  check applied grep -q '^brightness 40$' "$FAKE_DIR/set.log"
  check acked has '/state .*"acks":\[{"id":"c1","ok":true}\]'
  check config_fetched has '^GET /api/panel_control/config '
  wait_for '/state .*"battery_level":80' 6
  check new_config_used has '/state .*"battery_level":80'
  stop_all
}
test_no_tight_loop_on_junk_200() {
  _k=0; for _b in '{}' '<html>portal</html>' '' ; do
    _k=$((_k+1)); begin junk$_k; E="[{\"body\":$(printf '%s' "$_b" | python3 -c 'import json,sys;print(json.dumps(sys.stdin.read()))'),\"times\":null}]"
    mk brightness; fl commands "$E"; run; sleep 4
    check "junk_bounded[$_b]" ge 12 "$(cnt 'GET .*commands?')"
    check "junk_alive[$_b]" alive
    stop_all
  done
  begin instant; mk brightness; fl commands '[{"nowait":true,"times":null}]'; run; sleep 4
  check instant_bounded ge 8 "$(cnt 'GET .*commands?')"
  stop_all
}
test_409_always_not_tight() {
  begin always409; mk brightness; fl state '[{"status":409,"body":{"error":"hello_required"},"times":null}]'; run; sleep 5
  check bounded ge 12 "$(( $(cnt '/hello ') + $(cnt '/state ') ))"
  check rehello ge "$(cnt '/hello ')" 2
  stop_all
}
mk_date_stub() { # <mode: back|empty>: from the 10th call on, date +%s is 1000 s earlier / empty
  mkdir -p "$D/bin"
  cat > "$D/bin/date" <<EOS
#!/bin/sh
f="$D/dn"; n=\$(cat \$f 2>/dev/null || echo 0); n=\$((n+1)); echo \$n > \$f
r=\$(/bin/date +%s)
if [ \$n -ge 10 ]; then case "$1" in empty) echo ;; *) echo \$((r-1000)) ;; esac; else echo \$r; fi
EOS
  chmod +x "$D/bin/date"
}
run_stub() { start_srv; write_cfg ""; _p=$PATH; PATH="$D/bin:$PATH"; start_agent; PATH=$_p; }
test_clock_jump_back_does_not_stall() {
  begin clock_back; mk brightness; mk_date_stub back; run_stub; sleep 7
  check heartbeats_continue ge "$(cnt 'POST .*/state ')" 3
  stop_all
}
test_bad_clock_no_crash() {
  begin clock_empty; mk brightness; mk_date_stub empty; run_stub; sleep 4
  check alive alive
  stop_all
}
test_token_with_quote_and_backslash_exact() {
  begin tokesc; mk brightness; start_srv   # the server answers 401, only the sent header matters
  printf 'url = http://127.0.0.1:%s/\ntoken = a"b\\c\n' "$PORT" > "$PANEL_CONFIG"
  start_agent; wait_for '/hello ' 5
  check token_exact grep -F -q 'auth=Bearer a"b\c body=' "$LOG"
  stop_all
}
test_device_id_generated_persisted_reused_regenerated() {
  begin devid; mk brightness; run; wait_for '/state ' 6
  check id_header_lowercased has '^dev=3f2504e0-4f89-41d3-9a0c-0305e82c3301$'
  check id_file eq "$(cat "$PANEL_DEVICE_ID")" 3f2504e0-4f89-41d3-9a0c-0305e82c3301
  stop_all
  printf '11111111-2222-4333-8444-555555555555\n' > "$PANEL_DEVICE_ID"   # valid id wins over a new kernel uuid
  : > "$LOG"; run; wait_for '/state ' 6
  check id_reused has '^dev=11111111-2222-4333-8444-555555555555$'
  check id_reused_only hasnt '^dev=3f2504e0'
  stop_all
  printf 'garbage\n' > "$PANEL_DEVICE_ID"
  : > "$LOG"; run; wait_for '/state ' 6
  check id_regenerated has '^dev=3f2504e0-4f89-41d3-9a0c-0305e82c3301$'
  check id_regenerated_file eq "$(cat "$PANEL_DEVICE_ID")" 3f2504e0-4f89-41d3-9a0c-0305e82c3301
  stop_all
}

plog_has() { grep -q -e "$1" "$PANEL_LOG"; }
plog_hasnt() { ! grep -q -e "$1" "$PANEL_LOG" 2>/dev/null; }
disp_cnt() { grep -c "^DRAW" "$FAKE_DIR/disp.log" 2>/dev/null || true; }
test_event_log_content() {
  begin evlog; mk brightness   # warmth is undeclared and cannot be queued: both commands are injected into the reply
  fl commands '[{"nowait":true,"patch":{"commands":[{"id":"c1","capability":"brightness","value":40,"issued_at":1763200000},{"id":"c2","capability":"warmth","value":5,"issued_at":1763200000}]}}]'
  run; wait_for '/state .*"acks":\[{"id":"c1"' 8; sleep 3
  check log_started plog_has '^[0-9][0-9]:[0-9][0-9]:[0-9][0-9] started$'
  check log_hello plog_has ' hello ok (6 caps)$'
  check log_cmd_ok plog_has ' cmd brightness ok$'
  check log_cmd_failed plog_has ' cmd warmth FAILED: capability not declared$'
  check log_no_online_on_clean_run plog_hasnt ' online$'
  check log_not_spammed ge 8 "$(wc -l < "$PANEL_LOG" | tr -d ' ')"
  for _s in "$TOKEN" B0TESTSERIAL aa:bb 'token' 127.0.0.1 '"value"'; do check "log_no_secret_$_s" plog_hasnt "$_s"; done
  stop_all
}
test_error_detail_in_log_and_status() {
  begin errdet; fh '{"status":400,"body":{"error":"invalid_payload","detail":"bad device"}}'; run; wait_status 'last_error=.*invalid_payload' 8
  check log_detail plog_has ' hello: http 400 invalid_payload (bad device), retry in 1s$'
  check status_detail statusHas '^last_error=hello: http 400 invalid_payload (bad device)$'
  check no_token_in_status sh -c "! grep -q -e '$TOKEN' '$STATUS' '$PANEL_LOG'"
  stop_all
}
test_event_log_failure_then_online() {
  begin evfail; fh '{"status":500,"body":"x"}'; run; wait_for '/state ' 8; sleep 1
  check log_http_500 plog_has ' hello: http 500, retry in 1s$'
  check log_online plog_has ' online$'
  check log_online_after_failure lt "$(grep -n 'http 500' "$PANEL_LOG" | head -n 1 | cut -d: -f1)" "$(grep -n ' online$' "$PANEL_LOG" | head -n 1 | cut -d: -f1)"
  check log_online_once eq "$(grep -c ' online$' "$PANEL_LOG")" 1
  stop_all
}
test_event_log_unreachable_401_429_409() {
  begin evunr; PORT=1; TOKEN=x; write_cfg ""; start_agent; sleep 2
  check log_unreachable plog_has ' hello: HA unreachable (curl [0-9]*), retry in 1s$'
  stop_all
  begin ev401; CFG_TOKEN=Not-A-Paired-Token; run; sleep 2
  check log_401 plog_has ' hello: http 401 unauthorized (check token)$'
  check status_401 statusHas '^last_error=hello: http 401 unauthorized (check token)$'
  check log_401_once eq "$(grep -c unauthorized "$PANEL_LOG")" 1
  stop_all
  begin ev429; fh '{"status":429,"body":{"error":"locked_out"}}'; run; sleep 1
  check log_429 plog_has ' locked out, wait 2s$'
  stop_all
  begin ev409; fl state '[{"status":409,"body":{"error":"hello_required"}}]'; run; sleep 3
  check log_409 plog_has ' 409 re-hello$'
  stop_all
}
test_event_log_bounded() {
  begin evbound; _i=0; while [ $_i -lt 60 ]; do echo "00:00:00 old $_i" >> "$PANEL_LOG"; _i=$((_i+1)); done
  mk brightness; run; wait_for '/state ' 6; sleep 1
  check log_trimmed ge 45 "$(wc -l < "$PANEL_LOG" | tr -d ' ')"
  check log_keeps_recent plog_has ' hello ok'
  check log_keeps_tail_of_old plog_has 'old 59$'
  check log_drops_head_of_old plog_hasnt 'old 0$'
  check log_no_tmp_left test ! -e "$PANEL_LOG.tmp"
  stop_all
}
test_display_inert_without_flag() {
  begin disp_off; mk brightness; run; sleep 4
  check no_draw test ! -s "$FAKE_DIR/disp.log"
  check alive_without_flag alive
  stop_all
}
wait_disp() { # <grep pattern in disp.log> <secs>
  _i=0; while [ $_i -lt $(($2*10)) ]; do grep -q -e "$1" "$FAKE_DIR/disp.log" 2>/dev/null && return 0; sleep 0.1; _i=$((_i+1)); done; return 1; }
test_display_draws_coalesces_and_clears() {
  begin disp_on; : > "$D/display.on"; export PANEL_DISPLAY_MIN=4
  mk brightness; run; wait_for '/hello ' 5; sleep 1
  check first_draw_only eq "$(disp_cnt)" 1
  check first_draw_line1 grep -q '^DRAW Panel Control: backoff no contact yet|' "$FAKE_DIR/disp.log"
  wait_disp '^DRAW Panel Control: running [0-9][0-9]:[0-9][0-9]:[0-9][0-9]|.* started|[0-9:]* hello ok (6 caps)$' 8
  check second_draw_running grep -q '^DRAW Panel Control: running [0-9][0-9]:[0-9][0-9]:[0-9][0-9]|.* started|[0-9:]* hello ok (6 caps)$' "$FAKE_DIR/disp.log"
  check exactly_two_draws eq "$(disp_cnt)" 2
  sleep 6
  check no_redraw_on_heartbeats eq "$(disp_cnt)" 2
  check no_secret_on_display sh -c "! grep -q -e "$TOKEN" -e B0TESTSERIAL -e aa:bb '$FAKE_DIR/disp.log'"
  rm -f "$D/display.on"; wait_disp '^CLEAR' 6
  check cleared_once eq "$(grep -c '^CLEAR' "$FAKE_DIR/disp.log")" 1
  sleep 3
  check cleared_only_once eq "$(grep -c '^CLEAR' "$FAKE_DIR/disp.log")" 1
  check alive_after_clear alive
  export PANEL_DISPLAY_MIN=1
  stop_all
}
test_display_shows_error_state_immediately() {
  # the 401 branch sleeps AUTH_WAIT (30 s here): the screen must not keep showing the old state meanwhile
  begin disp_401; : > "$D/display.on"; export PANEL_DISPLAY_MIN=3
  CFG_TOKEN=Not-A-Paired-Token; run; sleep 1
  check rate_limited_one_draw eq "$(disp_cnt)" 1
  wait_disp '^DRAW Panel Control: error no contact yet|.*unauthorized (check token)$' 6
  check error_drawn_long_before_auth_wait grep -q '^DRAW Panel Control: error no contact yet|.*unauthorized (check token)$' "$FAKE_DIR/disp.log"
  check at_most_one_draw_per_min eq "$(disp_cnt)" 2
  check alive_in_wait alive
  export PANEL_DISPLAY_MIN=1
  stop_all
}
test_display_shows_backoff_state() {
  begin disp_502; : > "$D/display.on"
  fh '{"status":502,"body":"x","times":null}'; run
  wait_disp '^DRAW Panel Control: backoff no contact yet|.*http 502, retry in' 8
  check backoff_drawn grep -q '^DRAW Panel Control: backoff no contact yet|.*http 502, retry in' "$FAKE_DIR/disp.log"
  stop_all
}
test_display_shows_error_on_bad_config() {
  begin disp_badcfg; : > "$D/display.on"; printf 'url = http://x\n' > "$PANEL_CONFIG"
  sh "$AGENT" >"$D/agent.out" 2>&1; rc=$?
  check exit2_with_display eq "$rc" 2
  check bad_config_error_drawn eq "$(grep -c '^DRAW Panel Control: error ' "$FAKE_DIR/disp.log")" 1
}
test_display_min_invalid_uses_default() {
  begin disp_minbad; : > "$D/display.on"; export PANEL_DISPLAY_MIN=abc
  mk brightness; run; wait_for '/state ' 6; sleep 3
  check invalid_min_coalesces eq "$(disp_cnt)" 1
  check alive alive
  export PANEL_DISPLAY_MIN=1
  stop_all
}
test_display_survives_clock_jump_back() {
  begin disp_clock; : > "$D/display.on"; mk brightness; mk_date_stub back; run_stub; sleep 6
  _i=0; while [ $_i -lt 4 ]; do _i=$((_i+1)); echo "00:00:0$_i tst$_i" >> "$PANEL_LOG"; sleep 2; done
  check redraw_after_jump wait_disp 'tst[34]' 6
  stop_all
}
test_event_log_exact_bounds() {
  # hello is delayed so the log can be inspected at exactly 60 lines (59 seeded + started), then it becomes 61 and is trimmed
  begin evexact; _i=0; while [ $_i -lt 59 ]; do echo "00:00:00 old $_i" >> "$PANEL_LOG"; _i=$((_i+1)); done
  fh '{"delay":3}'; run; sleep 1
  check sixty_not_rotated eq "$(wc -l < "$PANEL_LOG" | tr -d ' ')" 60
  check sixty_keeps_head plog_has 'old 0$'
  wait_for '/state ' 8; sleep 1
  check sixtyone_rotated ge 42 "$(wc -l < "$PANEL_LOG" | tr -d ' ')"
  check sixtyone_head_gone plog_hasnt 'old 0$'
  stop_all
}
for t in hello_then_state hello_body_has_catalog_ids_only_and_no_warmth state_only_enabled_ids \
  state_includes_time_and_not_virtual_or_write_only interval_respected command_applied_and_acked sleep_command_press_and_ack \
  undeclared_command_acked_not_ok dev_get_failure_sends_null config_rev_change_fetches_config \
  409_triggers_new_hello html_error_body_backoff_no_crash unreachable_server_backoff 401_sets_error_status 401_reloads_edited_token \
  command_forces_reread command_with_new_config_rev_not_lost no_tight_loop_on_junk_200 409_always_not_tight \
  device_id_generated_persisted_reused_regenerated token_with_quote_and_backslash_exact clock_jump_back_does_not_stall bad_clock_no_crash bad_config_exit_2 429_waits poll_wait_never_zero serial_only_with_opt_in crlf_config error_detail_in_log_and_status \
  event_log_content event_log_failure_then_online event_log_unreachable_401_429_409 event_log_bounded \
  display_inert_without_flag display_draws_coalesces_and_clears display_shows_error_state_immediately \
  display_shows_backoff_state display_shows_error_on_bad_config display_min_invalid_uses_default \
  display_survives_clock_jump_back event_log_exact_bounds; do
  "test_$t"
done
check no_schema_errors sh -c "! grep -r -e '-ERROR' $T --include=log"
echo "t_agent: $N checks, $FAILS failed"
[ $FAILS = 0 ]
