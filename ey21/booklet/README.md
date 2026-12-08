# Panel Control booklet (Kindle EY21)

A Kindlet ("booklet") in the Kindle library that configures and drives the Control agent without a computer. It only talks to the runner through the existing interface: it runs `bin/start.sh|stop.sh|display-on.sh|display-off.sh|status.sh`, reads `/tmp/panel-control.status` and edits `/mnt/us/extensions/panel-control/config`. Deleting it leaves Control fully working (KUAL menu and USB editing stay).

Screens (package `panelcontrol`, Java 1.4 source, Swing subset of the Kindlet toolkit, no timers):
- Every screen starts with the same header (`header(...)`): the app name "PANEL CONTROL" as a small caption, then the screen title (title font) with a compact button at its right end, same margins on all screens.
- Main, top to bottom: header "Status" with Refresh, then 4 rows from `status.sh`, the first as a large headline such as `Running` or `Not running`, without the `Panel Control:` prefix KUAL needs; refreshed at startup, after every action and by Refresh, a divider, Start | Stop, Settings full width, and an "Output" section (4 rows, last action). The root container is 758x899 px on the EY21 (measured 2026-12-07). Scripts run in a background thread with a 20 s limit.
- Style (e-ink): 20 px page margin, hierarchy only by size and weight (small all-caps captions, bold headline), fonts derived from the device default font (absolute point sizes render about 3x larger on the Kindle), 2 px black dividers, fixed row counts so the layout does not jump between refreshes. Check changes with `../screenshot.sh`.
- Settings: header "Settings" with Back; Home Assistant (base, e.g. `http://192.168.1.10:8123`) | Path (e.g. `/api/panel_control/<device_id>`), Token (hidden until Show), Device name; buttons Send serial | Status on screen (toggles, labelled with the current state; the latter runs display-on.sh/display-off.sh and reads the flag file `display.on`), Save & restart | View config file. Enter (the keyboard's return key) or a tap on an empty spot moves the focus off the field, which hides the on-screen keyboard (plain AWT focus, no KDK keyboard API; Enter never triggers a button). Base and path are one `url=` key in the config: split on load at the first `/` after `scheme://host[:port]` (an empty path is prefilled with `/api/panel_control/`), joined on save (`UiLogic.splitUrl/joinUrl`). Save & restart is blocked by `Config.validate()`, then runs stop.sh, start.sh and shows state/last error from the status file. Opens here directly when the config is missing or invalid.
- View config file: own screen (header "Config file" with Back), config file content wrapped over up to 10 rows (token in plain text, like KUAL), Back returns to Settings.
- The token appears only in the settings field, never in messages.

Script runner: the output goes to `/tmp/panel-booklet.out` (stdin `/dev/null`), the app waits only for the shell. Reason: `start.sh` leaves a forked subshell holding a copy of the stdout pipe for as long as the agent runs, so reading a pipe to EOF hangs.

Code: `PanelControl` (Kindlet and screens), `UiLogic` (pure status/age formatting, screen choice), `Config` (config file reader/writer, contract: `contract/config-file.md`).

Build and test (podman or docker, from this folder):
- `sh build.sh test` compiles `Config`, `UiLogic` and the two `*Check` classes at class major 48 and runs them (ConfigCheck against the contract fixtures). A compile error fails the run.
- `sh build.sh` (needs `kdk/` from `fetch-kdk.sh` and `keys/` from `fetch-keystore.sh`) writes `dist/booklet.jar` (signed) and `dist/update_panel-control-booklet.bin`. The Check classes are not packaged.
- The Swing UI is not unit-tested; a headless construction smoke test with a fake KindletContext passes, the real check is on the device (hand checklist in the device README).

## Packaging and install

`sh build.sh` packs the jar as `panel-control-booklet.azw2` into an OTA V2 package (KindleTool 1.6.6, built into the image, signed with KindleTool's default developer key `pubdevkey01`). The install script (`package/install-panel-control-booklet.sh`) copies it to `/mnt/us/documents/`. Install: `sh ../deploy-booklet.sh <ssh-host>` stages the `.bin` in `/mnt/us/mrpackages/` and runs MRPI over SSH (see the EY21 README); by hand: `;log mrpi` on the Kindle's search bar (or KUAL, Helper, Install MR Packages). Log in `/mnt/us/extensions/MRInstaller/log/mrinstaller.log`. Install over the existing booklet overwrites the same `.azw2`. KindleTool refuses output names not matching `update*.bin`. The manifest follows KUAL's attribute set; the cover jpg is generated at build time by `build/MakeCover.java`.

Compile-time facts: `Kindlet-2.2.jar` has no `KButton` etc.; the toolkit is a Swing subset (`AbstractKindlet`, `KindletContext.getRootContainer()`), so only classes verified on the device are used (`JTextField`, `JButton`, `JLabel`, `JPanel`, `BorderLayout`, `FlowLayout`). The build compiles against the JDK's own `rt.jar` for the rest, so using other classes would not be caught at build time. `org.json.simple.parser.ParseException` (provided by the device) is compiled against a stub in `build/stubs/`, not packaged.

## Signing

The Kindle only launches booklets signed by a key in its `/var/local/java/keystore/developer.keystore`. `build.sh` signs `dist/booklet.jar` (before it is renamed to `.azw2` and packaged) with three of that keystore's keys, `dktest`, `ditest`, `dntest` (RSA-2048, signature files `DKTEST|DITEST|DNTEST` in `META-INF`), exactly like the KUAL jar. These are the community test keys (password `password`, public, shipped to every jailbroken Kindle, see the MobileRead Kindlet Developer HowTo), so using them is standard practice and needs no secret handling.

`sh fetch-keystore.sh <ssh-host>` copies the keystore from the device (read-only `cat`, the device file is never modified) to `keys/developer.keystore`. `keys/` is git-ignored: never commit it. `build.sh` fails if it is missing. Verify: `jarsigner -verify` in the build image; signer SHA-256 fingerprints must be `05:AB:62..` (dn), `65:1A:54..` (di), `C1:9D:C7..` (dk).

## Permissions (ixtab Jailbreak)

What: the Kindlet sandbox denies file writes and `Runtime.exec`. ixtab's Jailbreak front-end (`ixtab.jailbreak.Jailbreak`, the mechanism KUAL uses) asks the device-side jailbreak back-end for `AllPermission` via `getContext().requestPermission(new AllPermission())`; `PanelControl.create()` does this and, if it fails, shows the reason and goes read-only (Save & restart and the script buttons disabled). Needs the back-end installed on the device (as with KUAL) and the jar signed by a trusted key (it is).

Origin and licence: `third_party/ixtab-jailbreak/` (unmodified sources, WTFPL, see `LICENSE` and `ORIGIN.txt` there).

Build: `build.sh` compiles `src/` and `third_party/` together at 1.4 and puts the classes in the jar before signing. `org.json.simple.parser.ParseException` (provided by the device) is compiled against a stub in `build/stubs/`, which is not packaged.
