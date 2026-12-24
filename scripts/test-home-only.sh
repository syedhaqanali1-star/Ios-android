#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# DuoShell Home on the connected emulator: its icon opens the home screen, with no setup.
set -eu
PKG=app.duoshell.home; OUT=build/screens; mkdir -p "$OUT"
top() { adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' || true; }
shot() { sleep "${2:-4}"; adb exec-out screencap -p > "$OUT/$1.png"; }
adb install -r build/home/duoshell-home.apk
adb logcat -c
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 > /dev/null; sleep 5
echo "icon opens: $(top)"; top | grep -q "$PKG/.HomeActivity"
for i in 1 2 3 4 5 6; do adb shell cmd package set-home-activity "$PKG/.HomeActivity" && break; [ $i -lt 6 ]; sleep 5; done
adb shell input keyevent HOME; shot home-only 6; top | grep -q "$PKG/.HomeActivity"
adb shell input tap 160 250; shot home-only-menu 3; adb shell input keyevent BACK; sleep 1
adb shell am start -a android.settings.SETTINGS; sleep 4; if top | grep -q "$PKG"; then exit 1; fi
adb shell input keyevent HOME; sleep 3
echo "Home from an app: $(top)"; top | grep -q "$PKG/.HomeActivity"
adb shell input keyevent BACK; sleep 2; top | grep -q "$PKG/.HomeActivity"
if adb logcat -d | grep -A25 "FATAL EXCEPTION" | grep -A25 "$PKG"; then echo "crashed"; exit 1; fi
adb uninstall "$PKG"
echo "home only test passed"
