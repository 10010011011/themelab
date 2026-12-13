#!/usr/bin/env python3
"""Drives the launcher on the emulator: add from the drawer, drag, restart, remove, settings, drawer styles.
Writes screenshots to out/ and prints PASS/FAIL lines. Exit code 1 if any check failed."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET

OUT = "out"
failures = 0
KNOWN_LABELS = {"Calendar", "Camera", "Chrome", "Contacts", "Drive", "Files", "Gmail", "Google",
                "Maps", "Messages", "Phone", "Photos", "Settings", "YouTube", "Clock"}


def adb(*args, binary=False):
    r = subprocess.run(["adb", *args], capture_output=True)
    return r.stdout if binary else r.stdout.decode(errors="replace")


def sh(cmd):
    return adb("shell", cmd)


def shot(name):
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", binary=True))


def nodes():
    sh("uiautomator dump /sdcard/ui.xml")
    raw = adb("exec-out", "cat", "/sdcard/ui.xml", binary=True)
    try:
        root = ET.fromstring(raw)
    except ET.ParseError:
        return []
    found = []
    for n in root.iter("node"):
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
        if m:
            found.append({"text": n.get("text", ""), "box": tuple(int(v) for v in m.groups())})
    return found


def find(text, retries=3):
    for _ in range(retries):
        for n in nodes():
            if n["text"] == text:
                return n
        time.sleep(1)
    return None


def center(n):
    x1, y1, x2, y2 = n["box"]
    return (x1 + x2) // 2, (y1 + y2) // 2


def icon_point(label_node):
    """A point on the icon above a label."""
    x1, y1, x2, y2 = label_node["box"]
    return (x1 + x2) // 2, y1 - 2 * (y2 - y1)


def tap(n):
    x, y = center(n)
    sh(f"input tap {x} {y}")


def long_press(x, y, ms=1100):
    sh(f"input swipe {x} {y} {x} {y} {ms}")


def drag(x1, y1, x2, y2, hold=1.2, steps=10):
    sh(f"input motionevent DOWN {x1} {y1}")
    time.sleep(hold)
    for i in range(1, steps + 1):
        sh(f"input motionevent MOVE {x1 + (x2 - x1) * i // steps} {y1 + (y2 - y1) * i // steps}")
        time.sleep(0.05)
    sh(f"input motionevent UP {x2} {y2}")


def check(name, ok, detail=""):
    global failures
    if not ok:
        failures += 1
    print(("PASS " if ok else "FAIL ") + name + ((" " + detail) if detail else ""), flush=True)
    return ok


def open_home_settings(w, h):
    long_press(w // 2, h * 62 // 100)
    time.sleep(1.5)
    entry = find("Home settings")
    if not check("long-press on empty space shows the home menu", entry is not None):
        return False
    tap(entry)
    time.sleep(1.5)
    return True


def main():
    w, h = [int(v) for v in re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]]

    sh("input keyevent KEYCODE_HOME")
    time.sleep(3)
    shot("b1-home")
    check("clock widget shows the time", any(re.fullmatch(r"\d{1,2}:\d{2}", n["text"]) for n in nodes()))

    # 1. Add the Clock app from the drawer.
    sh(f"input swipe {w // 2} {h * 85 // 100} {w // 2} {h * 30 // 100} 300")
    time.sleep(2)
    app = find("Clock")
    if not check("drawer lists the Clock app", app is not None):
        return
    x, y = center(app)
    long_press(x, y)
    time.sleep(1.5)
    shot("b2-app-menu")
    add = find("Add to home")
    if not check("long-press in the drawer offers Add to home", add is not None):
        return
    tap(add)
    time.sleep(2.5)
    shot("b3-added")
    placed = find("Clock")
    if not check("Clock icon is on the home screen", placed is not None):
        return
    p0 = center(placed)

    # 2. Drag it to another cell.
    gx, gy = icon_point(placed)
    drag(gx, gy, min(w - 40, gx + w // 2), gy + h // 7)
    time.sleep(1.5)
    shot("b4-moved")
    moved = find("Clock")
    p1 = center(moved) if moved else None
    check("dragging moves the icon", p1 is not None and (abs(p1[0] - p0[0]) > w // 8 or abs(p1[1] - p0[1]) > h // 16),
          f"{p0} -> {p1}")
    if p1 is None:
        return

    # 3. A restart keeps the layout.
    sh("am force-stop app.themelab.launcher")
    time.sleep(1)
    sh("input keyevent KEYCODE_HOME")
    time.sleep(4)
    shot("b5-restarted")
    again = find("Clock")
    check("layout survives a restart",
          again is not None and abs(center(again)[0] - p1[0]) < 8 and abs(center(again)[1] - p1[1]) < 8)
    if again is None:
        return

    # 4. Long-press without moving opens the item menu; Remove from home removes it.
    gx, gy = icon_point(again)
    long_press(gx, gy, 1300)
    time.sleep(1.5)
    shot("b6-item-menu")
    remove = find("Remove from home")
    if check("long-press on an icon shows its menu", remove is not None):
        tap(remove)
        time.sleep(2)
        check("Remove from home removes the icon", find("Clock", retries=1) is None)
    shot("b7-removed")

    # 5. Settings: side tray.
    if not open_home_settings(w, h):
        return
    shot("b8-settings")
    tray = find("Side tray")
    if not check("settings list the drawer styles", tray is not None):
        return
    tap(tray)
    time.sleep(1)
    done = find("Done")
    if done is not None:
        tap(done)
    time.sleep(1.5)
    sh(f"input swipe {w - 6} {h // 2} {w // 4} {h // 2} 300")
    time.sleep(2)
    shot("b9-tray")
    check("side tray opens from the right edge", find("Search apps") is not None)
    sh("input keyevent KEYCODE_HOME")
    time.sleep(2)

    # 6. Settings: no drawer, every app on the home pages.
    if not open_home_settings(w, h):
        return
    nodrawer = find("No drawer (all apps on home)")
    if not check("settings list the no-drawer style", nodrawer is not None):
        return
    tap(nodrawer)
    time.sleep(1)
    done = find("Done")
    if done is not None:
        tap(done)
    time.sleep(3)
    shot("b10-no-drawer")
    labels = {n["text"] for n in nodes()} & KNOWN_LABELS
    check("no-drawer style puts apps on the home screen", len(labels) >= 4, str(sorted(labels)))


if __name__ == "__main__":
    main()
    print("DRIVER", "PASS" if failures == 0 else "FAIL", flush=True)
    raise SystemExit(1 if failures else 0)
