#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Builds DuoShell into build/apk/duoshell.apk (needs the Android SDK, NDK 29, a JDK 17, zip, curl).
#
# The Android app is compiled from app/. The kernel, the GPU host, and the parts that run inside
# iOS need Xcode and hours of building; they are taken, unchanged, from the iDroid release this
# source is based on, whose own sources are the rest of this repository (kernel/, gpu/, guest/,
# tools/). To build those too, see docs/building.md.
# That build is kept on the branch "parts": iDroid replaces its beta builds.
set -e
cd "$(dirname "$0")/.."
BASE=beta-b0020f9
BASE_SHA=d9822b83616abcff22669b682321c8ec60fd61216f5d9c6c29a7b9b5000fc431
VERSION_NAME=${VERSION_NAME:-1.0.0}
VERSION_CODE=${VERSION_CODE:-1}
SDK="${ANDROID_HOME:?Set ANDROID_HOME}"
JAR="$SDK/platforms/android-37.0/android.jar"
[ -f "$JAR" ] || JAR="$SDK/platforms/android-37/android.jar"
BT="$SDK/build-tools/$(ls "$SDK/build-tools" | grep -v rc | sort -V | tail -1)"
NDK="$SDK/ndk/29.0.14206865"  # not ANDROID_NDK: CI machines point that at an older one
CC="$NDK/toolchains/llvm/prebuilt/$(ls "$NDK/toolchains/llvm/prebuilt" | head -1)/bin/aarch64-linux-android29-clang"
O=build/apk
UP=build/idroid-$BASE.apk
mkdir -p build
[ -f "$UP" ] || curl -fsSL --retry 3 -o "$UP" "https://raw.githubusercontent.com/syedhaqanali1-star/Ios-android/parts/idroid-$BASE.apk"
echo "$BASE_SHA  $UP" | sha256sum -c -
rm -rf "$O" && mkdir -p "$O/classes" "$O/hidden" "$O/dex" "$O/gen"

"$BT/aapt2" compile --dir app/res -o "$O/res.zip"
"$BT/aapt2" link --debug-mode -o "$O/base.apk" -I "$JAR" --manifest app/AndroidManifest.xml --java "$O/gen" \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" "$O/res.zip"
CP="$JAR"
if [ -d app/hidden-api ]; then
  javac --release 8 -Xlint:-options -cp "$JAR" -d "$O/hidden" $(find app/hidden-api -name '*.java')
  CP="$CP:$O/hidden"
fi
for j in app/libs/runtime/*.jar; do CP="$CP:$j"; done
javac --release 8 -Xlint:-options -cp "$CP" -d "$O/classes" $(find app/src "$O/gen" -name '*.java')
find "$O/classes" -name '*.class' > "$O/dex-args.txt"
ls app/libs/runtime/*.jar >> "$O/dex-args.txt"
"$BT/d8" --lib "$JAR" --min-api 26 --output "$O/dex" "@$O/dex-args.txt"
(cd "$O/dex" && zip -q ../base.apk classes*.dex)
# The app alone, for the screen test on an emulator, which is no arm64 device.
cp "$O/base.apk" "$O/screens.apk"

unzip -q "$UP" 'lib/*' 'assets/*' -d "$O/parts"
"$CC" -O2 -Wall -Wextra -shared -fPIC -o "$O/parts/lib/arm64-v8a/libidroidpanel.so" app/jni/display.c app/jni/video.c \
  -landroid -lnativewindow -llog -ldl
"$CC" -O2 -Wall -Wextra -fPIE -pie -o "$O/parts/lib/arm64-v8a/libidroidrelay.so" tools/display-relay.c
cp LICENSE "$O/parts/assets/LICENSE"
git rev-parse HEAD > "$O/parts/assets/revision.txt" 2>/dev/null || true
(cd "$O/parts" && zip -q -r ../base.apk lib assets)

KS=${KEYSTORE:-build/debug.keystore}
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias debug \
  -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=DuoShell"
sign() {
  "$BT/zipalign" -f 4 "$O/$1.apk" "$O/$1-aligned.apk"
  "$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --out "$O/$2.apk" "$O/$1-aligned.apk"
}
sign base duoshell
sign screens duoshell-screens
ls -l "$O/duoshell.apk"
