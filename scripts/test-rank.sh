#!/bin/bash
set -euo pipefail
# Default is compilation only: no adb calls and no running app is interrupted.
MODE="${1:---build-only}"
if [[ "$#" -gt 1 || ( "$MODE" != "--build-only" && "$MODE" != "--run" ) ]]; then
  echo "Usage: $0 [--build-only|--run]" >&2
  exit 2
fi
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}"
JDK="${AW_JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
BT="$SDK/build-tools/36.0.0"
AJ="$SDK/platforms/android-37.0/android.jar"
ADB="$SDK/platform-tools/adb"
export JAVA_HOME="$JDK"
export PATH="$JDK/bin:$PATH"
OUT="$ROOT/build/rank-tests"
rm -rf "$OUT/classes" "$OUT/dex"
mkdir -p "$OUT/classes" "$OUT/dex"
if [[ ! -f "$ROOT/build/manual/classes.jar" ]]; then
  echo "Build the game with scripts/build-debug.sh first." >&2
  exit 1
fi
cat > "$OUT/AndroidManifest.xml" <<'MANIFEST'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="edu.hitsz.aircraftwar.tests">
<uses-sdk android:minSdkVersion="30" android:targetSdkVersion="36" />
<application android:label="AircraftWar checks" />
<instrumentation android:name="edu.hitsz.aircraftwar.RankDeviceChecks" android:targetPackage="edu.hitsz.aircraftwar" />
</manifest>
MANIFEST
"$BT/aapt2" link -I "$AJ" --manifest "$OUT/AndroidManifest.xml" -o "$OUT/tests.apk"
"$JDK/bin/javac" --release 17 -encoding UTF-8 -cp "$AJ:$ROOT/build/manual/classes.jar" -d "$OUT/classes" "$ROOT/tests/RankDeviceChecks.java"
"$JDK/bin/jar" cf "$OUT/tests.jar" -C "$OUT/classes" .
"$BT/d8" --lib "$AJ" --classpath "$ROOT/build/manual/classes.jar" --min-api 30 --output "$OUT/dex" "$OUT/tests.jar"
(cd "$OUT/dex" && zip -q -j "$OUT/tests.apk" classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/tests.apk" "$OUT/aligned.apk"
"$BT/apksigner" sign --ks "${AW_DEBUG_KEYSTORE:-$ROOT/build/debug.keystore}" --ks-pass pass:android --key-pass pass:android --out "$OUT/signed.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify "$OUT/signed.apk"
echo "PASS rank instrumentation compilation and APK signature (not device execution)"
if [[ "$MODE" == "--build-only" ]]; then exit 0; fi
# --run deliberately installs the test APK, interrupts the game and writes reserved fixtures.
PACKAGE_INFO="$("$ADB" shell dumpsys package edu.hitsz.aircraftwar)"
if [[ "$PACKAGE_INFO" != *"versionCode=4 "* && "$PACKAGE_INFO" != *"versionCode=5 "* ]]; then
  echo "Install the current 4.0 or 5.0 game APK before device checks." >&2
  exit 1
fi
START_TIME="$("$ADB" shell date '+%m-%d %H:%M:%S.000' | tr -d '\r')"
trap '"$ADB" logcat -d -v threadtime -T "$START_TIME" -s AWRankTest:I AWRank:E AndroidRuntime:E > "$OUT/logcat.txt"' EXIT
"$ADB" install -r "$OUT/signed.apk"
"$ADB" shell am force-stop edu.hitsz.aircraftwar
for phase in write read; do
  "$ADB" shell am instrument -w -e phase "$phase" edu.hitsz.aircraftwar.tests/edu.hitsz.aircraftwar.RankDeviceChecks | tee "$OUT/$phase.txt"
  "$ADB" shell am force-stop edu.hitsz.aircraftwar
  grep -q 'PASS .* rank assertions' "$OUT/$phase.txt"
done
"$ADB" logcat -d -v threadtime -T "$START_TIME" -s AWRankTest:I AWRank:E AndroidRuntime:E > "$OUT/logcat.txt"
if grep -E 'FATAL EXCEPTION|AWRankTest.*FAILED' "$OUT/logcat.txt"; then exit 1; fi
