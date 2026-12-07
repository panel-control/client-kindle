
## Spike packaging notes

Throwaway spike (`src/spike/SpikeKindlet.java`, deleted later). Build and package: `sh build.sh` (podman, JDK 8 plus KindleTool v1.6.6 built from the pinned tag) writes `dist/booklet.jar` and `dist/update_panel-control-booklet.bin` (about 9 KB, signed, see below). The signed spike has been installed on the PW1: launch and the on-screen keyboard PASS; file write and `Runtime.exec` failed with `AccessControlException` (sandbox) before the Jailbreak change below.

Verified on the dev machine:
- Classes are Java 1.4 (major 48, `javap -v`). The jar `Kindlet-2.2.jar` has no `KTextField`/`KButton`/`KLabel`/`KPanel`; the toolkit is "AGUI, a subset of Swing", so the spike uses `javax.swing.JTextField/JButton/JLabel/JPanel`, `AbstractKindlet` and `KindletContext.getRootContainer()`. It compiles against the jar. Whether these Swing classes behave (keyboard on focus, touch) is exactly what the device spike tests; `OnscreenKeyboardManager` (via `getOnscreenKeyboardManager()`) exists if the keyboard needs raising by hand.
- `kindletool convert -i` / `extract` on the `.bin` show an OTA V2, signed (jailbreak developer key `pubdevkey01`, KindleTool's default), for the 6 Paperwhite 1 models, containing `install-panel-control-booklet.sh`, `panel-control-booklet.azw2` and their `.sig` files.

Commands: `kindletool create ota2 -d paperwhite install-panel-control-booklet.sh panel-control-booklet.azw2 update_panel-control-booklet.bin`, run from inside the payload directory (otherwise absolute paths are archived). KindleTool refuses output names not matching `update*.bin`, hence the file name. `.sh` files in an OTA are treated as update scripts. The install script copies the `.azw2` (our jar renamed) to `/mnt/us/documents/`.

Manifest (`manifest/MANIFEST.MF`), verified against the real KUAL booklet on the device (`KUAL-KDK-2.0.azw2`, a plain jar). KUAL's attribute set, for reference: `Manifest-Version`, `SDK-Specification-Version: 2.0`, `Implementation-Title`, `Implementation-Version`, `Amazon-Cover-Image: KindleLauncher.jpg` (jpg inside the jar), `Extension-List: SDK`, `Implementation-Vendor`, `Main-Class`, `Toolbar-Mode: persistent`, `Font-Size-Mode: point`, `SDK-Extension-Name: com.amazon.kindle.kindlet`. The spike uses the same set (cover is a placeholder jpg generated at build time by `build/MakeCover.java`, nothing binary committed).

**Confirmed failure point (unsigned jar): "This item is not signed by an authorized developer". Fixed by the signing section below.** Original note: KUAL's jar carries `META-INF/DNTEST|DITEST|DKTEST.SF/.RSA`; ours has none. If the title appears but will not launch, signing (key material, device developer keystore) is the next decision, and it is the user's.

Still unverified:
- Whether the `.bin` signature suffices without a jar signature (see above).
- Whether the `.azw2` can be the plain jar renamed (KUAL's is a plain jar, so likely yes) and whether OTA scripts run with their directory as cwd (the script uses `dirname "$0"`). How MRInstaller picks up the `.bin` and its file naming (`Update_*_install.bin`) needs checking on the device.
- Kindlet-2.2 (compile jar) vs. the device's own kindlet jar.

## Signing

The Kindle only launches booklets signed by a key in its `/var/local/java/keystore/developer.keystore`. `build.sh` signs `dist/booklet.jar` (before it is renamed to `.azw2` and packaged) with three of that keystore's keys, `dktest`, `ditest`, `dntest` (RSA-2048, signature files `DKTEST|DITEST|DNTEST` in `META-INF`), exactly like the KUAL jar. These are the community test keys (password `password`, public, shipped to every jailbroken Kindle, see the MobileRead Kindlet Developer HowTo), so using them is standard practice and needs no secret handling.

`sh fetch-keystore.sh <ssh-host>` copies the keystore from the device (read-only `cat`, the device file is never modified) to `keys/developer.keystore`. `keys/` is git-ignored: never commit it. `build.sh` fails if it is missing. Verify: `jarsigner -verify` in the build image; signer SHA-256 fingerprints must be `05:AB:62..` (dn), `65:1A:54..` (di), `C1:9D:C7..` (dk).

## Permissions (ixtab Jailbreak)

What: the Kindlet sandbox denies file writes and `Runtime.exec`. ixtab's Jailbreak front-end (`ixtab.jailbreak.Jailbreak`, the mechanism KUAL uses) asks the device-side jailbreak back-end for `AllPermission` via `getContext().requestPermission(new AllPermission())`; `SpikeKindlet.create()` does this and shows the outcome (or exception class and message, 120 chars) in the label. Needs the back-end installed on the device (as with KUAL) and the jar signed by a trusted key (it is).

Origin and licence: `third_party/ixtab-jailbreak/` (unmodified sources, WTFPL, see `LICENSE` and `ORIGIN.txt` there).

Build: `build.sh` compiles `src/` and `third_party/` together at 1.4 and puts the classes in the jar before signing. `org.json.simple.parser.ParseException` (provided by the device) is compiled against a stub in `build/stubs/`, which is not packaged.

## Spike device test

The package is rebuilt by `build.sh`; stage `dist/update_panel-control-booklet.bin` in `/mnt/us/mrpackages/` and run `;log mrpi` to install it.

How MRPI works here (read from the device): `MRInstaller/bin/mrinstaller.sh launch_installer` enters `/mnt/us/mrpackages`, processes every `*.bin` (any name, `update_*.bin` is fine), extracts it with KindleTool, remounts rootfs rw, runs the package's `.sh` scripts, deletes the processed `.bin` and prints "A reboot would be recommended". Log: `/mnt/us/extensions/MRInstaller/log/mrinstaller.log` (ends with `Success! :)` or `Hu oh... Got return code N`). `extensions/renameotabin` is unrelated (it renames `otaupd`/`otav3` and reboots): do not use it.

Steps on the Kindle:
1. Go to the home screen, tap the search bar, type `;log mrpi` and submit (alternative: KUAL, "Helper", "Install MR Packages").
2. The screen shows "Launching the MR installer" and progress. Wait until it finishes; tap/reboot only if it says so.
3. Open the library: a book "panel-control-booklet" (title from the manifest) should appear in `documents`. It may need a minute to be indexed, or a restart.
4. Tap it to launch the booklet.

Checklist (report pass or fail for each):
- (a) The booklet appears in the library and launches (if it shows "not signed" or similar, report the exact message).
- (b) Tapping the text field raises a usable keyboard.
- (c) Write creates `/mnt/us/extensions/panel-control/spike.txt` with the typed text, including a non-ASCII character (type e.g. `aeoe-ä`).
- (d) Status shows the output of `status.sh`.

Checks over ssh afterwards (read-only):
```
ssh -q kindle-pw1 'tail -30 /mnt/us/extensions/MRInstaller/log/mrinstaller.log; ls -l /mnt/us/documents /mnt/us/mrpackages'
ssh -q kindle-pw1 'cat /mnt/us/extensions/panel-control/spike.txt; od -c /mnt/us/extensions/panel-control/spike.txt'   # expect UTF-8 bytes (ä = 303 244)
ssh -q kindle-pw1 'tail -50 /var/log/messages | grep -i -E "kindlet|booklet|panel-control|exception"'
```
Kindlet errors also land in `/var/log/messages` (and possibly `/mnt/us/documents/*.log` or `/tmp`); `ssh kindle-pw1 'ls -lt /tmp | head'` helps.

Remove the spike from the device again (not yet run):
```
rm /mnt/us/documents/panel-control-booklet.azw2
rm -f /mnt/us/extensions/panel-control/spike.txt
rm -f /mnt/us/mrpackages/update_panel-control-booklet.bin   # only if MRPI did not run
```
MRPI itself changes nothing else (the script only copies the `.azw2`). Do not remove or edit anything else.
