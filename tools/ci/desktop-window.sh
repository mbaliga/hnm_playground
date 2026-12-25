#!/usr/bin/env bash
# Opens the installed app in a virtual display, checks that it stays up with a window on screen, and
# saves a picture of it. Usage: desktop-window.sh APP PICTURE
set -euo pipefail
app="$1"; picture="$2"
export XDG_DATA_HOME="$(mktemp -d)"
xvfb-run -a -s "-screen 0 1280x900x24" bash -c '
  "$1" > "$XDG_DATA_HOME/out.log" 2>&1 &
  pid=$!
  for _ in $(seq 40); do
    sleep 1
    kill -0 $pid 2>/dev/null || { echo "The app closed by itself:"; cat "$XDG_DATA_HOME/out.log"; exit 1; }
    xwininfo -root -tree | grep -q "\"HAfx Studio\"" && break
  done
  xwininfo -root -tree | grep "\"HAfx Studio\"" || { echo "No window appeared"; cat "$XDG_DATA_HOME/out.log"; exit 1; }
  sleep 4
  kill -0 $pid
  import -window root "$2"
  kill $pid
' _ "$app" "$picture"
