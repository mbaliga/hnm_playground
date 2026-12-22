#!/usr/bin/env bash
# First run of the Android app on an emulator: make an effect, save it, restart, find it again.
# An emulator has no motor; this proves the app works, not how it feels.
# Usage: emulator-smoke.sh APP_APK TEST_APK PICTURES_DIR
set -euo pipefail
app="$1"; tests="$2"; pictures="$3"
id=dev.hnm.workbench.android
here="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$pictures"
ui() { python3 "$here/ui.py" "$@"; }
shot() { adb exec-out screencap -p > "$pictures/$1.png"; }
crashes() { adb logcat -d -b crash | grep -A 20 "FATAL EXCEPTION" || true; }
finish() { code=$?; [ $code = 0 ] || { shot failure; adb logcat -d -t 400 > "$pictures/logcat.txt"; crashes; }; }
trap finish EXIT

# No animations: faster, and it exercises the reduced-motion path.
for scale in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $scale 0; done
adb shell settings put secure immersive_mode_confirmations confirmed

echo "== Device tests: audio output, storage, sound files"
adb install -r -t "$tests"
result="$(adb shell am instrument -w dev.hnm.workbench.runtime.test/android.test.InstrumentationTestRunner)"
echo "$result"
grep -q "^OK (" <<< "$result"

echo "== First run"
adb install -r "$app"
adb logcat -c
adb shell am start -W -n $id/.WorkbenchActivity
ui wait "Make something you can feel"
ui bars
shot 1-first-run
ui tap "metal tap"
ui wait "Hear & feel it"
shot 2-made
ui tap "Save"
ui wait "Saved ✓"

echo "== Every way in opens, and Back returns"
for source in "From a sound" Rhythm Material Texture Motion Blend; do
  ui scroll "$source"
  ui tap "$source"
  ui gone "Make something you can feel"
  [ "$source" = "From a sound" ] && { ui wait "Choose a sound file"; shot 3-from-a-sound; }
  adb shell input keyevent KEYCODE_BACK
  ui scroll "Or start from"
done

echo "== Editor"
ui scroll "Refine or export"
ui tap "Refine or export"
ui wait "tap to rename"
shot 4-editor
adb shell input keyevent KEYCODE_BACK
ui scroll "Or start from"
ui tap "Device"
ui wait "Files & backup"
shot 5-device

echo "== Restart: the saved effect is still there"
adb shell am force-stop $id
adb shell am start -W -n $id/.WorkbenchActivity
ui wait "Yours"
ui wait "Metal tap"
shot 6-after-restart

echo "== Rotation"
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
sleep 3
ui wait "Yours"
shot 7-landscape
adb shell settings put system user_rotation 0

found="$(crashes)"
[ -z "$found" ] || { echo "$found"; exit 1; }
echo "First run passed"
