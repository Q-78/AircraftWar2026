#!/bin/bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}"
JDK="${AW_JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
BT="${AW_BUILD_TOOLS:-$SDK/build-tools/36.0.0}"
ANDROID_JAR="${AW_ANDROID_JAR:-$SDK/platforms/android-37.0/android.jar}"
export JAVA_HOME="$JDK"
export PATH="$JDK/bin:$PATH"
OUT="$ROOT/build/manual"
mkdir -p "$ROOT/build" "$ROOT/apk"
# Each invocation uses new intermediates; failed builds never replace the last APK.
WORK="$(mktemp -d "$ROOT/build/package.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT
mkdir -p "$WORK/gen" "$WORK/classes" "$WORK/dex"
"$BT/aapt2" compile --dir "$ROOT/app/src/main/res" -o "$WORK/resources.zip"
"$BT/aapt2" link -o "$WORK/base.apk" -I "$ANDROID_JAR" --manifest "$ROOT/app/src/main/AndroidManifest.xml" \
  --java "$WORK/gen" --min-sdk-version 30 --target-sdk-version 36 -0 wav "$WORK/resources.zip"
find "$ROOT/app/src/main/java" "$WORK/gen" -name '*.java' > "$WORK/sources.txt"
"$JDK/bin/javac" -encoding UTF-8 --release 17 -classpath "$ANDROID_JAR" -d "$WORK/classes" @"$WORK/sources.txt"
"$JDK/bin/jar" cf "$WORK/classes.jar" -C "$WORK/classes" .
"$BT/d8" --lib "$ANDROID_JAR" --min-api 30 --output "$WORK/dex" "$WORK/classes.jar"
(cd "$WORK/dex" && zip -q -j "$WORK/base.apk" classes*.dex)
"$BT/zipalign" -f -p 4 "$WORK/base.apk" "$WORK/aligned.apk"
KEY="${AW_DEBUG_KEYSTORE:-$ROOT/build/debug.keystore}"
if [ ! -f "$KEY" ]; then
  "$JDK/bin/keytool" -genkeypair -keystore "$KEY" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Android Debug,O=Android,C=US' >/dev/null
fi
"$BT/apksigner" sign --ks "$KEY" --ks-pass pass:android --key-pass pass:android --out "$WORK/signed.apk" "$WORK/aligned.apk"
"$BT/apksigner" verify --verbose "$WORK/signed.apk"
mkdir -p "$OUT"
cp "$WORK/classes.jar" "$OUT/classes.jar"
cp "$WORK/signed.apk" "$ROOT/apk/AircraftWar2026-debug.apk"
shasum -a 256 "$ROOT/apk/AircraftWar2026-debug.apk"
"$BT/aapt2" dump badging "$ROOT/apk/AircraftWar2026-debug.apk" | head -6
