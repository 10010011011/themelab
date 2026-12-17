#!/usr/bin/env python3
"""Dynamic Island on the emulator: pill, long-press expand, swipe collapse, hide to a dot, restore, charging alert,
then real notifications (a Clock timer, a message).

No camera hole is emulated. Enabling Android's emulated cutout overlay crashes SystemUI (ScreenDecorations) on the
emulator, so the pill is checked without a hole here; the hole path is covered by the JVM tests.
A quiet period with no UI dumps is logged between QUIET_START and QUIET_END, to see whether the accessibility
service is rebound while nothing else touches the accessibility framework.
The notification part only logs (INFO lines and files in out/): the syntax of `cmd notification` and the Clock's
timer intent are learned here before anything is asserted on them.
Screenshots go to out/ (i*.png). Reuses the helpers of drive.py.
"""
import re
import time

import drive as d

# Without a camera hole the pill is 32 dp high and sits 8 dp from the top: it spans 8 to 40 dp.
ROW_DP = 10  # a row near the top of the pill, above the icons and text, so only black pixels are on it
MID_DP = 24  # the middle of the pill, for touches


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


def notifications(w, dens):
    """Real notifications reach the island. Logged only, never asserted: a wrong guess must not turn the build red."""
    listener = "app.themelab.launcher/app.themelab.launcher.island.IslandNotificationListener"
    try:
        print("INFO allow_listener:", d.sh(f"cmd notification allow_listener {listener}").strip()[:200], flush=True)
        time.sleep(3)
        with open(f"{d.OUT}/cmd-notification-help.txt", "w") as f:
            f.write(d.sh("cmd notification post -h"))
        d.sh("input keyevent KEYCODE_HOME")
        time.sleep(1.5)

        out = d.sh(
            "am start -a android.intent.action.SET_TIMER --ei android.intent.extra.alarm.LENGTH 300 "
            "--ez android.intent.extra.alarm.SKIP_UI true --es android.intent.extra.alarm.MESSAGE ThemeLabTest"
        )
        print("INFO set timer:", " ".join(out.split())[:300], flush=True)
        time.sleep(3)
        d.sh("input keyevent KEYCODE_HOME")
        time.sleep(3)
        d.shot("i7-timer")

        out = d.sh(
            "cmd notification post -S messaging --conversation Alex --message Alex:Hello ThemeLabMsg Hello"
        )
        print("INFO post messaging:", " ".join(out.split())[:300], flush=True)
        time.sleep(1.5)
        d.shot("i8-message")
        # The message card is about 100 dp high; a row in its lower padding is black across the card.
        run = black_run(f"{d.OUT}/i8-message.png", int(104 * dens), w // 2)
        print("INFO message card black run (px):", run, "expected about", int(371 * dens), flush=True)

        out = d.sh("cmd notification post -t Alex ThemeLabPlain Hello")
        print("INFO post plain:", " ".join(out.split())[:300], flush=True)
        time.sleep(1)
        log = d.sh("logcat -d -s ThemeLabIsland:I")
        for line in log.splitlines()[-30:]:
            print("INFO island log:", line[-220:], flush=True)
    except Exception as e:  # noqa: BLE001 - best effort by design
        print("INFO notification test error:", repr(e), flush=True)


def main():
    w, h = [int(v) for v in re.findall(r"(\d+)x(\d+)", d.sh("wm size"))[-1]]
    dens = density()
    y = int(ROW_DP * dens)
    mid = int(MID_DP * dens)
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
    print("INFO notification access:", [n["text"] for n in d.nodes() if n["text"].startswith("Notification access")][:1], flush=True)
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

    d.long_press(w // 2, mid, 1200)
    time.sleep(2)
    d.shot("i2-expanded")
    d.sh(f"input swipe {w // 2} {mid + int(80 * dens)} {w // 2} {mid} 250")
    time.sleep(1.5)
    d.shot("i3-collapsed")
    d.sh(f"input swipe {w // 2 - 50} {mid} {w // 2 + 50} {mid} 200")
    time.sleep(1.5)
    d.shot("i4-hidden")
    d.sh(f"input tap {w // 2 + int(16 * dens)} {mid}")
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

    notifications(w, dens)


if __name__ == "__main__":
    main()
    print("ISLAND DRIVER", "PASS" if d.failures == 0 else "FAIL", flush=True)
    raise SystemExit(1 if d.failures else 0)
