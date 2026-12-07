# Control: on-device config booklet (design)

Status: draft for approval, 2026-12-06. Product: Control. First device: Kindle Paperwhite 1 (EY21). Parent design: [2026-11-08-device-controls-design.md](2026-11-08-device-controls-design.md).

## Intent

Today the Kindle agent is configured by editing `/mnt/us/extensions/panel-control/config` over USB and driven from KUAL menu entries. The user wants an app, like Jobman: a "booklet" in the Kindle library that opens a touch GUI to run everything the KUAL menu offers (Start, Stop, Status, Status on screen on/off, Show config) and to enter the HA URL, token and device name on the device, without a computer. It must run without KOReader. Nothing fancy: the goal is configuring Control.

## Goals

- A library entry "Panel Control" that opens a full-screen GUI with: status view, Start, Stop, Status on screen on/off, and a settings page with text fields for `url`, `token`, `device_name` (and the `send_serial` toggle).
- The three layers stay independent, with the plain config file as the only handover between UI and runner:
  `config UI (per device)  ->  standard config file (same on every device)  ->  control runner (per device)`.
- A dockerized build per target device, so a future device (another Kindle model, Android, ...) gets its own build image next to its own code.
- The KUAL menu stays as the fallback entry point. Config over USB keeps working unchanged.

## Non-goals

- Other devices than the EY21. No paths or quirks for other models (project rule).
- Pairing flow inside the GUI, QR codes, auto-discovery of HA, lock support, editing HA-side settings.
- Replacing or changing the agent, the contract messages or the HA integration.
- Pretty UI, themes, animations.

## Anti-goals

- The UI must not become a second source of truth: it validates lightly for usability, the runner (`load_config`) stays the authority on what is valid.
- No logic in the UI that the runner needs. Deleting the booklet must leave a fully working Control.
- Never log or echo the token outside the settings screen.

## Constraints

- EY21: firmware 5.x (build `035-juno_6011_celeste_yoshime3`, 2015), ARMv7 soft-float userland, jailbroken with the hotfix, MKK/USBNetwork/KUAL installed. Kindlets are supported on this firmware; newer Kindle firmware dropped them (irrelevant here).
- KUAL itself is a Kindlet (Java), so that is the proven mechanism for "booklet in the library + UI + run shell scripts".
- Kindlet limits learned from research (community sources, not verified on this device): the jar must be signed with a key the device's developer keystore trusts, otherwise the title appears but will not launch; some PW1 users report keystore problems with the `.azw2` form of KUAL in 2025 and succeeded with the booklet installed via a `.bin` package through MRPI; the KDK jar version must match the firmware; compile for an old Java target (about 1.4 to 1.6).
- Dev machine: Fedora, has podman, docker and a JDK; no Rust, nix or koxtoolchain.
- Repo rules (`CLAUDE.md`): `control/` is self-contained, device specifics live under `control/devices/kindle-ey21/`, nothing imported across products, KISS/YAGNI.

## Approaches considered

| | Approach | Verdict |
|---|---|---|
| A | **Java Kindlet (booklet)**: native widgets, touch and system keyboard from the Kindle toolkit; calls the existing shell scripts. | **Chosen** (user decision, 2026-12-06): how KUAL does it, runs on the EY21, no custom drawing. Cost: old JDK target, signing, MRPI install. |
| B | Shell + fbink drawing, touch read from `/dev/input`, drawn keyboard. | Fallback if A cannot be made to run. Everything hand-built, slow keyboard. |
| C | KOReader plugin (Lua widgets and keyboard). | Rejected: must run without KOReader. |
| D | Rust + Slint like Jobman. | Rejected: backend is hard-float only, needs a new toolchain and the EY21 framebuffer is unproven. |

## Design

### 1. The standard config file (the handover)

The existing `key = value` file (`url`, `token`, optional `device_name`, `send_serial`; `#` comments) becomes a documented, device-agnostic part of the contract: a short normative section in `control/contract/` (keys, types, which are required, comment and unknown-key handling) plus golden fixtures (valid and invalid files). The shell `load_config` and the booklet's reader/writer are both tested against these fixtures. Where the file lives is device specific (EY21: `/mnt/us/extensions/panel-control/config`).

Writer rules (my call): rewrite only the keys the UI edits, keep comments and unknown keys, write to a temp file and rename (a crash must not leave a half config), keep it USB-editable.

### 2. Config UI: the booklet (`control/devices/kindle-ey21/booklet/`)

Plain Java source, no framework. Screens:

```
 Panel Control                 status: running (ok 12s ago)
 [ Start ] [ Stop ] [ Status on screen: ON ]
 [ Settings ]
 ------------------------------------------------
 Settings
 URL        [ http://192.168.1.10:8123/api/panel_control/kitchen ]
 Token      [ ******************** ]  (show)
 Device     [ Kindle Kitchen ]
 Send serial [ ] 
 [ Save ]  [ Save and restart agent ]  [ Back ]
```

