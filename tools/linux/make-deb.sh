#!/usr/bin/env bash
# Takes the .deb that `./gradlew :ui:packageDeb` makes and gives it a normal Debian menu entry. jpackage
# adds the entry from an install script that fails, and leaves the package half installed, on systems
# without a desktop menu folder (servers, some light window managers). Shipping the file needs no script.
# Usage: make-deb.sh OUTPUT_DIR
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
out="$(mkdir -p "$1" && cd "$1" && pwd)"
built=("$root"/ui/build/compose/binaries/main/deb/*.deb)
[ -f "${built[0]}" ] || { echo "Run ./gradlew :ui:packageDeb first" >&2; exit 1; }

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
dpkg-deb -R "${built[0]}" "$work/package"
mkdir -p "$work/package/usr/share/applications" "$work/package/usr/bin"
mv "$work"/package/opt/hafx-studio/lib/*.desktop "$work/package/usr/share/applications/hafx-studio.desktop"
sed -i '/^MimeType=$/d' "$work/package/usr/share/applications/hafx-studio.desktop"
ln -s "/opt/hafx-studio/bin/HAfx Studio" "$work/package/usr/bin/hafx-studio"
rm -f "$work"/package/DEBIAN/{preinst,postinst,prerm,postrm}
sed -i 's/, xdg-utils\b//' "$work/package/DEBIAN/control"
dpkg-deb --root-owner-group -b "$work/package" "$out/$(basename "${built[0]}")"
