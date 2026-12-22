"""Finds things on the Android screen by the words on them. Usage: ui.py wait|gone|tap|scroll TEXT, or bars"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET


def screen():
    """Every labelled thing on screen as (label, bounds)."""
    subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui.xml"], capture_output=True, timeout=60)
    out = subprocess.run(["adb", "exec-out", "cat", "/sdcard/ui.xml"], capture_output=True, timeout=30).stdout
    subprocess.run(["adb", "shell", "rm", "-f", "/sdcard/ui.xml"], capture_output=True, timeout=30)
    try:
        root = ET.fromstring(out)
    except ET.ParseError:
        return []
    found = []
    for node in root.iter("node"):
        box = [int(n) for n in re.findall(r"-?\d+", node.get("bounds", ""))]
        for label in (node.get("text"), node.get("content-desc")):
            if label and len(box) == 4 and box[2] > box[0] and box[3] > box[1]:
                found.append((label, box))
    return found


def match(text, things):
    exact = [t for t in things if t[0] == text]
    return (exact or [t for t in things if text in t[0]] or [None])[0]


def clear_of_bars():
    """Every label has to sit between the status bar and the navigation bar."""
    dump = subprocess.run(["adb", "shell", "dumpsys", "window"], capture_output=True, text=True, timeout=60).stdout
    frames = dict(re.findall(r"type=(statusBars|navigationBars)\s+frame=\[(-?\d+,-?\d+\]\[-?\d+,-?\d+)\]", dump))
    if len(frames) < 2:
        print("Could not read the system bars", file=sys.stderr)
        return 1
    top = int(re.findall(r"-?\d+", frames["statusBars"])[3])
    bottom = int(re.findall(r"-?\d+", frames["navigationBars"])[1])
    things = [t for t in screen() if not re.search(r"^(\d+:\d+|Battery|Android System|Wi)", t[0])]
    under = [t for t in things if t[1][1] < top or t[1][3] > bottom]
    print(f"Bars end at {top} and start at {bottom}; {len(things)} labels, highest {min(t[1][1] for t in things)}, lowest {max(t[1][3] for t in things)}")
    if under:
        print(f"Under a system bar: {under}", file=sys.stderr)
    return 1 if under else 0


def main(action, text=""):
    if action == "bars":
        return clear_of_bars()
    seen = []
    for _ in range(20):
        seen = screen()
        hit = match(text, seen)
        if action == "gone":
            if seen and not hit:
                return 0
        elif hit:
            x, y = (hit[1][0] + hit[1][2]) // 2, (hit[1][1] + hit[1][3]) // 2
            if action == "tap":
                subprocess.run(["adb", "shell", "input", "tap", str(x), str(y)], check=True)
            return 0
        elif action == "scroll" and seen:
            size = subprocess.run(["adb", "shell", "wm", "size"], capture_output=True, text=True).stdout
            w, h = (int(n) for n in re.findall(r"(\d+)x(\d+)", size)[-1])
            # Down for the first tries, then back up in case it was above.
            a, b = (0.7, 0.4) if _ < 8 else (0.4, 0.7)
            subprocess.run(["adb", "shell", "input", "swipe", str(w // 2), str(int(h * a)), str(w // 2), str(int(h * b)), "300"], check=True)
        time.sleep(1)
    print(f"{action} {text!r} failed. On screen: {[t[0] for t in seen]}", file=sys.stderr)
    return 1


if __name__ == "__main__":
    sys.exit(main(*sys.argv[1:]))
