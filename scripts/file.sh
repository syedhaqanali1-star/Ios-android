#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# A home screen out of a file, with the widgets of made-up apps.
set -eu
PKG=app.newui.home; OUT=build/screens; mkdir -p "$OUT"
SDK="$ANDROID_HOME"; JAR="$SDK/platforms/android-37.0/android.jar"; [ -f "$JAR" ] || JAR="$SDK/platforms/android-37/android.jar"
BT="$SDK/build-tools/$(ls "$SDK/build-tools" | grep -v rc | sort -V | tail -1)"; T=build/stubs; rm -rf $T; mkdir -p $T/c $T/dex
cat > $T/S.java <<'J'
package stub;
public class S { public static class A extends android.app.Activity { }
  public static class W extends android.appwidget.AppWidgetProvider { @Override public void onUpdate(android.content.Context c, android.appwidget.AppWidgetManager m, int[] ids) {
    android.widget.RemoteViews v = new android.widget.RemoteViews(c.getPackageName(), c.getResources().getIdentifier("w", "layout", c.getPackageName()));
    for (int i : ids) m.updateAppWidget(i, v); } }
  public static class W2 extends W { } }
J
javac --release 8 -Xlint:-options -cp "$JAR" -d $T/c $T/S.java; "$BT/d8" --release --lib "$JAR" --min-api 28 --output $T/dex $(find $T/c -name '*.class')
keytool -genkeypair -keystore $T/k -storepass android -keypass android -alias k -keyalg RSA -keysize 2048 -validity 100 -dname CN=stub 2>/dev/null
# package, name, then widgets: name,columns,rows
stub() { local d=$T/$1; mkdir -p $d/res/xml $d/res/layout; local r="" n=0 cl=W color; color=$(printf '%s' "$1" | md5sum | cut -c1-6)
  echo "<FrameLayout xmlns:android=\"http://schemas.android.com/apk/res/android\" android:id=\"@android:id/background\" android:layout_width=\"match_parent\" android:layout_height=\"match_parent\" android:background=\"#$color\"><TextView android:layout_width=\"match_parent\" android:layout_height=\"match_parent\" android:gravity=\"center\" android:textColor=\"#fff\" android:text=\"$2\"/></FrameLayout>" > $d/res/layout/w.xml
  for w in "${@:3}"; do IFS=, read -r l x y <<< "$w"; n=$((n+1)); [ $n = 1 ] || cl=W2
    echo "<appwidget-provider xmlns:android=\"http://schemas.android.com/apk/res/android\" android:minWidth=\"$((x*60))dp\" android:minHeight=\"$((y*50))dp\" android:targetCellWidth=\"$x\" android:targetCellHeight=\"$y\" android:initialLayout=\"@layout/w\" android:widgetCategory=\"home_screen\" android:resizeMode=\"horizontal|vertical\"/>" > $d/res/xml/w$n.xml
    r="$r<receiver android:name=\"stub.S\$$cl\" android:label=\"$l\" android:exported=\"true\"><intent-filter><action android:name=\"android.appwidget.action.APPWIDGET_UPDATE\"/></intent-filter><meta-data android:name=\"android.appwidget.provider\" android:resource=\"@xml/w$n\"/></receiver>"; done
  echo "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"$1\"><uses-sdk android:minSdkVersion=\"28\" android:targetSdkVersion=\"34\"/><application android:label=\"$2\" android:icon=\"@android:drawable/sym_def_app_icon\"><activity android:name=\"stub.S\$A\" android:exported=\"true\"><intent-filter><action android:name=\"android.intent.action.MAIN\"/><category android:name=\"android.intent.category.LAUNCHER\"/></intent-filter></activity>$r</application></manifest>" > $d/m.xml
  "$BT/aapt2" compile --dir $d/res -o $d/r.zip; "$BT/aapt2" link -o $d/a.apk -I "$JAR" --manifest $d/m.xml $d/r.zip; (cd $T/dex && zip -q ../$1/a.apk classes.dex); "$BT/zipalign" -f 4 $d/a.apk $d/b.apk
  "$BT/apksigner" sign --ks $T/k --ks-pass pass:android $d/b.apk; adb install -r $d/b.apk > /dev/null; }
