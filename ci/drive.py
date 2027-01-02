#!/usr/bin/env python3
"""Drives the launcher on the emulator: add from the drawer, drag, drag to another page, restart, remove, widgets,
settings, drawer styles.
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


def density():
    m = re.findall(r"(\d+)", sh("wm density"))
    return int(m[-1]) / 160.0 if m else 2.0


def find(text, retries=3):
    for _ in range(retries):
        for n in nodes():
            if n["text"] == text:
                return n
        time.sleep(1)
    return None


def find_scroll(text, w, h, turns=5):
    """Like find, but looks further down the page when the text is not on the screen."""
    for _ in range(turns):
        n = find(text, retries=1)
        if n is not None:
            return n
        sh(f"input swipe {w // 2} {h * 75 // 100} {w // 2} {h * 40 // 100} 400")
        time.sleep(1)
    return None


def center(n):
    x1, y1, x2, y2 = n["box"]
    return (x1 + x2) // 2, (y1 + y2) // 2


def icon_point(label_node):
    """A point on the icon above a label."""
    x1, y1, x2, y2 = label_node["box"]
    if y2 - y1 > 45 * density():  # the node is the whole icon with its label
        return (x1 + x2) // 2, y1 + (y2 - y1) // 3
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


def empty_spot(w, h):
    """Picks a wallpaper point on the home grid not covered by any app label or icon."""
    boxes = [n["box"] for n in nodes() if n["text"] in KNOWN_LABELS or n["text"] in ("ThemeLab", "TMoble", "Voice Search", "YT Music")]
    candidates = [
        (w * 88 // 100, h * 75 // 100),  # bottom-right empty cell when 15 apps sit on page 0
        (w * 94 // 100, h * 50 // 100),  # right margin
        (w * 6 // 100, h * 50 // 100),   # left margin
        (w // 2, h * 62 // 100),         # legacy center spot
    ]
    d = density()
    for x, y in candidates:
        if all(not (x1 - 12 * d <= x <= x2 + 12 * d and y1 - 56 * d <= y <= y2 + 12 * d) for x1, y1, x2, y2 in boxes):
            return x, y
    return candidates[0]


def open_home_settings(w, h, page=None):
    """Long-press on an empty place, Home settings, and from there one of its pages."""
    ex, ey = empty_spot(w, h)
    long_press(ex, ey)
    time.sleep(1.5)
    entry = find("Home settings")
    if not check("long-press on empty space shows the home menu", entry is not None):
        return False
    tap(entry)
    time.sleep(1.5)
    if page is None:
        return True
    row = find_scroll(page, w, h)
    if not check(f"home settings have {page}", row is not None):
        return False
    tap(row)
    time.sleep(1.5)
    return True


def carry_to_next_page(w, h):
    """The drag that used to fail: wait at the right edge until the page turns, then let go on the new page."""
    icon = find("Clock")
    if icon is None:
        return
    x, y = icon_point(icon)
    edge = w - int(8 * density())
    sh(f"input motionevent DOWN {x} {y}")
    time.sleep(1.2)
    for i in range(1, 9):
        sh(f"input motionevent MOVE {x + (edge - x) * i // 8} {y}")
    time.sleep(1.6)
    shot("b4b-at-the-edge")
    for i in range(1, 9):
        sh(f"input motionevent MOVE {edge + (w // 2 - edge) * i // 8} {y + (h // 2 - y) * i // 8}")
    time.sleep(0.4)
    sh(f"input motionevent UP {w // 2} {h // 2}")
    time.sleep(2)
    shot("b4c-other-page")
    there = find("Clock")
    clock_widget = any(re.fullmatch(r"\d{1,2}:\d{2}", n["text"]) for n in nodes())
    check("an icon can be carried to another page", there is not None and not clock_widget)
    sh("input keyevent KEYCODE_HOME")
    time.sleep(2)
    check("and it is gone from the first page", find("Clock", retries=1) is None)
    # Back to the first page the same way, so the steps after this one find it there.
    sh(f"input swipe {w * 85 // 100} {h * 75 // 100} {w * 10 // 100} {h * 75 // 100} 250")
    time.sleep(1.5)
    icon = find("Clock")
    if not check("the second page can be swiped to", icon is not None):
        return
    x, y = icon_point(icon)
    edge = int(8 * density())
    sh(f"input motionevent DOWN {x} {y}")
    time.sleep(1.2)
    for i in range(1, 9):
        sh(f"input motionevent MOVE {x + (edge - x) * i // 8} {y}")
    time.sleep(1.4)
    for i in range(1, 9):
        sh(f"input motionevent MOVE {edge + (w // 2 - edge) * i // 8} {y}")
    time.sleep(0.4)
    sh(f"input motionevent UP {w // 2} {y}")
    time.sleep(2)


def widgets(w, h):
    """Adds a real widget of the Clock app. Logged only: which widgets the image has is not under our control."""
    try:
        sh("appwidget grantbind --package app.themelab.launcher --user 0")
        ex, ey = empty_spot(w, h)
        long_press(ex, ey)
        time.sleep(1.5)
        entry = find("Widgets")
        if not check("the home menu has Widgets", entry is not None):
            return
        tap(entry)
        time.sleep(4)
        shot("b7b-widget-picker")
        group = find_scroll("Clock", w, h, turns=8)
        print("INFO the picker lists the Clock app:", group is not None, flush=True)
        if group is not None:
            tap(group)
            time.sleep(2)
            shot("b7c-clock-widgets")
            card = next((n for n in nodes() if "clock" in n["text"].lower() and n["text"] != "Clock"), None)
            print("INFO first widget:", card and card["text"], flush=True)
            if card is not None:
                tap(card)
                time.sleep(4)
                shot("b7d-widget-added")
        print("INFO bound widgets:", sh("dumpsys appwidget | grep -c 'app.themelab.launcher'").strip(), flush=True)
    except Exception as e:  # noqa: BLE001 - best effort by design
        print("INFO widget test error:", repr(e), flush=True)
    sh("input keyevent KEYCODE_HOME")
    time.sleep(2)


def main():
    w, h = [int(v) for v in re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]]

    sh("input keyevent KEYCODE_HOME")
    time.sleep(3)
    shot("b1-home")
    check("clock widget shows the time", any(re.fullmatch(r"\d{1,2}:\d{2}", n["text"]) for n in nodes()))
    initial_clock = find("Clock", retries=2)
    check("all-apps default puts Clock on home page", initial_clock is not None)
    if initial_clock is not None:
        gx, gy = icon_point(initial_clock)
        long_press(gx, gy, 1300)
        time.sleep(1.5)
        rem = find("Remove from home")
        if check("initial Clock can be removed from home", rem is not None):
            tap(rem)
            time.sleep(2)
            sh("input keyevent KEYCODE_HOME")
            time.sleep(1.5)
            check("removed Clock stays gone", find("Clock", retries=1) is None)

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

    # 2. Drag it to an empty cell.
    gx, gy = icon_point(placed)
    tx, ty = empty_spot(w, h)
    drag(gx, gy, tx, ty)
    time.sleep(1.5)
    shot("b4-moved")
    moved = find("Clock")
    p1 = center(moved) if moved else None
    check("dragging moves the icon", p1 is not None and (abs(p1[0] - p0[0]) > w // 8 or abs(p1[1] - p0[1]) > h // 16),
          f"{p0} -> {p1}")
    if p1 is None:
        return

    carry_to_next_page(w, h)
    back = find("Clock")
    p1 = center(back) if back else p1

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

    widgets(w, h)

    # 5. Settings: side tray.
    if not open_home_settings(w, h, "App drawer"):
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
    if not open_home_settings(w, h, "App drawer"):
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
