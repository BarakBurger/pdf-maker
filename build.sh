#!/bin/bash
# Build and install PDF Maker without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
#   ./build.sh            build a debug-signed APK
#   ./build.sh <serial>   build, then install on that device and launch it
# DEBUGGABLE=1 marks the APK debuggable, so `adb run-as` can read its private files
# while testing. Leave it unset for anything you hand over.
set -euo pipefail

SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BT="$SDK/build-tools/37.0.0"
PLATFORM="$SDK/platforms/android-37.0/android.jar"
ADB="$SDK/platform-tools/adb"
MIN_SDK=26
TARGET_SDK=36

export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home)}"
export PATH="$JAVA_HOME/bin:$PATH"

cd "$(dirname "$0")"
rm -rf build
mkdir -p build/gen build/cls build/dex

echo "[1/6] resources"
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$PLATFORM" \
    --manifest AndroidManifest.xml --java build/gen build/res.zip \
    --min-sdk-version $MIN_SDK --target-sdk-version $TARGET_SDK --auto-add-overlay \
    ${DEBUGGABLE:+--debug-mode}

echo "[2/6] java"
javac -encoding UTF-8 --release 11 -Xlint:-options -cp "$PLATFORM" -d build/cls \
    $(find src build/gen -name '*.java')

echo "[3/6] dex"
"$BT/d8" --min-api $MIN_SDK --lib "$PLATFORM" --output build/dex \
    $(find build/cls -name '*.class')

echo "[4/6] package"
cp build/base.apk build/unaligned.apk
(cd build/dex && zip -q ../unaligned.apk classes.dex)

echo "[5/6] align + sign"
"$BT/zipalign" -f 4 build/unaligned.apk build/aligned.apk
"$BT/apksigner" sign --min-sdk-version $MIN_SDK \
    --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --key-pass pass:android \
    --ks-key-alias androiddebugkey \
    --out build/pdf-maker.apk build/aligned.apk
"$BT/apksigner" verify build/pdf-maker.apk

echo "[6/6] done: build/pdf-maker.apk ($(du -h build/pdf-maker.apk | cut -f1))"

if [ $# -ge 1 ]; then
    echo "installing on $1"
    "$ADB" -s "$1" install -r -g build/pdf-maker.apk
    "$ADB" -s "$1" shell am start -n com.barakburger.pdfmaker/.MainActivity
fi
