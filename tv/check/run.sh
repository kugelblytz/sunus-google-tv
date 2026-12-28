#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
src=tv/src/main/java/de/kugelblytz/sunustv
tmp=$(mktemp -d ./tv/check/.classes.XXXXXX)
trap 'rm -rf "$tmp"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17 -d "$tmp" \
  "$src/Speaker.java" "$src/PcmServer.java" "$src/Policy.java" tv/check/Check.java
java -cp "$tmp" de.kugelblytz.sunustv.Check "$src"/*.java
