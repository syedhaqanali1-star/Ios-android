#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Builds DuoShell Home (home/), the home screen without iOS, into build/home/duoshell-home.apk.
# Needs only the Android SDK (platform 37), a JDK 17 and zip.
set -e
cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:?Set ANDROID_HOME}"
JAR="$SDK/platforms/android-37.0/android.jar"
[ -f "$JAR" ] || JAR="$SDK/platforms/android-37/android.jar"
BT="$SDK/build-tools/$(ls "$SDK/build-tools" | grep -v rc | sort -V | tail -1)"
LIB=$(ls app/libs/runtime/hiddenapibypass-*.jar)
O=build/home
rm -rf "$O" && mkdir -p "$O/classes" "$O/dex" "$O/gen" "$O/assets"
"$BT/aapt2" compile --dir home/res -o "$O/res.zip"
"$BT/aapt2" link -o "$O/base.apk" -I "$JAR" --manifest home/AndroidManifest.xml --java "$O/gen" \
  --version-code "${VERSION_CODE:-1}" --version-name "${VERSION_NAME:-1.0.0}" "$O/res.zip"
javac --release 8 -Xlint:-options -cp "$JAR:$LIB" -d "$O/classes" $(find home/src "$O/gen" -name '*.java')
"$BT/d8" --release --lib "$JAR" --min-api 26 --output "$O/dex" $(find "$O/classes" -name '*.class') "$LIB"
cp LICENSE app/libs/LICENSES.txt "$O/assets/"
(cd "$O/dex" && zip -q ../base.apk classes*.dex)
(cd "$O" && zip -q -r base.apk assets)
KS=build/debug.keystore
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias debug \
  -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=DuoShell"
"$BT/zipalign" -f 4 "$O/base.apk" "$O/aligned.apk"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --out "$O/duoshell-home.apk" "$O/aligned.apk"
ls -l "$O/duoshell-home.apk"
