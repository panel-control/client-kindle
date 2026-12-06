#!/bin/sh
# Usage: build.sh   Compiles src/**/*.java against kdk/ in a container and writes dist/booklet.jar
HERE=$(cd "$(dirname "$0")" && pwd)
if command -v podman >/dev/null; then CT=podman; UNS="--userns=keep-id"
elif command -v docker >/dev/null; then CT=docker; UNS="--user $(id -u):$(id -g)"
else echo "neither podman nor docker found" >&2; exit 1; fi
[ -f "$HERE"/kdk/Kindlet-2.2.jar ] || { echo "kdk/ missing: run fetch-kdk.sh first" >&2; exit 1; }
$CT build -q -t panel-booklet-ey21 "$HERE/build" >/dev/null || { echo "image build failed" >&2; exit 1; }
mkdir -p "$HERE/dist"
$CT run --rm $UNS --security-opt label=disable -v "$HERE/src:/src:ro" -v "$HERE/kdk:/kdk:ro" -v "$HERE/dist:/dist" panel-booklet-ey21 sh -c '
  set -e; rm -rf /dist/classes; mkdir -p /dist/classes
  javac -source 1.4 -target 1.4 -cp "/kdk/*" -d /dist/classes $(find /src -name "*.java")
  jar cf /dist/booklet.jar -C /dist/classes .' || { echo "build failed" >&2; exit 1; }
echo "built $HERE/dist/booklet.jar"
