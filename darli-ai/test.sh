#!/usr/bin/env bash
# JVM unit tests for the API layer (fixture HTTP server, no device, no internet)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
REPO="$(dirname "$ROOT")"
TC="$REPO/toolchain"

if [ ! -x "$TC/jdk/bin/java" ]; then
  JH="$(python3 -c 'import jdk4py; print(jdk4py.JAVA_HOME)' 2>/dev/null || true)"
  [ -n "$JH" ] && ln -sfn "$JH" "$TC/jdk"
fi
export PATH="$TC/jdk/bin:$PATH"

KOTLINC="$TC/kotlin19/node_modules/kotlin-compiler/bin/kotlinc"
STDLIB="$TC/kotlin19/node_modules/kotlin-compiler/lib/kotlin-stdlib.jar"
OUT="$ROOT/build/test-classes"
rm -rf "$OUT"
mkdir -p "$OUT"

echo "[test:compile] kotlinc (api + util + tests, pure JVM)"
"$KOTLINC" -nowarn -d "$OUT" \
  "$ROOT"/app/src/main/java/ai/arena/darli/api/*.kt \
  "$ROOT"/app/src/main/java/ai/arena/darli/util/*.kt \
  "$ROOT"/app/src/main/java/ai/arena/darli/data/ChatStore.kt \
  "$ROOT"/tests/*.kt

echo "[test:run]"
java -cp "$OUT:$STDLIB" ai.arena.darli.tests.ApiTestKt
