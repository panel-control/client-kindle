# Control: Kindle config booklet Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Kindle library booklet ("Panel Control") with a touch GUI to run the agent actions and edit the standard `config` file on the device.

**Architecture:** Java Kindlet (UI, per device) -> plain `key = value` config file (standard, documented in the contract) -> unchanged shell runner. The booklet only writes the config file, execs the existing `bin/*.sh` scripts and reads `/tmp/panel-control.status`. Built in a per-device container; installed as an MRPI `.bin`.

**Tech Stack:** Java (JDK 8 in a container, old target level), Kindlet toolkit jars copied from the device, KindleTool, POSIX sh, podman/docker.

**Spec:** `docs/superpowers/specs/2026-12-06-kindle-config-booklet-design.md`

## Global Constraints

- Only the EY21 (Kindle Paperwhite 1, firmware 5.x, ARMv7 soft-float). No paths or quirks for other models.
- `control/` stays self-contained; device code only under `control/devices/kindle-ey21/`; nothing imported across `control/` and `dashboard/`.
- Config file: `/mnt/us/extensions/panel-control/config`, keys `url`, `token`, `device_name`, `send_serial`; `#` comments; stays USB-editable.
- The booklet never changes the runner (`agent.sh`, `start.sh`, ...) and never ships or overwrites the device `config` (`deploy.sh` rule).
- Signing/install: MRPI `.bin` first. The device keystore is never modified without the user approving the exact change.
- Kindlet jars come from the device (`/opt/amazon/ebook/lib/`) into a git-ignored folder; no Amazon SDK is committed.
- The token is never logged or echoed outside the settings screen; masked there by default.
- KISS/YAGNI: no framework, no themes, no animations.
- Every on-device task needs the device awake and reachable: `<ssh-host>` is an input from the user (SSH over Wi-Fi). Steps that need a human tapping the Kindle are marked **[HUMAN]**; a worker stops and reports there.

## Review Focus

- A token or device name containing `=`, `"`, `#`, spaces or non-ASCII: must round-trip unchanged (Java must read and write UTF-8 explicitly, not the platform default). Tested in Task 6.
- No config file yet (first launch): settings page opens with empty fields, no exception. Tested in Task 6/7.
- `/mnt/us` not writable (device in USB mass-storage mode) or write fails: visible error, old config untouched, never a half-written file. Tested in Task 6.
- Save while the agent runs: the agent reads config only at start, so the UI must say a restart is needed (or offer "Save and restart"). Checked in Task 7.
- A comment or unknown key in the user's hand-edited config survives a save. Tested in Task 6.

---

## Part 1: Spike (full detail). Gate: Task 4 decides go / fall back to the fbink approach.

### Task 1: Fetch the Kindlet jars from the device

**Files:**
- Create: `control/devices/kindle-ey21/booklet/fetch-kdk.sh`
- Modify: `.gitignore` (create at repo root if missing) to ignore `control/devices/kindle-ey21/booklet/kdk/`

**Interfaces:**
- Produces: `fetch-kdk.sh <ssh-host>` copies the Kindlet API jars (`/opt/amazon/ebook/lib/Kindlet-*.jar` and any jar the compile needs) into `booklet/kdk/`, prints each file name and the `Kindlet-*.jar` version. Exit 1 with a message when none is found or ssh fails. Honors `SSH` env like `deploy.sh`.

- [ ] **Step 1:** Write `fetch-kdk.sh` (POSIX sh, same style and argument check as `deploy.sh`), using `ssh ... 'ls /opt/amazon/ebook/lib'` then tar-over-ssh.
- [ ] **Step 2:** Run `sh fetch-kdk.sh <ssh-host>`. Expected: at least one `Kindlet-*.jar` listed in `booklet/kdk/`; `git status` shows the folder untracked-ignored.
- [ ] **Step 3:** Commit (`feat(booklet): fetch Kindlet jars from the device`).

### Task 2: Build container and `build.sh`

**Files:**
- Create: `control/devices/kindle-ey21/booklet/build/Dockerfile`, `control/devices/kindle-ey21/booklet/build.sh`, `control/devices/kindle-ey21/booklet/src/` (empty until Task 3)

**Interfaces:**
- Consumes: `booklet/kdk/*.jar` (Task 1).
- Produces: `sh booklet/build.sh` builds the image (tag `panel-booklet-ey21`), runs it with `src/`, `kdk/` mounted read-only and `dist/` writable, compiles all `src/**/*.java` with `-source`/`-target` set to the level the device's Kindlet jar needs (start with 1.4 if the JDK allows, else 1.5/1.6; record the choice in a Dockerfile comment), builds `dist/booklet.jar`. Uses `podman` if present, else `docker`; exit 1 with a message if neither. `dist/` is git-ignored. Image contains JDK 8 and KindleTool.

- [ ] **Step 1:** Write the Dockerfile and `build.sh`.
- [ ] **Step 2:** Run `sh booklet/build.sh` with a trivial `src/Smoke.java`. Expected: `dist/booklet.jar` exists and `javap -v` inside the container shows the intended class-file major version (48 = 1.4, 49 = 1.5, 50 = 1.6). Delete `Smoke.java` afterwards.
- [ ] **Step 3:** Commit.

