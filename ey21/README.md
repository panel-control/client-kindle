# Panel Control for the Kindle Paperwhite 5 (EY21)

A small shell agent that runs on the Kindle and connects it to Home Assistant: it reports hardware state (battery, brightness, ...) and carries out commands (e.g. set brightness). Brightness 0 turns the light off. Contract: [contract](https://github.com/panel-control/contract). Home Assistant side: see the README of the HA integration in [ha-control](https://github.com/panel-control/ha-control).

Reference implementations: the [contract](https://github.com/panel-control/contract) is the spec, [server-reference](https://github.com/panel-control/server-reference) the reference server/simulator, [client-reference](https://github.com/panel-control/client-reference) the normative client example; this agent is the device-specific (EY21, busybox shell) implementation.

## Prerequisites

- Jailbroken Kindle with KUAL installed.
- Home Assistant with the Panel Control integration, and its pairing screen open (it shows the URL and the passphrase).

## Install

- `sh deploy.sh <ssh-host>` (GNU tar expected on the host) copies `panel-control/` to `/mnt/us/extensions/panel-control` (an existing `config` on the device is never touched), or
- copy the `panel-control/` folder to `extensions/` over USB.

Then copy `config.sample` to `config` (same folder) and fill in `url` and `token` from the HA pairing screen: `url` is the Home Assistant base URL only, e.g. `url=http://192.168.1.10:8123` (an old `/api/panel_control/<id>` suffix is stripped on read; the booklet Settings has one URL field). The agent creates its device id on first start in `device.id` (same folder, never part of `config`, kept by `deploy.sh`; delete it only to re-pair with a fresh passphrase) and sends it as `X-Panel-Device`. `url` must contain an IP address, not a hostname: the Kindle cannot resolve `.local` names.

## Use

KUAL, menu "Panel Control": Start, Stop, Status, Status on screen: ON, Status on screen: OFF, Show config (shows url and token in plain text). Action results appear as a short message in a five-row block near the bottom of the screen (rows -10..-6, above the status display, so the Kindle status bar stays clear). Without `fbink` they fall back to the top rows via `eips`.

Show config draws the passphrase on the e-ink panel; it stays visible until the screen is redrawn and survives sleep and power-off, so redraw the screen afterwards.

`https://` URLs with self-signed certificates fail (curl rc 60): use the plain `http://` LAN URL. IPv6 literal addresses are untested.

The agent does not start on boot: start it from KUAL after every reboot.

## Develop against the reference server

Instead of the home Home Assistant, run [server-reference](https://github.com/panel-control/server-reference) on the dev machine (`uv pip install -e ../server-reference` in a venv, see the top-level README):

```
python -m panel_control_server run --host 0.0.0.0 --port 8123    # leave running
python -m panel_control_server pair --url http://<dev-machine-ip>:8123   # prints entry, url, token
```

Put that `url` and `token` into the Kindle `config` (by hand or in the booklet Settings), start the agent, then drive it from the dev machine:

```
python -m panel_control_server devices          # bound device, last contact
python -m panel_control_server state            # latest reported values
python -m panel_control_server send e1 brightness 40    # also: sleep, refresh_screen, keep_awake true
```

The `/_sim/` admin API (used by `pair`, `send`, `state`) only accepts loopback, so run those commands on the same machine as the server.

## Sleep button

HA shows a button "Toggle sleep" that locks the screen exactly like the power button. The Kindle suspends after about 30-60 s and goes unavailable in HA after about 3 minutes. HA cannot wake it: press the physical power button. After waking, the agent reconnects by itself within the backoff time (up to 2 minutes). Keep-awake (`preventScreenSaver` 1) blocks the lock (`powerButton 1` returns 0 but powerd stays `active`), so Sleep first sets keep-awake to 0; the `keep_awake` switch then reports off. After a lock the device stays on the network for a while and suspends later (about 40 s to several minutes observed; activity such as SSH sessions delays it). The agent is back immediately after waking (it logs `online`). Wall-panel tip: put a confirmation on the dashboard tap action.

## Status on screen

"Status on screen: ON" creates the flag file `/mnt/us/extensions/panel-control/display.on` and draws three lines on the bottom rows; "OFF" removes the flag and blanks them. While the flag exists the agent keeps the lines current:

1. `Panel Control: <state> <HH:MM:SS of the last contact>` (`no contact yet` before the first one)
2. and 3. the last two lines of the event log (older first).

- Event log: `/tmp/panel-control.log` (RAM, lines `HH:MM:SS message`, at most 60 lines then the newest 40 are kept). It holds short events only (`started`, `hello ok (N caps)`, `cmd brightness ok`, `HA unreachable, retry in 10s`, `unauthorized (check token)`, `online`), never the token or device identifiers. It is cleared by Stop, by Start and at reboot.
- Update rate: the display is redrawn only when the state or one of the two log lines changed, and at most once per 20 s (`PANEL_DISPLAY_MIN`), because every draw is a partial e-ink refresh. The clock part is refreshed only with such a redraw.
- It draws over whatever is on screen. The Kindle UI may redraw over it (page turn, sleep); it comes back with the next change. Stop draws `Panel Control: stopped` while the flag exists.
- The flag file is device state: `deploy.sh` never ships or removes it. The display persists across Start/Stop and reboots until switched OFF.
- Needs `fbink` (`/var/local/kmc/bin/fbink`, or `/mnt/us/libkh/bin/fbink`), which the jailbreak hotfix ships. Without it the display does nothing (no error).

## Status states

- `running`: connected, commands flow.
- `backoff`: Home Assistant is unreachable, the agent retries with growing delays.
- `error`: not usable (e.g. bad config); `last_error` says why.
- "STALE": the agent runs but has not reported contact for over 3 minutes.

## Troubleshooting

- `unauthorized`: wrong passphrase, check `token` against the pairing screen.
- `backoff`: HA is down or the URL/IP is wrong or changed.
- 409 responses (HA lost the session) recover automatically.
- "Not started ... create config": the `config` file is missing or invalid.

## Panel Control booklet (optional)

A library entry that configures and drives the agent on the device: every screen starts with the app name "Panel Control" and the screen title, a compact button at its right. Main screen ("Status": agent state as a headline, Refresh top right, then Start | Stop, Settings; then the Output of the last action) and a "Settings" screen (Home Assistant URL, token; Send serial | Status on screen toggles; Save & restart | View config file (own screen); Back top right). Together that is everything the KUAL menu offers. It only calls `bin/*.sh`, reads the status file and edits `config`, so KUAL and USB editing keep working. Details, signing and permissions: [booklet/README.md](booklet/README.md).

Build: `sh booklet/build.sh` (needs podman or docker), `sh booklet/build.sh test` runs the config and UI-logic self-checks.

Deploy (keys and API jar come from the device, read-only, once):
1. `sh booklet/fetch-kdk.sh <ssh-host>`
2. `sh booklet/fetch-keystore.sh <ssh-host>`
3. `sh booklet/build.sh`
4. `sh deploy-booklet.sh <ssh-host>` installs it, about 2-3 minutes, no tapping needed:
   - stages the `.bin` in `/mnt/us/mrpackages/` (sha256 checked); refuses when MRPI is already running or other packages are staged, because MRPI installs every staged `.bin`;
   - runs MRPI over SSH exactly like `;log mrpi` (`mrinstaller.sh launch_installer` with `/sbin` on the PATH, where upstart's `start`/`stop` live). The Kindle UI restarts;
   - waits for the installer to finish and the home screen to come back, then checks that the installed `.azw2` matches the build and that MRPI logged `Success` in this run (else it prints the log of this run);
   - starts the agent again if the UI restart killed it (an agent started from KUAL or the booklet is a child of the UI), as the `framework` user (uid 9000) like the booklet, because the booklet cannot see a root agent (`kill -0` fails) and would show `Not running`;
   - opens the booklet (`lipc-set-prop com.lab126.appmgrd start app://com.lab126.booklet.kindlet/<azw2>`). Just after the restart it can take a minute to appear; a second request meanwhile shows "Application Error", so only one is sent.

   `--stage-only` keeps the old manual way: then `;log mrpi` in the search bar (or KUAL, Helper, Install MR Packages) and open Panel Control from the library.

## Screenshot and tap (dev tools, for UI work by hand or by an AI agent)

Run on the dev machine against an awake device (SSH over Wi-Fi). Start every session with `sh keep-awake.sh <ssh-host> on` (powerd `preventScreenSaver 1`; otherwise the Kindle locks after about 10 minutes and then suspends, which drops SSH) and end it with `off`. HA's keep_awake switch and Sleep button change the same value.

- `sh screenshot.sh <ssh-host> [out.png]` saves what the panel shows as a grayscale PNG (default `ey21-screen.png`, 758x1024 in portrait). Read-only: it copies the visible framebuffer (`/dev/fb0`, 8 bpp, stride 768) and crops it with ImageMagick (`magick`) on the dev machine.
- `sh tap.sh <ssh-host> <x> <y> [hold-seconds]` injects one finger tap into the touchscreen (`/dev/input/event0`), as if a person touched the panel. Needs `python3` on the dev machine. `x`/`y` are pixels of a portrait screenshot (0..757, 0..1023); a hold of 1 or more seconds is a long press.

Loop: screenshot, read the PNG, pick a point inside the target, tap, wait 2-3 s for the e-ink redraw (Java UIs can take longer), screenshot again. Verified 2026-12-07 on the booklet (Refresh, Settings, Back). For booklet UI work: `sh booklet/build.sh && sh deploy-booklet.sh <ssh-host>`, then screenshot and tap. Caveats: the panel coordinates are fixed to portrait, so taps in a rotated (landscape) UI need conversion; taps go to whatever is on screen, so check the screenshot first and avoid View config file (it draws the token); screenshots may contain the URL or token, keep them off shared places.

Hand-test checklist:
- [ ] Opens from the library
- [ ] Every screen (Main "Status", "Settings", "Config file") starts with the same "PANEL CONTROL" line and its title row at the same height
- [ ] Main shows the status headline, the four buttons and the Output area without scrolling
- [ ] Start returns within a few seconds (no endless "Working..."), Stop too, and the status headline changes; Refresh (top right) refreshes it
- [ ] Settings: Status on screen toggles ON and OFF, its label follows the flag file
- [ ] Settings opens empty when `config` is missing
- [ ] Settings shows the stored url in the single Home Assistant URL field (an old `/api/panel_control/<id>` suffix is already stripped)
- [ ] URL and token can be typed with the keyboard, including an umlaut
- [ ] In a settings field, the keyboard's return key (or a tap on an empty spot) hides the keyboard and leaves the text unchanged
- [ ] Invalid URL or empty token blocks Save & restart with a message
- [ ] Save & restart writes the URL as `url=` and shows the state and the agent error after the restart (e.g. wrong token)
- [ ] View config file opens its own screen with the whole file (a long token fully readable), Back (top right) returns to Settings
- [ ] Settings screen: all fields, all six buttons (Back, Show, two toggles, Save & restart, View config file) and the message rows are visible without scrolling
- [ ] A `config` edited over USB still loads
