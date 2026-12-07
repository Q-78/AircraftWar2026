#!/bin/bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JDK="${AW_JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
"$ROOT/scripts/build-server.sh"
exec "$JDK/bin/java" --add-modules jdk.httpserver -jar "$ROOT/build/server/aircraft-server.jar" "${1:-127.0.0.1}" "${2:-8888}" "${3:-8080}" "$ROOT/build/server-data/ranks.properties"
