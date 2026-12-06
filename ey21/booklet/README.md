
## Spike packaging notes

Throwaway spike (`src/spike/SpikeKindlet.java`, deleted later). Build and package: `sh build.sh` (podman, JDK 8 plus KindleTool v1.6.6 built from the pinned tag) writes `dist/booklet.jar` and `dist/update_panel-control-booklet.bin` (about 4.2 KB). Nothing here has been installed on the device yet.

Verified on the dev machine:
- Classes are Java 1.4 (major 48, `javap -v`). The jar `Kindlet-2.2.jar` has no `KTextField`/`KButton`/`KLabel`/`KPanel`; the toolkit is "AGUI, a subset of Swing", so the spike uses `javax.swing.JTextField/JButton/JLabel/JPanel`, `AbstractKindlet` and `KindletContext.getRootContainer()`. It compiles against the jar. Whether these Swing classes behave (keyboard on focus, touch) is exactly what the device spike tests; `OnscreenKeyboardManager` (via `getOnscreenKeyboardManager()`) exists if the keyboard needs raising by hand.
- `kindletool convert -i` / `extract` on the `.bin` show an OTA V2, signed (jailbreak developer key `pubdevkey01`, KindleTool's default), for the 6 Paperwhite 1 models, containing `install-panel-control-booklet.sh`, `panel-control-booklet.azw2` and their `.sig` files.

Commands: `kindletool create ota2 -d paperwhite install-panel-control-booklet.sh panel-control-booklet.azw2 update_panel-control-booklet.bin`, run from inside the payload directory (otherwise absolute paths are archived). KindleTool refuses output names not matching `update*.bin`, hence the file name. `.sh` files in an OTA are treated as update scripts. The install script copies the `.azw2` (our jar renamed) to `/mnt/us/documents/`.

Manifest (`manifest/MANIFEST.MF`), verified against the real KUAL booklet on the device (`KUAL-KDK-2.0.azw2`, a plain jar). KUAL's attribute set, for reference: `Manifest-Version`, `SDK-Specification-Version: 2.0`, `Implementation-Title`, `Implementation-Version`, `Amazon-Cover-Image: KindleLauncher.jpg` (jpg inside the jar), `Extension-List: SDK`, `Implementation-Vendor`, `Main-Class`, `Toolbar-Mode: persistent`, `Font-Size-Mode: point`, `SDK-Extension-Name: com.amazon.kindle.kindlet`. The spike uses the same set (cover is a placeholder jpg generated at build time by `build/MakeCover.java`, nothing binary committed).

**Most likely failure point: the jar is not signed.** KUAL's jar carries `META-INF/DNTEST|DITEST|DKTEST.SF/.RSA`; ours has none. If the title appears but will not launch, signing (key material, device developer keystore) is the next decision, and it is the user's.

Still unverified:
- Whether the `.bin` signature suffices without a jar signature (see above).
- Whether the `.azw2` can be the plain jar renamed (KUAL's is a plain jar, so likely yes) and whether OTA scripts run with their directory as cwd (the script uses `dirname "$0"`). How MRInstaller picks up the `.bin` and its file naming (`Update_*_install.bin`) needs checking on the device.
- Kindlet-2.2 (compile jar) vs. the device's own kindlet jar.
