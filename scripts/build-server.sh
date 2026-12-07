#!/bin/bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JDK="${AW_JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
mkdir -p "$ROOT/build/server/classes"
"$JDK/bin/javac" --release 17 -encoding UTF-8 --add-modules jdk.httpserver -d "$ROOT/build/server/classes" "$ROOT/server/AircraftServer.java"
"$JDK/bin/jar" --create --file "$ROOT/build/server/aircraft-server.jar" --main-class AircraftServer -C "$ROOT/build/server/classes" .
echo "Built build/server/aircraft-server.jar"
