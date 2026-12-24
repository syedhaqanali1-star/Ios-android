#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# DuoShell Home on the connected emulator: its icon opens the home screen, with no setup.
set -eu
PKG=app.duoshell.home; OUT=build/screens; mkdir -p "$OUT"
top() { adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' || true; }
shot() { sleep "${2:-4}"; adb exec-out screencap -p > "$OUT/$1.png"; }
adb install -r build/home/duoshell-home.apk
adb logcat -c
adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$PKG/.HomeActivity"; sleep 5
echo "icon opens: $(top)"; top | grep -q "$PKG/.HomeActivity"
for i in 1 2 3 4 5 6; do adb shell cmd package set-home-activity "$PKG/.HomeActivity" && break; [ $i -lt 6 ]; sleep 5; done
adb shell input keyevent HOME; shot home-only 6; top | grep -q "$PKG/.HomeActivity"
# The Options tile, by its name: the cards above it move it with the screen's size.
at() { adb shell uiautomator dump /sdcard/u.xml > /dev/null; adb shell cat /sdcard/u.xml | tr '>' '\n' | grep -m1 "text=\"$1\"" |
  sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }
tap() { local p; p=$(at "$1"); echo "tap $1: $p"; [ -n "$p" ]; adb shell input tap $p; }
shot home-only-colour 1
adb shell input swipe 300 900 300 1500 200; sleep 3; adb shell input text c; shot home-only-search 3
echo "search: $(at Calendar)"; [ -n "$(at Calendar)" ]
adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 2
adb shell input swipe 900 900 900 1500 200; shot home-only-controls 3
adb shell input keyevent BACK; sleep 1
for i in 1 2 3; do adb shell input swipe 900 1200 150 1200 180; sleep 2; done; shot home-only-library 1
echo "library: $(at Utilities)"
adb shell input swipe 200 1200 950 1200 180; sleep 2
adb shell input keyevent BACK; sleep 2
tap DuoShell; shot home-only-settings 3; top | grep -q "$PKG/.SettingsActivity"
for style in Dark Tinted Clear; do
  tap $style; sleep 2; adb shell input keyevent BACK; shot home-only-$style 5
  top | grep -q "$PKG/.HomeActivity"; tap DuoShell; sleep 2
done
tap Color; sleep 1; tap Night; sleep 3; adb shell input keyevent BACK; shot home-only-night 5
tap DuoShell; sleep 2; tap Tide; sleep 2; # Back by the edge: the emulator misses a swipe now and then.
for i in 1 2 3; do adb shell input swipe 5 1200 700 1200 200; sleep 3; top | grep -q "$PKG/.HomeActivity" && break; done
echo "edge swipe, try $i: $(top)"
top | grep -q "$PKG/.HomeActivity"
adb shell am start -a android.settings.SETTINGS; sleep 4; if top | grep -q "$PKG"; then exit 1; fi
adb shell input keyevent HOME; sleep 3
echo "Home from an app: $(top)"; top | grep -q "$PKG/.HomeActivity"
adb shell input keyevent BACK; sleep 2; top | grep -q "$PKG/.HomeActivity"
if adb logcat -d | grep -A25 "FATAL EXCEPTION" | grep -A25 "$PKG"; then echo "crashed"; exit 1; fi
# The desktop, at DeX's size.
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell wm size 1080x1920; adb shell wm density 160; adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; sleep 6
adb shell am start -n "$PKG/.DesktopActivity"; shot desktop 7; top | grep -q "$PKG/.DesktopActivity"
tap "All apps"; shot desktop-apps 3
adb shell input text ca; shot desktop-search 3; adb shell input keyevent ENTER; sleep 4
echo "Enter opens: $(top)"; if top | grep -q "$PKG"; then exit 1; fi
adb shell am start -n "$PKG/.DesktopActivity"; sleep 3; tap "DuoShell Desktop"; shot desktop-menu 3; adb shell input keyevent BACK; sleep 1
adb shell settings put system user_rotation 0; adb shell wm size reset; adb shell wm density reset; sleep 6
adb shell input keyevent HOME; sleep 4; top | grep -q "$PKG/.HomeActivity"
if adb logcat -d | grep -A25 "FATAL EXCEPTION" | grep -A25 "$PKG"; then echo "crashed"; exit 1; fi
sleeps() { adb shell input keyevent POWER; sleep 6; adb shell input keyevent WAKEUP; sleep 3; }
# A monitor is plugged in, and Android asked to make it a desktop: ours opens on it, filling it.
adb shell settings put global force_desktop_mode_on_external_displays 1
adb shell settings put global overlay_display_devices 1920x1080/160; sleep 14
desk() { adb shell dumpsys activity activities | tr -d '\r' | awk '/^Display #/{d=$2} /\* Hist .*DesktopActivity/ && !s[d]++ {print d}' | tr '\n' ' '; }
echo "the desktop is on display: $(desk)"; shot monitor 1
adb shell dumpsys activity activities | grep -A14 'Display #[1-9]' | grep -E 'Display #|mode=|DesktopActivity' | head -8
[ -n "$(desk)" ]; if desk | grep -q '#0'; then exit 1; fi
adb shell settings delete global overlay_display_devices; sleep 6
echo "after unplugging: [$(desk)]"; [ -z "$(desk)" ]; adb shell settings delete global force_desktop_mode_on_external_displays
adb shell input keyevent HOME; sleep 3; top | grep -q "$PKG/.HomeActivity"
if adb logcat -d | grep -A25 "FATAL EXCEPTION" | grep -A25 "$PKG"; then echo "crashed"; exit 1; fi
# Another home app has run on the monitor: is ours still let open its lock screen?
adb shell am start -a android.settings.SETTINGS; sleep 12; adb logcat -c; sleeps; echo "lock over an app, without the permission: [$(top)]"
adb logcat -d | grep -iE "background activity|BAL_" | grep -i duoshell | cut -c1-900 | head -4
adb shell input swipe 540 1900 540 700 250; sleep 3; adb shell input keyevent HOME; sleep 2
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
# The lock screen: over a real PIN lock, which it must not open by itself.
adb shell locksettings set-pin 1234
adb shell cmd notification allow_listener "$PKG/$PKG.Notes"; sleep 2
adb shell cmd notification post -S bigtext -t Maya note1 '"See you at the game on Saturday"'
adb shell cmd notification post -t Coach note2 '"Practice moved to 5"'
adb shell am start -a android.settings.SETTINGS; sleep 3
adb shell input keyevent POWER; sleep 6; adb shell input keyevent WAKEUP; sleep 3
echo "woken: $(top)"; shot lock 2; top | grep -q "$PKG/.LockActivity"
echo "beneath: $(adb shell dumpsys trust | grep -m1 -oE 'deviceLocked=[01]')"; adb shell dumpsys trust | grep -q 'deviceLocked=1'
adb shell input swipe 540 1900 540 700 250; sleep 3; shot lock-pin 1
echo "after the swipe: $(adb shell dumpsys trust | grep -m1 -oE 'deviceLocked=[01]')"; adb shell dumpsys trust | grep -q 'deviceLocked=1'
adb shell input text 1234; adb shell input keyevent ENTER; sleep 5
echo "after the PIN: $(adb shell dumpsys trust | grep -m1 -oE 'deviceLocked=[01]') $(top)"
adb shell dumpsys trust | grep -q 'deviceLocked=0'; if top | grep -q LockActivity; then exit 1; fi
adb shell locksettings clear --old 1234
if adb logcat -d | grep -A25 "FATAL EXCEPTION" | grep -A25 "$PKG"; then echo "crashed"; exit 1; fi
adb uninstall "$PKG"
echo "home only test passed"