It talks to the runner only through what already exists: the config file (write), the action scripts in `bin/` (`start.sh`, `stop.sh`, `display-on.sh`, `display-off.sh`; exec) and the status text file the agent writes (read). So the booklet adds no new interface to the runner. This is a deliberate small widening of "config is the only handover": actions and status are the same interface the KUAL menu already uses. Android or another device would implement its own UI against the same three things.

### 3. Control runner

Unchanged: `agent.sh`, `start.sh`, `stop.sh`, `status.sh`, the EY21 hardware layer.

### 4. Build and dev environment (per device)

- `control/devices/kindle-ey21/build/Dockerfile`: JDK 8 (old-target capable), Ant or plain `javac`/`jar`, `jarsigner`, KindleTool if the `.bin` package route is needed.
- `control/devices/kindle-ey21/build.sh` runs the image with whichever of `podman`/`docker` exists (podman preferred, no root), mounting the source and writing to `dist/` (git-ignored). The existing `control/build.sh` (HA integration) is untouched; a future device adds its own `devices/<id>/build/`.
- Kindlet toolkit jars are taken from the device itself (`/opt/amazon/ebook/lib/`, copied over SSH by a helper script into a git-ignored folder), so they match the firmware and no Amazon SDK is redistributed or committed.
- The signing key: the build signs with a developer key the device trusts. How that key is obtained is the first thing the spike settles (see below).
- `deploy.sh` is extended (not replaced) to also install the built booklet, and still never touches the device `config`.

### 5. Testing

- Pure-Java self-check (no UI) for config parse/write: round-trip, comment and unknown-key preservation, atomic write, run against the contract fixtures in the container.
- Existing shell suites keep passing (`tests/run.sh`).
- The GUI itself is verified by hand on the real device, using a checklist in the device README (open, status, start/stop, edit each field incl. keyboard, save, restart, config visible in `Show config`).

## First step is a spike (gate for everything else)

The plan starts with one on-device spike before any real code: a signed hello-world Kindlet with one `KTextField` that writes a file and runs `status.sh`. It must prove (a) the booklet launches from the library on this firmware, (b) a text field raises a usable keyboard, (c) the signing key and install route work, (d) `Runtime.exec` of our scripts works. If (a) or (c) fails and cannot be fixed, fall back to approach B and revise this design.

## Settled after the builder check

From the project (already answered):
- **Device access:** SSH over Wi-Fi works on the EY21 (USBNetwork installed, USB SSH as recovery), so the spike and `deploy.sh` can rely on SSH.
- **Status file:** the agent already writes `/tmp/panel-control.status` (`state=`, `last_contact=` as epoch seconds, `last_error=`), and a rejected config surfaces there as the state/error from `load_config`. The booklet only reads it (age = now minus `last_contact`); the runner stays unchanged.

My calls (change if you disagree):
- **Plan shape:** the implementation plan covers the spike in full and lists the rest as conditional tasks; the remaining tasks are planned in detail after the spike result. If the spike fails, the decision to fall back to approach B is made together with the user.
- **Light validation:** Save is blocked only for what `load_config` would reject: empty token, or a URL not starting with `http://` or `https://`. Everything else is saved as typed. After "Save and restart agent" the booklet shows the status file's `state` and `last_error`, so a runner rejection is visible.
- **First launch without a config:** open directly on the settings page with empty fields.
- **Contract edge cases:** the contract describes the shell parser's current behaviour and the Java side copies it, pinned by fixtures: UTF-8, CR and a leading BOM ignored, whitespace trimmed around key and value, split at the first `=` (so `=` inside the token is fine), one pair of surrounding double quotes removed, the last duplicate key wins (correction: `send_serial` is sticky, once `1` a later duplicate does not reset it), lines without `=` and `#` lines ignored, trailing `/` removed from `url`, `send_serial` true only for exactly `1`.
- **Install route and signing (user decision, 2026-12-06):** install the booklet as a `.bin` package through MRPI, which the jailbreak's installer signs, so we hold no signing key. The spike tries this first. Only if it fails may the spike try signing with a keystore already on the device (copied over SSH, git-ignored); the device's keystore is never modified without the user approving the exact change. `deploy.sh` automates what works, and a physical step (triggering MRPI) is acceptable.
- **Tests:** run locally in the container; there is no CI today.

## Open for the builder

- Exact KDK/Kindlet API version to compile against (take it from the device) and the exact Java target level.
- How to produce the MRPI `.bin` (KindleTool in the container) and whether it needs a signature the installer accepts.
- Exact layout, wording, and whether `send_serial` needs a checkbox or a plain toggle button.
- Image details (base image, Ant vs javac).
