#!/bin/bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JDK="${AW_JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
"$JDK/bin/javac" --release 17 -encoding UTF-8 -d "$OUT" \
 "$ROOT/app/src/main/java/edu/hitsz/aircraftwar/Difficulty.java" \
 "$ROOT/app/src/main/java/edu/hitsz/aircraftwar/GameWorld.java" "$ROOT/tests/GameWorldTest.java" \
 "$ROOT/app/src/main/java/edu/hitsz/aircraftwar/rank/ScoreRecord.java" "$ROOT/tests/ScoreRecordTest.java"
"$JDK/bin/java" -cp "$OUT" edu.hitsz.aircraftwar.GameWorldTest
"$JDK/bin/java" -cp "$OUT" edu.hitsz.aircraftwar.ScoreRecordTest
