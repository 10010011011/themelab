#!/usr/bin/env python3
"""Dynamic Island on the emulator: pill, long-press expand, swipe collapse, hide to a dot, restore, charging alert.

No camera hole is emulated. Enabling Android's emulated cutout overlay crashes SystemUI (ScreenDecorations) on the
emulator, so the pill is checked without a hole here; the hole path is covered by the JVM tests.
A quiet period with no UI dumps is logged between QUIET_START and QUIET_END, to see whether the accessibility
service is rebound while nothing else touches the accessibility framework.
Screenshots go to out/ (i*.png). Reuses the helpers of drive.py.
"""
import re
import time

import drive as d

ROW_DP = 9  # a row inside the pill, above the glyphs and text (the pill spans about 6 to 34 dp)


def density():
    m = re.search(r"(\d+)", d.sh("wm density"))
    return int(m.group(1)) / 160.0 if m else 2.0


def black_run(path, y, cx):
    """Width in px of the near-black run through (cx, y), or None when Pillow is not installed."""
    try:
        from PIL import Image
    except ImportError:
        return None
    img = Image.open(path).convert("RGB")
    px = img.load()

    def dark(x):
        r, g, b = px[x, y]
        return r < 28 and g < 28 and b < 28

    left = cx
    while left > 0 and dark(left - 1):
        left -= 1
    right = cx
    while right < img.size[0] - 1 and dark(right + 1):
        right += 1
    return right - left


def main():
    w, h = [int(v) for v in re.findall(r"(\d+)x(\d+)", d.sh("wm size"))[-1]]
    dens = density()
    y = int(ROW_DP * dens)
    service = "app.themelab.launcher/app.themelab.launcher.island.IslandAccessibilityService"
    d.sh(f"settings put secure enabled_accessibility_services {service}")
    d.sh("settings put secure accessibility_enabled 1")
    time.sleep(4)

    d.sh("input keyevent KEYCODE_HOME")
    time.sleep(3)
    d.long_press(w // 2, h * 62 // 100)
    time.sleep(1.5)
    entry = d.find("Dynamic Island")
    if not d.check("home menu has Dynamic Island", entry is not None):
        d.shot("i0-no-menu")
        return
    d.tap(entry)
    time.sleep(1.5)
    d.shot("i0-settings")
    d.check("settings see the accessibility service", d.find("Accessibility service: on") is not None)
    info = [n["text"] for n in d.nodes() if n["text"].startswith("Android reports")]
    print("INFO camera detection:", info[:1], flush=True)
    for label in ("Island on", "Demo on"):
        node = d.find(label)
        if d.check(f"settings offer {label}", node is not None):
            d.tap(node)
            time.sleep(0.6)
    done = d.find("Done")
    if done is not None:
        d.tap(done)
    time.sleep(1)
    d.sh("input keyevent KEYCODE_HOME")
    time.sleep(3.5)

    d.sh("log -t ThemeLabDriver QUIET_START")
    time.sleep(15)
    d.sh("log -t ThemeLabDriver QUIET_END")
    d.shot("i1-compact")
    run = black_run(f"{d.OUT}/i1-compact.png", y, w // 2)
    if run is None:
        print("INFO pixel check skipped (Pillow missing)", flush=True)
    else:
        d.check("a black pill is drawn around the camera", run >= 60 * dens, f"run={run}px dens={dens}")

    d.long_press(w // 2, y, 1200)
    time.sleep(2)
    d.shot("i2-expanded")
    d.sh(f"input swipe {w // 2} {y + int(110 * dens)} {w // 2} {y} 250")
    time.sleep(1.5)
    d.shot("i3-collapsed")
    d.sh(f"input swipe {w // 2 - 50} {y} {w // 2 + 50} {y} 200")
    time.sleep(1.5)
    d.shot("i4-hidden")
    d.sh(f"input tap {w // 2 + int(24 * dens)} {y}")
    time.sleep(1.5)
    d.shot("i5-restored")

    d.sh("dumpsys battery set ac 0")
    time.sleep(1)
    d.sh("dumpsys battery set ac 1")
    time.sleep(1.2)
    d.shot("i6-charging")
    print("INFO charging alert in the UI dump:", d.find("Charging", retries=2) is not None, flush=True)
    d.sh("dumpsys battery reset")
    time.sleep(1)


if __name__ == "__main__":
    main()
    print("ISLAND DRIVER", "PASS" if d.failures == 0 else "FAIL", flush=True)
    raise SystemExit(1 if d.failures else 0)
