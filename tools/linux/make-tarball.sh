#!/usr/bin/env bash
# Packs the application folder that `./gradlew :ui:createDistributable` makes into a .tar.gz that runs
# from anywhere, for distributions that don't use .deb packages. Usage: make-tarball.sh OUTPUT_DIR
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
out="$(mkdir -p "$1" && cd "$1" && pwd)"
version="$(sed -n 's/^hafx.versionName=//p' "$root/gradle.properties")"
app="$root/ui/build/compose/binaries/main/app/HAfx Studio"
[ -x "$app/bin/HAfx Studio" ] || { echo "Run ./gradlew :ui:createDistributable first" >&2; exit 1; }

case "$(uname -m)" in x86_64) arch=x64 ;; aarch64) arch=arm64 ;; *) arch="$(uname -m)" ;; esac
name="hafx-studio-$version-linux-$arch"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
cp -r "$app" "$work/$name"
ln -s "bin/HAfx Studio" "$work/$name/hafx-studio"
cp "$root/LICENSE" "$work/$name/"
cp "$root/tools/linux/add-to-menu.sh" "$work/$name/"
tar -C "$work" --owner=0 --group=0 -czf "$out/$name.tar.gz" "$name"
echo "$out/$name.tar.gz"
