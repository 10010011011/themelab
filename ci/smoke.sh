#!/usr/bin/env bash
# Runs inside the emulator (android-emulator-runner). Always exits 0; the verdict is in out/verdict.txt.
APK="$1"
PKG=app.themelab.launcher
OUT=out
mkdir -p "$OUT"

adb wait-for-device
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard

adb install -r "$APK" > "$OUT/install.txt" 2>&1
cat "$OUT/install.txt"

# 1. Opened as a normal app (not the home app yet): must show the onboarding screen.
adb shell am start -n "$PKG/.MainActivity" > /dev/null
sleep 5
adb exec-out screencap -p > "$OUT/onboarding.png"

# 2. Make it the home app, press Home: must show the real home screen.
adb shell cmd role add-role-holder --user 0 android.app.role.HOME "$PKG" 0 > "$OUT/role-set.txt" 2>&1
sleep 2
adb shell input keyevent KEYCODE_HOME
sleep 5
adb exec-out screencap -p > "$OUT/home.png"

# 3. Swipe up: must open the app drawer.
SIZE=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1)
W=${SIZE%x*}
H=${SIZE#*x}
adb shell input swipe $((W / 2)) $((H * 85 / 100)) $((W / 2)) $((H * 30 / 100)) 300
sleep 3
adb exec-out screencap -p > "$OUT/drawer.png"

# 4. Type in the search field: the list must filter.
adb shell input tap $((W / 2)) $((H * 12 / 100))
sleep 1
adb shell input text chr
sleep 2
adb exec-out screencap -p > "$OUT/search.png"

# 5. Home again: must close the drawer.
adb shell input keyevent KEYCODE_HOME
sleep 3
adb exec-out screencap -p > "$OUT/home2.png"

# 6. Home editing: add from drawer, drag, persistence, remove, settings, drawer styles.
FAIL=0
python3 ci/drive.py > "$OUT/drive.txt" 2>&1 || { echo "UI DRIVER FAILED"; FAIL=1; }
cat "$OUT/drive.txt"

# 7. Dynamic Island with an emulated camera hole.
python3 ci/drive_island.py > "$OUT/drive-island.txt" 2>&1 || { echo "ISLAND DRIVER FAILED"; FAIL=1; }
cat "$OUT/drive-island.txt"

adb shell cmd shortcut get-default-launcher > "$OUT/role.txt" 2>&1
adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp" > "$OUT/focus.txt" 2>&1
adb logcat -d | grep -E "ANR in|FATAL EXCEPTION|Process: $PKG" > "$OUT/errors.txt" 2>&1
adb logcat -d | grep -iE "ThemeLabIsland|IslandAccessibility|IslandWindow" | head -40 > "$OUT/island-log.txt" 2>&1

grep -q "$PKG" "$OUT/role.txt" || { echo "NOT THE DEFAULT LAUNCHER"; FAIL=1; }
grep -q "$PKG" "$OUT/focus.txt" || { echo "LAUNCHER NOT FOCUSED"; FAIL=1; }
[ -s "$OUT/errors.txt" ] && { echo "CRASH OR ANR IN LOGCAT"; FAIL=1; }
if [ "$FAIL" = 0 ]; then echo PASS > "$OUT/verdict.txt"; else echo FAIL > "$OUT/verdict.txt"; fi
cat "$OUT/verdict.txt"
exit 0
