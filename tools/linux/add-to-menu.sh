#!/bin/sh
# Adds HAfx Studio to this user's application menu, pointing at the folder this script is in.
# Undo it by deleting the file it names.
set -eu
here="$(cd "$(dirname "$0")" && pwd)"
menu="${XDG_DATA_HOME:-$HOME/.local/share}/applications"
mkdir -p "$menu"
cat > "$menu/hafx-studio.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=HAfx Studio
Comment=Design haptic effects and the sounds that go with them
Exec="$here/hafx-studio"
Icon=$here/lib/HAfx Studio.png
Terminal=false
Categories=AudioVideo;Audio;AudioVideoEditing;
EOF
echo "Added $menu/hafx-studio.desktop"
