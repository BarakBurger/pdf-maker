#!/bin/bash
# Build PDF Maker without Gradle.
#   ./build.sh            build a release-signed APK (build/pdf-maker.apk)
#   ./build.sh <serial>   build the APK, install it on that device and launch it
#   ./build.sh --aab      build an upload-signed App Bundle (build/pdf-maker.aab)
#   ./build.sh --unsigned build an unsigned APK, for F-Droid and anyone else
#                         who signs with their own key
#
# Play only accepts the .aab for a new app. The APK is for testing on a device.
#
#
# No --key-pass here on purpose. apksigner reads a `file:` password source once
# and then hits end of file, so passing the same file to --ks-pass and
# --key-pass fails with "end of file reached". These keystores are PKCS12, where
# the key password is the keystore password, and apksigner falls back to the
# keystore password for the key when --key-pass is left out. A keystore with a
# separate key password would need its own file passed to --key-pass.
# DEBUGGABLE=1 marks the build debuggable, so `adb run-as` can read the app's
# private files while testing. Leave it unset for anything you hand over.
#
# The bundle is signed with the upload key, NOT the key Play serves to users:
# Play App Signing re-signs it. Override the defaults with KEYSTORE, KEY_ALIAS
# and KEYSTORE_PASS_FILE if the key ever moves.
#
# The APK is signed with the release key, the one that signs what is published
# outside Play (IzzyOnDroid, direct download). That signature has to stay the
# same for every future update, or no one can install the update over the app
# they already have. Override it with RELEASE_KEYSTORE, RELEASE_KEY_ALIAS and
# RELEASE_KEYSTORE_PASS_FILE. For this app it is the same key file as the Play
# upload key above. If the release keystore is missing the build falls back to
# the debug key and says so, loudly: a debug-signed APK must never be shipped.
set -euo pipefail

SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
# Highest installed build-tools and platform at or above TARGET_SDK, rather than
# one pinned version: this has to build on F-Droid's buildserver and on anyone
# else's machine, neither of which has the exact versions this Mac happens to.
BT="${BUILD_TOOLS:-$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1)}"
PLATFORM="${ANDROID_JAR:-$(ls -d "$SDK"/platforms/android-* 2>/dev/null | sort -V | tail -1)/android.jar}"
ADB="$SDK/platform-tools/adb"
BUNDLETOOL="${BUNDLETOOL:-$HOME/.android-tools/bundletool/bundletool.jar}"
KEYSTORE="${KEYSTORE:-$HOME/.android-keys/pdf-maker-upload.jks}"
KEY_ALIAS="${KEY_ALIAS:-upload}"
KEYSTORE_PASS_FILE="${KEYSTORE_PASS_FILE:-$HOME/.android-keys/pdf-maker-upload.pass}"
RELEASE_KEYSTORE="${RELEASE_KEYSTORE:-$HOME/.android-keys/pdf-maker-upload.jks}"
RELEASE_KEY_ALIAS="${RELEASE_KEY_ALIAS:-upload}"
RELEASE_KEYSTORE_PASS_FILE="${RELEASE_KEYSTORE_PASS_FILE:-$HOME/.android-keys/pdf-maker-upload.pass}"
MIN_SDK=26
TARGET_SDK=36
PKG=com.cmein.pdfmaker

export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home)}"
export PATH="$JAVA_HOME/bin:$PATH"

MODE=apk
SERIAL=""
if [ "${1:-}" = "--aab" ]; then MODE=aab
elif [ "${1:-}" = "--unsigned" ]; then MODE=unsigned
elif [ $# -ge 1 ]; then SERIAL="$1"; fi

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
if [ "$MODE" = unsigned ]; then
    # F-Droid, and anyone else who signs with their own key, wants it unsigned.
    cp build/aligned.apk build/pdf-maker-unsigned.apk
    echo "[6/6] done, UNSIGNED: build/pdf-maker-unsigned.apk ($(du -h build/pdf-maker-unsigned.apk | cut -f1))"
    exit 0
fi
if [ -f "$RELEASE_KEYSTORE" ] && [ -f "$RELEASE_KEYSTORE_PASS_FILE" ]; then
    echo "      key: RELEASE, $RELEASE_KEYSTORE (alias $RELEASE_KEY_ALIAS)"
    "$BT/apksigner" sign --min-sdk-version $MIN_SDK \
        --ks "$RELEASE_KEYSTORE" \
        --ks-pass "file:$RELEASE_KEYSTORE_PASS_FILE" \
        --ks-key-alias "$RELEASE_KEY_ALIAS" \
        --out build/pdf-maker.apk build/aligned.apk
else
    echo "      key: DEBUG. No release keystore at $RELEASE_KEYSTORE." >&2
    echo "      This APK carries the public Android debug key, so anyone" >&2
    echo "      can forge an update to it. Test device only, NEVER publish it." >&2
    "$BT/apksigner" sign --min-sdk-version $MIN_SDK \
        --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --key-pass pass:android \
        --ks-key-alias androiddebugkey \
        --out build/pdf-maker.apk build/aligned.apk
fi
"$BT/apksigner" verify build/pdf-maker.apk
"$BT/apksigner" verify --print-certs build/pdf-maker.apk | grep -i "SHA-256 digest"

echo "[6/6] done: build/pdf-maker.apk ($(du -h build/pdf-maker.apk | cut -f1))"

if [ -n "$SERIAL" ]; then
    echo "installing on $SERIAL"
    "$ADB" -s "$SERIAL" install -r -g build/pdf-maker.apk
    "$ADB" -s "$SERIAL" shell am start -n $PKG/.MainActivity
fi
