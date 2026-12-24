#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# New UI Home on the connected emulator, each part of it, with a picture of each.
set -eu
PKG=app.newui.home; OUT=build/screens; mkdir -p "$OUT"
top() { adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' || true; }
shot() { sleep "${2:-3}"; adb exec-out screencap -p > "$OUT/$1.png"; }
dump() { adb shell uiautomator dump /sdcard/u.xml > /dev/null; adb shell cat /sdcard/u.xml | sed 's/>/>\n/g' > build/u.xml; }
at() { dump; grep -E "(text|content-desc)=\"$1\"" build/u.xml | head -1 | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }
tap() { local p; p=$(at "$1"); echo "tap $1: $p"; [ -n "$p" ]; adb shell input tap $p; sleep 2; }
crashed() { if adb logcat -d | grep -A25 "FATAL EXCEPTION" | grep -A25 "$PKG"; then echo "crashed"; exit 1; fi; }
home() { adb shell input keyevent HOME; sleep 3; top | grep -q "$PKG/.HomeActivity"; }
trap 'adb exec-out screencap -p > "$OUT/failed.png"; adb logcat -d | grep -A25 "FATAL EXCEPTION" | head -60; echo "failed at line $LINENO"' ERR

adb install -r build/newui.apk; adb logcat -c
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell am start -n "$PKG/.HomeActivity"; sleep 6; crashed; top | grep -q "$PKG/.HomeActivity"
for i in 1 2 3 4 5 6; do adb shell cmd package set-home-activity "$PKG/.HomeActivity" && break; [ $i -lt 6 ]; sleep 5; done
# The app's picture becomes the wallpaper, whose colours Android then takes up: that restarts what is open, once.
home; sleep 14; shot home 1
# As a finger does it: down, held, moved, up.
carry() { set -- $1 $2; adb shell "input motionevent DOWN $1 $2; sleep 1.2; for i in 1 2 3 4 5 6 7 8; do input motionevent MOVE \$(($1+($3-$1)*i/8)) \$(($2+($4-$2)*i/8)); done; sleep 0.5; input motionevent UP $3 $4"; }
echo "== drawer"; adb logcat -c; adb shell input swipe 540 1500 540 500 250; adb exec-out screencap -p > $OUT/d1.png; sleep 2; adb exec-out screencap -p > $OUT/d2.png
adb logcat -d | grep -E "NewUIx|Relaunch|AndroidRuntime" | cut -c1-200 | head -70
A=$(at Calendar); B=$(at Photos); adb logcat -c; carry "$A" "$B"; sleep 2; adb exec-out screencap -p > $OUT/d3.png; adb logcat -d | grep -E "NewUIx|rag" | cut -c1-200 | head -60
exit 0
