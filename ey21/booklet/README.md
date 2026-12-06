
## Spike packaging notes

Throwaway spike (`src/spike/SpikeKindlet.java`, deleted later). Build and package: `sh build.sh` (podman, JDK 8 plus KindleTool v1.6.6 built from the pinned tag) writes `dist/booklet.jar` and `dist/update_panel-control-booklet.bin` (about 4.2 KB). Nothing here has been installed on the device yet.

Verified on the dev machine:
- Classes are Java 1.4 (major 48, `javap -v`). The jar `Kindlet-2.2.jar` has no `KTextField`/`KButton`/`KLabel`/`KPanel`; the toolkit is "AGUI, a subset of Swing", so the spike uses `javax.swing.JTextField/JButton/JLabel/JPanel`, `AbstractKindlet` and `KindletContext.getRootContainer()`. It compiles against the jar. Whether these Swing classes behave (keyboard on focus, touch) is exactly what the device spike tests; `OnscreenKeyboardManager` (via `getOnscreenKeyboardManager()`) exists if the keyboard needs raising by hand.
- `kindletool convert -i` / `extract` on the `.bin` show an OTA V2, signed (jailbreak developer key `pubdevkey01`, KindleTool's default), for the 6 Paperwhite 1 models, containing `install-panel-control-booklet.sh`, `panel-control-booklet.azw2` and their `.sig` files.

Commands: `kindletool create ota2 -d paperwhite install-panel-control-booklet.sh panel-control-booklet.azw2 update_panel-control-booklet.bin`, run from inside the payload directory (otherwise absolute paths are archived). KindleTool refuses output names not matching `update*.bin`, hence the file name. `.sh` files in an OTA are treated as update scripts. The install script copies the `.azw2` (our jar renamed) to `/mnt/us/documents/`.

Manifest (`manifest/MANIFEST.MF`): `Main-Class: spike.SpikeKindlet`, `Application-Name`, `Application-Version`, and the extension entries `Extension-List: Kindlet`, `Kindlet-Extension-Name: com.amazon.kindle.kindlet`, `Kindlet-Specification-Version: 2.2`, `Kindlet-Implementation-Vendor-Id: com.amazon`.

Unverified (from memory of KUAL/KDK conventions, not checkable here):
- The exact manifest attribute names the Kindle booklet loader requires (the Kindlet-2.2 jar documents none). If the title does not launch, compare with the manifest of the installed KUAL jar on the device first.
- Whether the jar must carry its own signature even when installed via MRPI (design assumption: the `.bin` signature suffices; the device's `developer.keystore` is the fallback, never to be modified without approval).
- Whether the `.azw2` must be a plain jar or needs a header/`.sdr`, and whether OTA scripts run with their directory as cwd (the script uses `dirname "$0"`). The install route (MRPI vs. mrpackages folder, file naming such as `Update_*_install.bin`) needs checking on the MRInstaller already on the device.
- Kindlet-2.2 vs. the device's own kindlet jar (see `fetch-kdk.sh`) match.
