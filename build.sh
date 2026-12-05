#!/bin/bash
# Build PDF Maker without Gradle.
#   ./build.sh            build a debug-signed APK  (build/pdf-maker.apk)
#   ./build.sh <serial>   build the APK, install it on that device and launch it
#   ./build.sh --aab      build an upload-signed App Bundle (build/pdf-maker.aab)
#
# Play only accepts the .aab for a new app. The APK is for testing on a device.
#
# DEBUGGABLE=1 marks the build debuggable, so `adb run-as` can read the app's
# private files while testing. Leave it unset for anything you hand over.
#
# The bundle is signed with the upload key, NOT the key Play serves to users:
# Play App Signing re-signs it. Override the defaults with KEYSTORE, KEY_ALIAS
# and KEYSTORE_PASS_FILE if the key ever moves.
set -euo pipefail

SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BT="$SDK/build-tools/37.0.0"
PLATFORM="$SDK/platforms/android-37.0/android.jar"
ADB="$SDK/platform-tools/adb"
BUNDLETOOL="${BUNDLETOOL:-$HOME/.android-tools/bundletool/bundletool.jar}"
KEYSTORE="${KEYSTORE:-$HOME/.android-keys/pdf-maker-upload.jks}"
KEY_ALIAS="${KEY_ALIAS:-upload}"
KEYSTORE_PASS_FILE="${KEYSTORE_PASS_FILE:-$HOME/.android-keys/pdf-maker-upload.pass}"
MIN_SDK=26
TARGET_SDK=36
PKG=com.cmein.pdfmaker

export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home)}"
export PATH="$JAVA_HOME/bin:$PATH"

MODE=apk
SERIAL=""
if [ "${1:-}" = "--aab" ]; then MODE=aab; elif [ $# -ge 1 ]; then SERIAL="$1"; fi

cd "$(dirname "$0")"
rm -rf build
mkdir -p build/gen build/cls build/dex

echo "[1/6] resources"
"$BT/aapt2" compile --dir res -o build/res.zip
LINK_FORMAT=""
[ "$MODE" = aab ] && LINK_FORMAT="--proto-format"
"$BT/aapt2" link -o build/linked.apk -I "$PLATFORM" \
    --manifest AndroidManifest.xml --java build/gen build/res.zip \
    --min-sdk-version $MIN_SDK --target-sdk-version $TARGET_SDK --auto-add-overlay \
    $LINK_FORMAT ${DEBUGGABLE:+--debug-mode}

echo "[2/6] java"
javac -encoding UTF-8 --release 11 -Xlint:-options -cp "$PLATFORM" -d build/cls \
    $(find src build/gen -name '*.java')

echo "[3/6] dex"
"$BT/d8" --min-api $MIN_SDK --lib "$PLATFORM" --output build/dex \
    $(find build/cls -name '*.class')

if [ "$MODE" = aab ]; then
    [ -f "$BUNDLETOOL" ] || { echo "bundletool not found at $BUNDLETOOL" >&2; exit 1; }
    [ -f "$KEYSTORE" ] || { echo "upload keystore not found at $KEYSTORE" >&2; exit 1; }

    echo "[4/6] bundle layout"
    # bundletool wants the module laid out as manifest/ dex/ res/ resources.pb,
    # not the flat shape aapt2 emits.
    rm -rf build/module && mkdir -p build/module/manifest build/module/dex
    (cd build/module && unzip -q ../linked.apk)
    mv build/module/AndroidManifest.xml build/module/manifest/AndroidManifest.xml
    cp build/dex/classes.dex build/module/dex/classes.dex
    (cd build/module && zip -q -r -X ../module.zip manifest dex resources.pb res \
        -x '.DS_Store' '__MACOSX/*')

    echo "[5/6] build + sign bundle"
    rm -f build/pdf-maker.aab
    java -jar "$BUNDLETOOL" build-bundle \
        --modules=build/module.zip --output=build/pdf-maker.aab
    jarsigner -digestalg SHA-256 -sigalg SHA256withRSA \
        -keystore "$KEYSTORE" \
        -storepass:file "$KEYSTORE_PASS_FILE" -keypass:file "$KEYSTORE_PASS_FILE" \
        build/pdf-maker.aab "$KEY_ALIAS" >/dev/null
    jarsigner -verify build/pdf-maker.aab >/dev/null && echo "signature verified"

    echo "[6/6] done: build/pdf-maker.aab ($(du -h build/pdf-maker.aab | cut -f1))"
    exit 0
fi

echo "[4/6] package"
cp build/linked.apk build/unaligned.apk
(cd build/dex && zip -q ../unaligned.apk classes.dex)

echo "[5/6] align + sign"
"$BT/zipalign" -f 4 build/unaligned.apk build/aligned.apk
"$BT/apksigner" sign --min-sdk-version $MIN_SDK \
    --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --key-pass pass:android \
    --ks-key-alias androiddebugkey \
    --out build/pdf-maker.apk build/aligned.apk
"$BT/apksigner" verify build/pdf-maker.apk

echo "[6/6] done: build/pdf-maker.apk ($(du -h build/pdf-maker.apk | cut -f1))"

if [ -n "$SERIAL" ]; then
    echo "installing on $SERIAL"
    "$ADB" -s "$SERIAL" install -r -g build/pdf-maker.apk
    "$ADB" -s "$SERIAL" shell am start -n $PKG/.MainActivity
fi