stub com.example.one One "Small one,2,1" "Long one,4,1"; stub com.example.two Two "Two,2,1"; stub com.example.three Three "Threes,3,1" "Big three,4,2"; stub com.example.four Four "Count,2,2" "Friends,2,2"; stub com.example.five "Five Star" "Quick,4,1"
adb install -r build/newui.apk; adb shell cmd package set-home-activity "$PKG/.HomeActivity"; adb shell settings put secure immersive_mode_confirmations confirmed
trap 'adb exec-out screencap -p > $OUT/failed.png; echo "failed at line $LINENO"; adb logcat -d -s NewUI | tail -20; adb logcat -d -b crash | tail -30' ERR
cat > build/test-home.json <<'J'
{"newui": 1, "columns": 5, "rows": 6, "labels": false, "icons": "phone", "pages": [[
 {"row": 0, "column": 0, "w": 5, "h": 1, "widget": ["com.example.none"], "card": "clock"},
 {"row": 1, "column": 0, "w": 5, "h": 1, "widget": ["com.example.one"]},
 {"row": 2, "column": 0, "w": 2, "h": 1, "widget": ["com.example.two"]},
 {"row": 2, "column": 2, "app": ["com.example.none", "name:gmail"]}, {"row": 2, "column": 3, "app": ["name:calendar"]}, {"row": 2, "column": 4, "app": ["com.example.none"]},
 {"row": 3, "column": 2, "w": 2, "h": 1, "widget": ["com.example.four"], "called": "count"},
 {"row": 3, "column": 4, "folder": "Google", "apps": ["com.google.android.apps.maps", "com.google.android.youtube", "com.google.android.apps.docs", "com.example.none"]},
 {"row": 4, "column": 0, "w": 3, "h": 1, "widget": ["com.example.three"]}, {"row": 4, "column": 4, "app": ["com.android.settings"]},
 {"row": 5, "column": 0, "w": 4, "h": 1, "widget": ["name:five star"], "card": "search"}],
 [{"row": 0, "column": 1, "w": 3, "h": 2, "widget": ["com.example.three"]}, {"row": 3, "column": 0, "w": 5, "h": 1, "widget": ["com.example.one"]}, {"row": 5, "column": 0, "app": ["com.google.android.apps.messaging"]}]],
 "drawer": [[{"folder": "Google", "apps": ["every:google", "name:gmail", "name:maps"]}, {"app": ["com.android.settings"]}, {"app": ["name:clock"]}], [{"app": ["name:youtube"]}, {"folder": "", "apps": ["name:two", "name:three"]}]],
 "dock": [{"app": ["com.android.chrome"]}, {"app": ["com.example.none"]}, {"app": ["com.google.android.apps.photos"]}, {"app": ["name:five"]}]}
J
dump() { adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1; adb exec-out cat /sdcard/u.xml | sed 's/></>\n</g' > build/u.xml; }
at() { grep -E "(text|content-desc)=\"$1\"" build/u.xml | head -1 | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' | awk 'NF==4{print int(($1+$3)/2), int(($2+$4)/2)}'; }
tap() { local p; dump; p=$(at "$1"); echo "tap $1: $p"; [ -n "$p" ]; adb shell input tap $p; sleep "${2:-3}"; }
adb shell input keyevent HOME; sleep 12; adb push build/test-home.json /sdcard/Download/test-home.json > /dev/null
adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null; adb shell am start -n "$PKG/.ImportActivity"; sleep 4; adb exec-out screencap -p > $OUT/file-page.png; tap "Choose the file" 6; adb exec-out screencap -p > $OUT/file-pick.png
dump; [ -n "$(at 'test-home.json')" ] || { tap "Show roots" 2; tap Downloads 4; }; tap "test-home.json" 8
adb exec-out screencap -p > $OUT/file-found.png; tap "Use it for my whole home screen" 9; adb exec-out screencap -p > $OUT/file-ask.png
# Android asks whether widgets may be shown.
dump; grep -oE 'text="[^"]+"' build/u.xml | head -6; p=$(at "Always allow.*"); [ -z "$p" ] || { adb shell input tap $p; sleep 1; }
n=0; for i in $(seq 14); do dump; p=$(at "(Create|CREATE|Allow|ALLOW)"); [ -n "$p" ] || break; adb shell input tap $p; n=$((n+1)); sleep 4; done; echo "asked $n times"
sleep 15; adb shell input keyevent HOME; sleep 3; adb exec-out screencap -p > $OUT/file-1.png; adb shell input swipe 900 1000 150 1000 150; sleep 3; adb exec-out screencap -p > $OUT/file-2.png
adb shell input keyevent HOME; sleep 2; adb shell input swipe 540 1500 540 500 250; sleep 3; adb exec-out screencap -p > $OUT/file-3.png; adb shell input swipe 900 1100 200 1100 150; sleep 2; adb exec-out screencap -p > $OUT/file-4.png
adb logcat -d -s NewUI | cut -c32-200 | grep -E "from the file|widget|copied" ; dump; [ -z "$(adb logcat -d -b crash | grep -A3 "$PKG")" ]; echo "all passed"
