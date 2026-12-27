#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="$ROOT/.sdk"
BT="$SDK/android-16"
ANDROID_JAR="$SDK/android-12/android.jar"
BUILD="$ROOT/build"
OUT="$ROOT/xh-tv.apk"
KS="$ROOT/debug.keystore"

rm -rf "$BUILD"
mkdir -p "$BUILD/res" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"

echo "[1/6] Compiling resources with aapt2..."
"$BT/aapt2" compile --dir "$ROOT/res" -o "$BUILD/res.zip"

echo "[2/6] Linking resources and manifest..."
"$BT/aapt2" link \
  -o "$BUILD/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$ROOT/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  --auto-add-overlay \
  "$BUILD/res.zip"

echo "[3/6] Compiling Java sources..."
JAVA_SOURCES=$(find "$ROOT/src" -name '*.java' | sort)
javac -Xlint:-options -source 11 -target 11 \
  -cp "$ANDROID_JAR" \
  -d "$BUILD/classes" \
  "$BUILD/gen/com/bmodev/xhtv/R.java" \
  $JAVA_SOURCES

echo "[4/6] Converting bytecode to DEX with d8..."
CLASS_FILES=$(find "$BUILD/classes" -name '*.class' | sort)
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$BUILD/dex" $CLASS_FILES

echo "[5/6] Packaging assets and aligning APK..."
cp "$BUILD/base.apk" "$BUILD/unaligned.apk"
(cd "$BUILD/dex" && zip -q -u "$BUILD/unaligned.apk" classes.dex)
if [ -d "$ROOT/assets" ]; then
  (cd "$ROOT" && zip -q -r -u "$BUILD/unaligned.apk" assets)
fi
"$BT/zipalign" -f -p 4 "$BUILD/unaligned.apk" "$BUILD/aligned.apk"

echo "[6/6] Signing APK..."
if [ ! -f "$KS" ]; then
  keytool -genkeypair -v \
    -keystore "$KS" \
    -storepass android -keypass android \
    -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=xh-tv,O=bmodev,C=EC" >/dev/null 2>&1
fi

"$BT/apksigner" sign \
  --ks "$KS" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --ks-key-alias androiddebugkey \
  --out "$OUT" \
  "$BUILD/aligned.apk"

"$BT/apksigner" verify --print-certs "$OUT" | head -n 3
ls -lh "$OUT"
echo "BUILD SUCCESS: $OUT"
