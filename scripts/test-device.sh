#!/bin/bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}"
JDK="${AW_JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
BT="$SDK/build-tools/36.0.0"
AJ="$SDK/platforms/android-37.0/android.jar"
ADB="$SDK/platform-tools/adb"
export JAVA_HOME="$JDK"
export PATH="$JDK/bin:$PATH"
OUT="$ROOT/build/device-tests"
mkdir -p "$OUT/classes" "$OUT/dex"
cat > "$OUT/AndroidManifest.xml" <<'MANIFEST'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="edu.hitsz.aircraftwar.tests">
<uses-sdk android:minSdkVersion="30" android:targetSdkVersion="36" />
<application android:label="AircraftWar checks" />
<instrumentation android:name="edu.hitsz.aircraftwar.DeviceChecks" android:targetPackage="edu.hitsz.aircraftwar" />
</manifest>
MANIFEST
"$BT/aapt2" link -I "$AJ" --manifest "$OUT/AndroidManifest.xml" -o "$OUT/tests.apk"
"$JDK/bin/javac" --release 17 -encoding UTF-8 -cp "$AJ:$ROOT/build/manual/classes.jar" -d "$OUT/classes" "$ROOT/tests/DeviceChecks.java"
"$JDK/bin/jar" cf "$OUT/tests.jar" -C "$OUT/classes" .
"$BT/d8" --lib "$AJ" --classpath "$ROOT/build/manual/classes.jar" --min-api 30 --output "$OUT/dex" "$OUT/tests.jar"
(cd "$OUT/dex" && zip -q -j "$OUT/tests.apk" classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/tests.apk" "$OUT/aligned.apk"
"$BT/apksigner" sign --ks "${AW_DEBUG_KEYSTORE:-$ROOT/build/debug.keystore}" --ks-pass pass:android --key-pass pass:android --out "$OUT/signed.apk" "$OUT/aligned.apk"
"$ADB" install -r "$OUT/signed.apk"
"$ADB" shell am force-stop edu.hitsz.aircraftwar
"$ADB" logcat -c
"$ADB" shell am instrument -w edu.hitsz.aircraftwar.tests/edu.hitsz.aircraftwar.DeviceChecks | tee "$OUT/result.txt"
"$ADB" logcat -d -v threadtime > "$OUT/logcat.txt"
grep -q 'PASS .* device assertions' "$OUT/result.txt"
if grep -E 'FATAL EXCEPTION|ANR in edu.hitsz.aircraftwar|AWTest.*FAILED' "$OUT/logcat.txt"; then exit 1; fi

python3 "$ROOT/scripts/check-audio-log.py" "$OUT/logcat.txt"
