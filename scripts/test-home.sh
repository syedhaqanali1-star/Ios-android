#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Runs the home screen on the connected emulator: it becomes the default, survives Home presses.
set -eu
PKG=app.duoshell.run; OUT=build/screens; mkdir -p "$OUT"
shot() { sleep "${2:-4}"; adb exec-out screencap -p > "$OUT/$1.png"; }
top() { adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' || true; }
adb install -r build/apk/duoshell-screens.apk
adb logcat -c
adb shell settings put global disable_window_blurs 0
adb shell dumpsys window | grep -i -m3 blur || true
# The system may still be taking in the new app.
for i in 1 2 3 4 5 6; do
  adb shell cmd package set-home-activity "$PKG/.HomeActivity" && break
  [ $i -lt 6 ]; sleep 5
done
adb shell input keyevent HOME; shot home 8
echo "after Home: $(top)"; top | grep -q "$PKG/.HomeActivity"
adb shell input keyevent HOME; sleep 2; top | grep -q "$PKG/.HomeActivity"
# A long press on the Options tile opens the menu.
adb shell input tap 160 250; shot menu 3
adb shell input keyevent BACK; sleep 1
# A bigger picture leaves room for fewer apps on a page: the swipe has a second one to turn to.
adb shell wm density 640; sleep 6
adb shell input keyevent HOME; sleep 4
adb shell input swipe 900 900 150 900 200; shot page2 3
adb shell wm density reset; sleep 5
# Home from an Android app comes to the app page.
adb shell am start -a android.settings.SETTINGS; sleep 4
echo "in an app: $(top)"; if top | grep -q "$PKG"; then exit 1; fi
adb shell input keyevent HOME; sleep 3
echo "Home from an app: $(top)"; top | grep -q "$PKG/.HomeActivity"
adb shell input keyevent BACK
adb shell am start -n "$PKG/.MainActivity"; shot setup 5
echo "app opened: $(top)"; top | grep -q "$PKG/"
adb shell input keyevent HOME; sleep 3
echo "back Home: $(top)"; top | grep -q "$PKG/.HomeActivity"
adb shell input keyevent BACK; sleep 2; top | grep -q "$PKG/.HomeActivity"
adb logcat -d > "$OUT/logcat.txt"
if grep -A25 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -A25 "$PKG"; then echo "crashed"; exit 1; fi
echo "home screen test passed"
