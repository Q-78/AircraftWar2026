#!/bin/bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
"$ROOT/scripts/build-server.sh"
JDK="${AW_JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
mkdir -p "$ROOT/build/network-tests"
"$JDK/bin/javac" --release 17 -encoding UTF-8 -d "$ROOT/build/network-tests" "$ROOT/app/src/main/java/edu/hitsz/aircraftwar/net/BattleClient.java" "$ROOT/tests/BattleClientChecks.java"
python3 "$ROOT/tests/network_test.py"
