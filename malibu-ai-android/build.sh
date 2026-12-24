#!/usr/bin/env bash
# Build Malibu AI APK with the offline toolchain in ~/toolchain
# (jdk4py JRE + kotlin-compiler + aapt2 + d8 + zipalign + apksigner)
set -euo pipefail

cd "$(dirname "$0")"
TC="$HOME/toolchain"
OUT="$PWD/build"
DIST="$PWD/../dist"
APK_NAME="MalibuAI-2.0.1.apk"

export JAVA_HOME="$TC/jdk4py/jdk4py/java-runtime"
export PATH="$JAVA_HOME/bin:$TC/aaptjs3/bin/x64/linux:$PATH"
export LD_LIBRARY_PATH="$TC"

AAPT2="$TC/aaptjs3/bin/x64/linux/aapt2"
ANDROID_JAR="$TC/ex/android-platforms-master/android-34/android.jar"
D8_JAR="$TC/d8real.jar"
KOTLINC="$TC/kotlin/bin/kotlinc"
STDLIB="$TC/kotlin/lib/kotlin-stdlib.jar"
ZIPALIGN="$TC/zipalign"

echo "==> [1/8] icons"
python3 tools/gen_icons.py

echo "==> [2/8] aapt2 compile + link"
rm -rf "$OUT"
mkdir -p "$OUT"
mapfile -t RES_FILES < <(find res -type f)
"$AAPT2" compile "${RES_FILES[@]}" -o "$OUT/res.zip"
"$AAPT2" link \
  --manifest AndroidManifest.xml \
  -I "$ANDROID_JAR" \
  -R "$OUT/res.zip" \
  -o "$OUT/base.apk" \
  --min-sdk-version 24 \
  --target-sdk-version 34 \
  --version-code 3 \
  --version-name 2.0.1 \
  --auto-add-overlay

echo "==> [3/8] kotlinc"
"$KOTLINC" -jvm-target 1.8 -nowarn \
  -classpath "$ANDROID_JAR" \
  -d "$OUT/classes" \
  src

echo "==> [4/8] d8 -> dex"
mkdir -p "$OUT/dex"
java -Xmx2G -cp "$D8_JAR" com.android.tools.r8.D8 \
  --release --min-api 24 \
  --lib "$ANDROID_JAR" \
  --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class') \
  "$STDLIB"

echo "==> [5/8] package dex into apk"
python3 - "$OUT" <<'PYEOF'
import os, sys, zipfile
out = sys.argv[1]
src = zipfile.ZipFile(os.path.join(out, "base.apk"), "r")
dst_path = os.path.join(out, "withdex.apk")
dst = zipfile.ZipFile(dst_path, "w", zipfile.ZIP_DEFLATED)
for item in src.infolist():
    data = src.read(item.filename)
    zi = zipfile.ZipInfo(item.filename, date_time=item.date_time)
    zi.compress_type = item.compress_type
    zi.external_attr = item.external_attr
    dst.writestr(zi, data)
dst.write(os.path.join(out, "dex", "classes.dex"), "classes.dex")
dst.close()
src.close()
print("   withdex.apk:", os.path.getsize(dst_path), "bytes")
PYEOF

echo "==> [6/8] zipalign"
"$ZIPALIGN" -f -p 4 "$OUT/withdex.apk" "$OUT/aligned.apk"

echo "==> [7/8] sign"
KS="$TC/release.p12"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storetype PKCS12 -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass android -keypass android \
    -dname "CN=Malibu AI, OU=Malibu, O=Malibu AI, L=Dreieich, ST=Hesse, C=DE" >/dev/null
fi
rm -f "$OUT/$APK_NAME"
java -jar "$TC/apksigner.jar" sign \
  --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/$APK_NAME" "$OUT/aligned.apk"

echo "==> [8/8] verify"
java -jar "$TC/apksigner.jar" verify --verbose "$OUT/$APK_NAME"
"$AAPT2" dump badging "$OUT/$APK_NAME" | head -6

mkdir -p "$DIST"
cp "$OUT/$APK_NAME" "$DIST/$APK_NAME"
echo
echo "APK ready: $DIST/$APK_NAME ($(du -h "$DIST/$APK_NAME" | cut -f1))"
