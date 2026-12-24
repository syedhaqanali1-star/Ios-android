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
# The Options tile, by its name: the cards above it move it with the screen's size.
at() { adb shell uiautomator dump /sdcard/u.xml > /dev/null; adb shell cat /sdcard/u.xml | tr '>' '\n' | grep -m1 "text=\"$1\"" |
  sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }
tap() { local p; p=$(at "$1"); echo "tap $1: $p"; [ -n "$p" ]; adb shell input tap $p; }
tap Options; shot home-only-menu 3
tap "Use DuoShell's wallpaper" || tap "Use DuoShell&apos;s wallpaper"; sleep 5
shot home-only-colour 2
tap Options; sleep 2; tap "Clear glass icons"; shot home-only-clear 5
top | grep -q "$PKG/.HomeActivity"
adb shell am start -a android.settings.SETTINGS; sleep 4; if top | grep -q "$PKG"; then exit 1; fi
adb shell input keyevent HOME; sleep 3
echo "Home from an app: $(top)"; top | grep -q "$PKG/.HomeActivity"
adb shell input keyevent BACK; sleep 2; top | grep -q "$PKG/.HomeActivity"
if adb logcat -d | grep -A25 "FATAL EXCEPTION" | grep -A25 "$PKG"; then echo "crashed"; exit 1; fi
adb uninstall "$PKG"
echo "home only test passed"
