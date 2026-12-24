#!/bin/sh
# Builds build/guest-home.apk. Needs a JDK, zip, and the Android SDK (platform 35, build-tools 35.0.0).
set -e
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK folder}"
JAR="$SDK/platforms/android-35/android.jar"
BT="$SDK/build-tools/35.0.0"
O=build
rm -rf "$O/classes" "$O/dex"
mkdir -p "$O/classes" "$O/dex"
"$BT/aapt2" link -o "$O/base.apk" -I "$JAR" --manifest AndroidManifest.xml --version-code 1 --version-name 1.0
javac --release 8 -Xlint:-options -cp "$JAR" -d "$O/classes" $(find src -name '*.java')
"$BT/d8" --release --lib "$JAR" --min-api 26 --output "$O/dex" $(find "$O/classes" -name '*.class')
(cd "$O/dex" && zip -q ../base.apk classes.dex)
"$BT/zipalign" -f 4 "$O/base.apk" "$O/aligned.apk"
# A throwaway local key. Keep build/key.jks: updates must be signed with the same one.
[ -f "$O/key.jks" ] || keytool -genkeypair -keystore "$O/key.jks" -storepass android -keypass android \
  -alias home -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Guest Home"
"$BT/apksigner" sign --ks "$O/key.jks" --ks-pass pass:android --out "$O/guest-home.apk" "$O/aligned.apk"
echo "Built $O/guest-home.apk"
