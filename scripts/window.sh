#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# The desktop on a screen that puts every app into a window, as DeX does since One UI 8. Only this, as it needs a restart.
set -u
PKG=app.newui.home; OUT=build/screens; mkdir -p "$OUT"
adb install -r build/newui.apk
adb shell cmd package set-home-activity "$PKG/.HomeActivity"; adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put global enable_freeform_support 1; adb shell settings put global force_desktop_mode_on_external_displays 1; adb shell settings put global development_enable_freeform_windows_support 1
adb root; sleep 4; adb wait-for-device; adb shell setprop sys.boot_completed 0; adb shell stop; sleep 4; adb shell start
timeout 240 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'; sleep 25; adb shell wm dismiss-keyguard; adb shell input keyevent HOME; sleep 5
mode() { adb shell dumpsys activity activities > build/d.txt; tr -d '\r' < build/d.txt | awk '/^Display #/{d=$2} /\* Task.*newui.home.desktop/ && !s[d]++ {match($0,/mode=[a-z]+/); print d, substr($0,RSTART,RLENGTH)}'; }
end() { adb logcat -d -s NewUI | cut -c32-200 | tail -15; }
adb shell settings put system screen_off_timeout 1800000
echo "== opened by itself"; adb logcat -c; adb shell settings put global overlay_display_devices 1280x720/160; for i in $(seq 9); do sleep 2; mode; done; adb exec-out screencap -p > $OUT/w1.png; end
echo "== put into a window"; adb shell am force-stop $PKG; sleep 2; D=$(adb shell dumpsys display | tr -d '\r' | grep -oE "mDisplayId=[0-9]+" | sort -u | grep -v "=0" | head -1 | cut -d= -f2); echo "display $D"; adb logcat -c
adb shell am start --display "$D" --windowingMode 5 -n "$PKG/.DesktopActivity"; for i in $(seq 9); do mode; sleep 1; done; adb exec-out screencap -p > $OUT/w2.png; end
echo "== and with another app before it"; adb shell am force-stop $PKG; adb logcat -c; adb shell am start --display "$D" --windowingMode 5 -n "$PKG/.DesktopActivity"; adb shell am start --display 0 -a android.settings.SETTINGS; for i in $(seq 15); do mode; sleep 1; done; adb exec-out screencap -p > $OUT/w3.png; end
echo "== after a touch there"; adb shell input -d "$D" tap 640 100; for i in 1 2 3 4 5 6 7 8; do sleep 1; mode; done; adb exec-out screencap -p > $OUT/w4.png; end
