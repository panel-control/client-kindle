#!/bin/sh
# Usage: build.sh [test]   (test: ConfigCheck + UiLogicCheck only)    Compiles src/**/*.java against kdk/ in a container and writes dist/booklet.jar
HERE=$(cd "$(dirname "$0")" && pwd)
if command -v podman >/dev/null; then CT=podman; UNS="--userns=keep-id"
elif command -v docker >/dev/null; then CT=docker; UNS="--user $(id -u):$(id -g)"
else echo "neither podman nor docker found" >&2; exit 1; fi
if [ "$1" = test ]; then
  # Config and UiLogic have no KDK dependency: compile them with the Check classes at class major 48 and run against the contract fixtures
  $CT build -q -t panel-booklet-ey21 "$HERE/build" >/dev/null || { echo "image build failed" >&2; exit 1; }
  $CT run --rm $UNS --security-opt label=disable -v "$HERE/src:/src:ro" -v "$HERE/../../../contract/config-fixtures:/fixtures:ro" panel-booklet-ey21 sh -c '
    set -e; rm -rf /tmp/t; mkdir /tmp/t
    javac -encoding UTF-8 -source 1.4 -target 1.4 -d /tmp/t /src/panelcontrol/Config.java /src/panelcontrol/ConfigCheck.java /src/panelcontrol/UiLogic.java /src/panelcontrol/UiLogicCheck.java
    java -cp /tmp/t panelcontrol.ConfigCheck /fixtures
    java -cp /tmp/t panelcontrol.UiLogicCheck'
  exit $?
fi
[ -f "$HERE"/kdk/Kindlet-2.2.jar ] || { echo "kdk/ missing: run fetch-kdk.sh first" >&2; exit 1; }
[ -f "$HERE"/keys/developer.keystore ] || { echo "keys/developer.keystore missing: run fetch-keystore.sh first" >&2; exit 1; }
$CT build -q -t panel-booklet-ey21 "$HERE/build" >/dev/null || { echo "image build failed" >&2; exit 1; }
mkdir -p "$HERE/dist" "$HERE/src"
rm -f "$HERE"/dist/*.bin "$HERE"/dist/booklet.jar
$CT run --rm $UNS --security-opt label=disable -v "$HERE/src:/src:ro" -v "$HERE/third_party:/third_party:ro" -v "$HERE/manifest:/manifest:ro" -v "$HERE/build:/build:ro" -v "$HERE/package:/package:ro" -v "$HERE/kdk:/kdk:ro" -v "$HERE/keys:/keys:ro" -v "$HERE/dist:/dist" panel-booklet-ey21 sh -c '
  set -e; rm -rf /dist/classes; mkdir -p /dist/classes
  # ParseException stub is compile-only: the device back-end provides the real class
  rm -rf /tmp/stubs; mkdir /tmp/stubs; javac -encoding UTF-8 -source 1.4 -target 1.4 -d /tmp/stubs $(find /build/stubs -name "*.java")
  javac -encoding UTF-8 -source 1.4 -target 1.4 -cp "/kdk/*:/tmp/stubs" -d /dist/classes $(find /src /third_party -name "*.java" ! -name "*Check.java")
  javac -encoding UTF-8 -d /tmp /build/MakeCover.java && java -Djava.awt.headless=true -cp /tmp MakeCover /dist/classes/cover.jpg
  jar cfm /dist/booklet.jar /manifest/MANIFEST.MF -C /dist/classes .
  # the device trusts the community test keys dk/di/dn (public password "password"); same three signatures as KUAL
  for k in dktest ditest dntest; do
    jarsigner -keystore /keys/developer.keystore -storepass password -sigfile $(echo $k | tr a-z A-Z) /dist/booklet.jar $k >/dev/null
  done
  jarsigner -verify -keystore /keys/developer.keystore /dist/booklet.jar | grep -q "jar verified" || { echo "jarsigner -verify failed" >&2; exit 1; }
  # MRPI package: OTA V2 for PW1; the .sh in it is the update script, the jar ships as .azw2
  rm -rf /dist/pkg; mkdir -p /dist/pkg; cp /package/*.sh /dist/pkg/
  cp /dist/booklet.jar /dist/pkg/panel-control-booklet.azw2
  (cd /dist/pkg && kindletool create ota2 -d paperwhite * /dist/update_panel-control-booklet.bin >/dev/null)' || { echo "build failed" >&2; exit 1; }
echo "built $HERE/dist/booklet.jar and dist/update_panel-control-booklet.bin"
