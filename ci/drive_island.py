#!/usr/bin/env python3
"""Dynamic Island on the emulator with an emulated camera hole: compact, expand, collapse, hide, restore, charging.
Screenshots go to out/ (i*.png). Reuses the helpers of drive.py."""
import re
import time

import drive as d

PILL_Y = 45  # px from the top: inside the pill for any normal punch hole


def density():
    m = re.search(r"(\d+)", d.sh("wm density"))
    return int(m.group(1)) / 160.0 if m else 2.0


def black_run(path, y, cx):
    """Width in px of the near-black run through (cx, y), or None when Pillow is not available."""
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
    overlays = [l.strip() for l in d.sh("cmd overlay list").splitlines() if "cutout" in l.lower()]
    print("CUTOUT OVERLAYS", " | ".join(overlays)[:500], flush=True)
    d.sh("cmd overlay enable com.android.internal.display.cutout.emulation.hole")
    time.sleep(3)
    service = "app.themelab.launcher/app.themelab.launcher.island.IslandAccessibilityService"
    d.sh(f"settings put secure enabled_accessibility_services {service}")
    d.sh("settings put secure accessibility_enabled 1")
    time.sleep(3)

    d.sh("input keyevent KEYCODE_HOME")
    time.sleep(3)
    d.long_press(w // 2, h * 62 // 100)
    time.sleep(1.5)
    entry = d.find("Dynamic Island")
    if not d.check("home menu has Dynamic Island", entry is not None):
        return
    d.tap(entry)
    time.sleep(1.5)
    d.shot("i0-settings")
    d.check("settings see the accessibility service", d.find("Accessibility service: on") is not None)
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
    d.shot("i1-compact")
    run = black_run(f"{d.OUT}/i1-compact.png", PILL_Y, w // 2)
    if run is None:
        print("INFO pixel check skipped (Pillow missing)", flush=True)
    else:
        d.check("a black pill is drawn around the camera", run >= 60 * dens, f"run={run}px dens={dens}")

    d.long_press(w // 2, PILL_Y, 1200)
    time.sleep(2)
    d.shot("i2-expanded")
    d.sh(f"input swipe {w // 2} {PILL_Y + int(110 * dens)} {w // 2} {PILL_Y} 250")
    time.sleep(1.5)
    d.shot("i3-collapsed")
    d.sh(f"input swipe {w // 2 - 50} {PILL_Y} {w // 2 + 50} {PILL_Y} 200")
    time.sleep(1.5)
    d.shot("i4-hidden")
    d.sh(f"input tap {w // 2 + int(32 * dens)} {PILL_Y}")
    time.sleep(1.5)
    d.shot("i5-restored")
    d.sh("dumpsys battery set ac 1")
    d.sh("dumpsys battery set level 55")
    time.sleep(1.2)
    d.shot("i6-charging")
    d.sh("dumpsys battery reset")
    time.sleep(1)


if __name__ == "__main__":
    main()
    print("ISLAND DRIVER", "PASS" if d.failures == 0 else "FAIL", flush=True)
    raise SystemExit(1 if d.failures else 0)
