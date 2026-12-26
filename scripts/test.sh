#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# New UI Home on the connected emulator, each part of it, with a picture of each.
set -eEu
PKG=app.newui.home; OUT=build/screens; mkdir -p "$OUT"
top() { adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' || true; }
shot() { sleep "${2:-3}"; adb exec-out screencap -p > "$OUT/$1.png"; }
dump() { adb shell uiautomator dump /sdcard/u.xml > /dev/null; adb shell cat /sdcard/u.xml | sed 's/>/>\n/g' > build/u.xml; }
at() { dump; grep -E "(text|content-desc)=\"$1\"" build/u.xml | head -1 | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }
tap() { local p i; for i in 1 2 3 4; do p=$(at "$1"); [ -z "$p" ] || break; sleep 2; done; echo "tap $1: $p"; [ -n "$p" ]; adb shell input tap $p; sleep 2; }
crashed() { if adb logcat -d | grep -A25 "FATAL EXCEPTION" | grep -A25 "$PKG"; then echo "crashed"; exit 1; fi; }
home() { adb shell input keyevent HOME; sleep 3; top | grep -q "$PKG/.HomeActivity"; }
trap 'adb exec-out screencap -p > "$OUT/failed.png"; adb logcat -d | grep -A25 "FATAL EXCEPTION" | head -60; echo "failed at line $LINENO"' ERR

# The home screen that was there before: what is to be copied later.
adb shell input keyevent HOME; sleep 8; shot old-home 1
carry() { set -- $1 $2; adb shell "input motionevent DOWN $1 $2; sleep 1.2; for i in 1 2 3 4 5 6 7 8; do input motionevent MOVE \$(($1+($3-$1)*i/8)) \$(($2+($4-$2)*i/8)); done; sleep 0.5; input motionevent UP $3 $4"; }
# A folder and a widget on it, by hand.
adb shell settings put secure long_press_timeout 400
set +e; carry "$(at Gmail)" "$(at Photos)"; sleep 4
adb shell input swipe 540 1100 540 1100 1500; sleep 3; p=$(at Widgets); echo "widgets at $p"; adb shell input tap $p; sleep 6; shot old-picker 1
for i in 1 2 3 4 5 6 7 8; do p=$(dump; grep -E '(text|content-desc)="(Clock|Calendar)"' build/u.xml | head -1 | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'); [ -z "$p" ] || break; adb shell input swipe 540 1700 540 1100 300; sleep 2; done
echo "app at $p"; adb shell input tap $p; sleep 4; shot old-app 1; dump; grep -oE '(content-desc|text)="[^"]*(×|by|wide)[^"]*"[^>]*bounds="[^"]*"' build/u.xml | sed -E 's/ (checkable|clickable).*bounds/ bounds/' | head
p=$(grep -E 'WidgetHostView|WidgetCell|widget_preview' build/u.xml | head -1 | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'); echo "preview at $p"
[ -z "$p" ] || carry "$p" "540 900"; sleep 6; shot old-full 1; adb shell input keyevent HOME; sleep 3; adb shell input keyevent HOME; sleep 2; shot old-full 1; dump; grep -iE "Google" build/u.xml | cut -c1-420 | head -6; set -e
adb install -r build/newui.apk; adb logcat -c
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell am start -n "$PKG/.HomeActivity"; sleep 6; crashed; top | grep -q "$PKG/.HomeActivity"
for i in 1 2 3 4 5 6; do adb shell cmd package set-home-activity "$PKG/.HomeActivity" && break; [ $i -lt 6 ]; sleep 5; done
# The app's picture becomes the wallpaper, whose colours Android then takes up: that restarts what is open, once.
home; sleep 14; shot home 1
adb shell settings put secure long_press_timeout 400; adb shell settings get secure long_press_timeout
# As a finger does it: down, held, moved, up.
carry() { set -- $1 $2; adb shell "input motionevent DOWN $1 $2; sleep 1.2; for i in 1 2 3 4 5 6 7 8; do input motionevent MOVE \$(($1+($3-$1)*i/8)) \$(($2+($4-$2)*i/8)); done; sleep 0.5; input motionevent UP $3 $4"; }
echo "== drawer"; adb shell input swipe 540 1500 540 500 250; shot drawer 3; [ -n "$(at More)" ]; adb shell input swipe 900 1100 200 1100 150; shot drawer-2 2; adb shell input swipe 200 1100 900 1100 150; sleep 2
dump; set -- $(at Calculator); [ -n "$1" ] || set -- $(at Calendar); adb shell input swipe $1 $2 $1 $2 1300; sleep 2; shot drawer-menu 1; tap Folder; tap "New folder"; shot drawer-new 2; adb shell input text Handy; adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; shot drawer-folder 2; [ -n "$(at Handy)" ]; tap Handy; shot drawer-open 1; adb shell input keyevent BACK; sleep 2; [ -n "$(at More)" ]
tap More; tap "Show as one long list"; shot drawer-list 2; [ -n "$(at All)" ]; tap More; tap "Show as pages"; sleep 1; [ -n "$(at Handy)" ]; crashed
adb shell input swipe 540 700 540 1700 250; sleep 2
echo "== search"; adb shell input swipe 540 900 540 1500 200; sleep 2; adb shell input text "12*4"; shot sum 3; [ -n "$(at '= 48')" ]
adb shell input keyevent 67 67 67 67; adb shell input text "bat"; shot search 3; [ -n "$(at Battery)" ]; tap Close; crashed
echo "== today"; adb shell input swipe 200 1500 950 1500 180; shot today 3; [ -n "$(at Today)" ]
home; crashed
echo "== carry an app onto another: a folder"
A=$(at Calendar); B=$(at Clock); echo "Calendar $A to Clock $B"
carry "$A" "$B"; sleep 3; shot folder-made 6; echo "Calendar now: [$(at Calendar)]"; [ -z "$(at Calendar)" ]
echo "== a large folder"; set -- $B; adb shell input swipe $1 $2 $1 $2 1300; sleep 2; shot folder-menu 1; tap Enlarge; shot folder-large 4; [ -n "$(at Calendar)" ]; tap Calendar; sleep 3; top | grep -qi calendar; home
set -- $(at Tools | head -1); echo "the large folder's name at $*"; adb shell input swipe $1 $(($2-60)) $1 $(($2-60)) 1300; sleep 2; tap Shrink; sleep 3; shot folder-back 1; [ -z "$(at Calendar)" ]; [ -n "$(at Gmail)" ]; crashed
echo "== weather"; tap "Tap to set your town"; adb shell input text "Boston,%sMA"; sleep 1; tap Find; sleep 5; dump; p=$(grep -E 'text="Boston  .*Massachusetts' build/u.xml | head -1 | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2/' | awk '{print $1+60, $2+40}'); echo "Boston at $p"; adb exec-out screencap -p > $OUT/town.png; [ -n "$p" ]; adb shell input tap $p; shot weather 9
for i in 1 2 3 4 5 6 7 8; do dump; ! grep -qE 'content-desc="Boston, -?[0-9]+°' build/u.xml || break; sleep 5; done; shot weather 1
dump; grep -oE 'content-desc="Boston[^"]*"' build/u.xml; grep -qE 'content-desc="Boston, -?[0-9]+°' build/u.xml; crashed
tap "Boston, .*"; shot week 3; [ -n "$(at Sunset)" ]; adb shell input keyevent BACK; sleep 2; crashed
echo "== numbers on icons"; adb shell cmd notification allow_listener "$PKG/$PKG.Notes"; adb emu sms send 5551234 "Hello there"; adb emu sms send 5559876 "And hello"; adb emu gsm call 5551234; sleep 6; adb emu gsm cancel 5551234; sleep 8; adb shell dumpsys notification --noredact | grep -oE "NotificationRecord\([^ ]+ pkg=[^ ]+" | sort | uniq -c; shot numbers-home 1; adb shell input swipe 540 1500 540 500 250; sleep 3; shot numbers 2; home
echo "== hide an app"; set -- $(at Maps); adb shell input swipe $1 $2 $1 $2 1300; sleep 2; shot app-menu 1; tap Hide; sleep 4; [ -z "$(at Maps)" ]; adb shell input swipe 540 300 540 300 1500; sleep 2; tap "Edit home"; tap Customize; for i in 1 2 3 4 5; do adb shell input swipe 540 1700 540 1000 500; sleep 2; [ -z "$(at "Hidden apps")" ] || break; done; tap "Hidden apps"; tap Maps; sleep 2; home; crashed
echo "== the Internet's search"; tap "Search Google"; sleep 6; shot web 1; adb shell input text "best%sphone"; shot web-typed 7; dump; grep -oE 'text="best phone[^"]*"' build/u.xml | head -3; tap DuckDuckGo; shot web-other 4; [ -n "$(at 'Search DuckDuckGo for “best phone”')" ]
adb shell input keyevent BACK; sleep 1; tap "Search engine"; shot engines 5; tap "[+] *Add your own search engine"; adb shell input text "Mine"; adb shell input keyevent TAB; sleep 1; adb shell "input text 'https://example.com/find?lang=en\&q=best%25s2026\&t=all'"; shot engine-own 2; tap Add; sleep 3; [ -n "$(at 'Search Mine for “best phone”')" ]
tap "Search engine"; tap Remove; tap "Search engine"; tap Oklyro; shot oklyro 5; [ -n "$(at 'Search Oklyro for “best phone”')" ]; tap "Search engine"; tap DuckDuckGo
adb logcat -d -s NewUI | grep -oE "sign of.*" | sort -u; tap Close; [ -n "$(at 'Search DuckDuckGo')" ]; crashed
echo "== a widget of another app"; adb shell appwidget grantbind --package "$PKG" --user 0; hold() { adb shell input swipe 540 300 540 300 1500; sleep 2; tap "Edit home"; }
adb shell input swipe 540 300 540 300 1500; sleep 2; shot widget-menu 1; tap "Edit home"; shot edit 2; adb shell input swipe 800 1000 250 1000 200; shot edit-next 2; adb shell input swipe 800 1000 250 1000 200; shot edit-plus 2; tap "Add a page"; shot edit-added 1; adb shell input keyevent BACK; sleep 2; home; [ -z "$(at Customize)" ]
hold; tap Widgets; shot widgets 2; for i in $(seq 14); do p=$(at "Calendar, .*"); [ -z "$p" ] || break; adb shell input swipe 540 1600 540 1000 300; sleep 1; done; adb shell input tap $p; sleep 2
for i in $(seq 14); do p=$(at "Calendar schedule"); [ -z "$p" ] || break; adb shell input swipe 540 1600 540 1000 300; sleep 1; done; shot widgets-open 1; echo "the schedule at $p"; [ -n "$p" ]; adb shell input tap $p; shot widget 7; if ! top | grep -q HomeActivity; then echo "its own page: $(top)"; dump; grep -oE 'text="[^"]+"' build/u.xml | head; p=$(at "(Done|DONE|Add|ADD|Save|SAVE|OK|Add widget)"); [ -z "$p" ] || adb shell input tap $p; shot widget 5; fi
adb shell dumpsys appwidget | tr -d '\r' | grep -A14 "^Widgets:" | grep -c "$PKG" ; crashed
adb logcat -d -s NewUI | grep "a widget" || true; top
W=$(grep -m1 -oE 'package="com.google.android.calendar"[^>]*bounds="[^"]*"' <(dump; cat build/u.xml) | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'); echo "the widget at $W"; [ -n "$W" ]
if [ -n "$W" ]; then set -- $W; adb shell input swipe $1 $2 $1 $2 1500; sleep 2; tap Resize; shot resize 1; adb shell input keyevent BACK; sleep 2; fi; home; crashed
echo "== customize"; look() { hold; tap Customize; }
look; shot settings 3; top | grep -q SettingsActivity; crashed
for t in Smoke Frost Aurora Match; do tap $t; adb shell input keyevent BACK; shot theme-$t 4; top | grep -q HomeActivity; look; done
tap Crystal; for i in Original Line Bubble; do adb shell input swipe 900 1850 500 1850 400; sleep 2; tap $i; adb shell input keyevent BACK; shot icons-$i 6; look; done
dump; p=$(grep 'text="Dark glass"' build/u.xml | tail -1 | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2/'); adb shell input tap $p; sleep 2; adb shell input keyevent BACK; sleep 4; crashed
row() { adb shell input swipe 900 1310 $1 1310 400; sleep 2; }
look; row 200; tap Porcelain; sleep 4; adb shell input keyevent BACK; shot light 6; adb shell input swipe 540 1500 540 500 250; shot light-drawer 3; home
look; row 500; dump; p=$(grep 'text="Aurora"' build/u.xml | tail -1 | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2/'); adb shell input tap $p; sleep 2; adb shell input keyevent BACK; shot aurora 6
adb shell input swipe 200 1500 950 1500 180; shot aurora-today 3; home; look; tap Living; adb shell input keyevent BACK; shot living 6; look; tap Flow; adb shell input keyevent BACK; shot flow 6; look; tap Silk; adb shell input keyevent BACK; sleep 4; crashed
echo "== copy the old home screen"; adb push $OUT/old-home.png /sdcard/Pictures/old-home.png > /dev/null; adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null; sleep 5
ID=$(adb shell content query --uri content://media/external/images/media --projection _id:_display_name | tr -d '\r' | grep old-home | sed -E 's/.*_id=([0-9]+).*/\1/' | head -1); echo "picture $ID"; adb logcat -c
adb shell am start -a android.intent.action.SEND -t image/png -d content://media/external/images/media/$ID --grant-read-uri-permission -n "$PKG/.ImportActivity"
for i in $(seq 20); do sleep 3; adb logcat -d -s NewUI | grep -q "copied:" && break; done; adb logcat -d -s NewUI | cut -c1-170 | tail -30; shot copy 2; tap "Use it for my whole home screen"; shot copied 6; top | grep -q HomeActivity; crashed
adb shell am start -n "$PKG/.ImportActivity"; sleep 3; tap "Put back what I had"; shot back 5; [ -n "$(at Settings)" ]; crashed
echo "== copy it exactly"; adb shell am start -n "$PKG/.ImportActivity"; sleep 4; adb logcat -c; tap "Copy everything"; sleep 2; adb shell settings put secure enabled_accessibility_services "$PKG/$PKG.CopyService"; adb shell settings put secure accessibility_enabled 1
for i in $(seq 25); do sleep 3; adb logcat -d -s NewUI | grep -qE "copied:|was not read" && break; done; adb logcat -d -s NewUI | cut -c32-230 | tail -40; shot exact 2; echo "still on: $(adb shell settings get secure enabled_accessibility_services)"; tap "Use it for my whole home screen"; shot exact-home 9; crashed
adb shell am start -n "$PKG/.ImportActivity"; sleep 3; tap "Put back what I had"; sleep 4; [ -n "$(at Settings)" ]; crashed
echo "== pages"; hold; tap "Pages…"; shot pages 2; tap "Make a copy of this page"; shot page-twin 6; [ -n "$(at Settings)" ]; hold; tap "Pages…"; tap "Remove this page"; tap "Remove this page"; sleep 3; home; [ -n "$(at Settings)" ]; crashed
echo "== sizes"; look; adb shell input swipe 540 1900 540 1300 400; sleep 2; tap "Columns 5"; tap "Rows 7"; tap "Icon size Small"; shot size-choice 1; adb shell input keyevent BACK; shot size-5x7 6; look; adb shell input swipe 540 1900 540 1300 400; sleep 2; tap "Columns 4"; tap "Rows 5"; tap "Icon size Large"; adb shell input keyevent BACK; shot size-4x5 6
look; adb shell input swipe 540 1900 540 1300 400; sleep 2; tap "Rows 6"; tap "Icon size Medium"; adb shell input keyevent BACK; shot size-back 6; crashed
echo "== at rest"; sleep 15; ticks() { adb shell "cat /proc/\$(pidof $PKG)/stat" | awk '{print $14+$15}'; }; a=$(ticks); sleep 30; b=$(ticks); echo "processor at rest: $((b-a)) hundredths of a second in 30 s"
echo "== desktop"; adb shell wm size 1920x1080; adb shell wm density 160; adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 0; sleep 5
adb shell am start -n "$PKG/.DesktopActivity"; shot desktop 6; tap "All apps"; shot desktop-apps 2; adb shell input text cam; sleep 2; adb shell input keyevent ENTER; sleep 4
echo "Enter opens: $(top)"; if top | grep -q "$PKG"; then exit 1; fi; crashed
adb shell settings put system user_rotation 0; adb shell wm size reset; adb shell wm density reset; sleep 5; home
echo "== monitor"; adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
desk() { adb shell dumpsys activity activities | tr -d '\r' | awk '/^Display #/{d=$2} /\* Hist .*newui.*DesktopActivity/ && !s[d]++ {print d}' | tr '\n' ' '; }
adb shell am force-stop "$PKG"; home; sleep 3
echo "a monitor that is no desktop: asked for"; adb shell settings put global overlay_display_devices 1920x1080/160; sleep 8; shot offer 1; adb shell input swipe 300 940 300 940 1500; sleep 2; tap "Edit home"; tap Customize; for i in 1 2 3 4 5 6; do adb shell input swipe 540 1900 540 900 300; sleep 1; done; shot settings-foot 1; tap "Open my desktop on the big screen"; sleep 5; echo "on display: $(desk)"; [ -n "$(desk)" ]; adb shell settings delete global overlay_display_devices; sleep 6; home
adb shell settings put global force_desktop_mode_on_external_displays 1; adb shell settings put global overlay_display_devices 1920x1080/160; sleep 14
echo "on display: $(desk)"; [ "$(desk)" = "#3 " ]
adb shell settings delete global overlay_display_devices; sleep 6; echo "unplugged: [$(desk)]"; [ -z "$(desk)" ]
adb shell settings delete global force_desktop_mode_on_external_displays; home; crashed
echo "== lock"; adb shell locksettings set-pin 1234; adb shell cmd notification allow_listener "$PKG/$PKG.Notes"; sleep 2
adb shell cmd notification post -t Maya n1 '"See you at the game"'; adb shell cmd notification post -t Coach n2 '"Practice at 5"'
adb shell am start -a android.settings.SETTINGS; sleep 3; adb shell input keyevent POWER; sleep 6; adb shell input keyevent WAKEUP; sleep 3
echo "woken: $(top)"; shot lock 2; top | grep -q "$PKG/.LockActivity"; adb shell dumpsys trust | grep -q 'deviceLocked=1'
adb shell input swipe 540 1900 540 700 250; sleep 3; adb shell dumpsys trust | grep -q 'deviceLocked=1'; echo "locked after the swipe"
adb shell input text 1234; adb shell input keyevent ENTER; sleep 5; adb shell dumpsys trust | grep -q 'deviceLocked=0'; if top | grep -q LockActivity; then exit 1; fi; echo "open after the PIN"
adb shell locksettings clear --old 1234; crashed
echo "all passed"