### Task 3: Spike booklet and `.bin` package

**Files:**
- Create: `control/devices/kindle-ey21/booklet/src/spike/SpikeKindlet.java`, `control/devices/kindle-ey21/booklet/package.sh` (or a step in `build.sh`), `booklet/manifest/` (whatever the Kindlet manifest and KindleTool bundle need)
- Modify: `booklet/build.sh` to also emit `dist/panel-control-booklet.bin` via KindleTool

**Interfaces:**
- Produces: a Kindlet `SpikeKindlet` with one text field (`KTextField` or the toolkit's equivalent), a "Write" button that writes the field text to `/mnt/us/extensions/panel-control/spike.txt` (UTF-8), and a "Status" button that runs `/mnt/us/extensions/panel-control/bin/status.sh` through `Runtime.exec` and shows its output in a label. `dist/panel-control-booklet.bin` is the MRPI package (research notes: `.bin` bundles are made with KindleTool, `create ota2`-style update packages are the form MRPI accepts; confirm the exact KindleTool command and file name rules from KindleTool's help inside the container and write the result into `booklet/README.md`).

- [ ] **Step 1:** Write `SpikeKindlet` against the jars in `kdk/` and compile with `build.sh`. Expected: `dist/booklet.jar` builds with no errors.
- [ ] **Step 2:** Add the KindleTool packaging; run `sh booklet/build.sh`. Expected: `dist/panel-control-booklet.bin` exists and `kindletool convert`/`extract` on it inside the container lists the booklet files.
- [ ] **Step 3:** Commit.

### Task 4: On-device spike result and go / no-go **[HUMAN]**

**Files:**
- Create: `control/devices/kindle-ey21/booklet/README.md` (spike findings: what worked, exact install steps, firmware version, Kindlet jar version, Java target)

- [ ] **Step 1:** Copy `dist/panel-control-booklet.bin` to the device's `mrpackages` folder over SSH and report what the user must trigger for MRPI (the device has the `;log mrpi` dispatch; see `devices/kindle-ey21/README.md`). Do not change anything else on the device.
- [ ] **Step 2: [HUMAN]** The user opens the booklet from the library and checks, reporting each as pass or fail: (a) it appears and launches; (b) tapping the text field raises a usable keyboard; (c) Write creates `spike.txt` with the typed text, including a non-ASCII character; (d) Status shows the output of `status.sh`.
- [ ] **Step 3:** Record the results in `booklet/README.md`. If (a) fails with a "not signed" error, the worker may try signing with a keystore already on the device (copy it over SSH into a git-ignored folder) but must not change the device keystore; report and stop for the user's decision.
- [ ] **Step 4:** Commit, then stop and report. **Gate:** Part 2 starts only when (a) to (d) pass. Otherwise the controller and the user decide on the fbink fallback and revise the spec.

---

## Part 2: Conditional on the spike. Detailed after Task 4; outline only.

### Task 5: Standard config section and fixtures in the contract
Normative section in `control/contract/` (keys, required/optional, edge cases as pinned in the spec's "Contract edge cases") plus golden fixture files (valid and invalid). Extend the shell suite (`tests/`) so `load_config` is checked against every fixture. Interfaces produced: fixture directory `control/contract/config-fixtures/` with an `expected` file per fixture (parsed `url`, `token`, `device_name`, `send_serial`, or `invalid`).

### Task 6: `Config` reader/writer in Java with self-check
`booklet/src/panelcontrol/Config.java`: `static Config load(File)`, `void save(File)` (temp file + rename, UTF-8, preserves comments and unknown keys, rewrites only known keys), `String validate()` (null when ok, else message; rejects empty token and non-`http(s)://` URL). Self-check `ConfigCheck.java` (assert-based, runs in the container from `build.sh test`) against `control/contract/config-fixtures/` and the Review Focus cases (special characters, missing file, unwritable target, comment preservation).

### Task 7: The real UI
`booklet/src/panelcontrol/PanelControl.java` (Kindlet entry) and small screen classes: main screen (status line from `/tmp/panel-control.status`: `state`, age of `last_contact`, `last_error`; Start, Stop, Status on screen on/off), settings screen (URL, Token masked with a show toggle, Device, Send serial; Save, Save and restart, Back). Opens on settings when no config exists. After Save it tells the user a restart is needed. Remove the spike class.

### Task 8: `deploy.sh`, docs, hand checklist
Extend `deploy.sh` (or add `deploy-booklet.sh`) to push the `.bin` without touching `config`; update `control/devices/kindle-ey21/README.md`, `control/README.md` and `CLAUDE.md` (Status and commands); add the hand-test checklist from the spec. Run the full test suites (`pytest control`, `tests/run.sh`) and the booklet self-check.

## Self-review notes

- Spec coverage: layers and handover (Tasks 5-7), per-device container (2), MRPI install (3-4, 8), KUAL unchanged (no task touches it), spike gate (4), validation/first-launch/status (6-7), tests (5, 6, 8), device-keystore rule (Global Constraints, Task 4).
- Part 2 is deliberately outline-only (spec: "plan the rest in detail after the spike"); signatures there are the ones later tasks consume.
