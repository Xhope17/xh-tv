#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
OUT="$ROOT/build/test-classes"
ANDROID_JAR="$ROOT/.sdk/android-12/android.jar"

rm -rf "$OUT"
mkdir -p "$OUT"

echo "[1/2] Compiling unit tests..."
javac -Xlint:-options -source 11 -target 11 \
  -cp "$ANDROID_JAR:$ROOT/build/classes" \
  -d "$OUT" \
  "$ROOT/tests/WatchNextLogicTest.java" \
  "$ROOT/tests/LauncherRulesTest.java" \
  "$ROOT/tests/PrivateDnsModeTest.java"

echo "[2/2] Running JVM unit tests..."
echo " -> WatchNextLogicTest"
java -cp "$OUT:$ROOT/build/classes:$ANDROID_JAR" WatchNextLogicTest
echo " -> LauncherRulesTest"
java -cp "$OUT:$ROOT/build/classes:$ANDROID_JAR" LauncherRulesTest
echo " -> PrivateDnsModeTest"
java -cp "$OUT:$ROOT/build/classes:$ANDROID_JAR" PrivateDnsModeTest
