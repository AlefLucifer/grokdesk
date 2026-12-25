#!/usr/bin/env bash
# Darli Ai — offline APK pipeline (no Gradle, no Google Maven)
# aapt2 compile/link → R.java via ECJ → kotlinc → dx → zip → zipalign → apksigner
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
REPO="$(dirname "$ROOT")"
TC="$REPO/toolchain"
OUT="$ROOT/build"
VER_NAME="0.1.2"
VER_CODE=3
APK_NAME="DarliAi-${VER_NAME}.apk"

# ---- java (jdk4py runtime; symlink kept inside toolchain/) ----
if [ ! -x "$TC/jdk/bin/java" ]; then
  JH="$(python3 -c 'import jdk4py; print(jdk4py.JAVA_HOME)' 2>/dev/null || true)"
  [ -n "$JH" ] && ln -sfn "$JH" "$TC/jdk"
fi
export PATH="$TC/jdk/bin:$PATH"
command -v java >/dev/null || { echo "FATAL: java not found"; exit 1; }
command -v keytool >/dev/null || { echo "FATAL: keytool not found"; exit 1; }

AAPT2="$TC/aapt/node_modules/aaptjs3/bin/x64/linux/aapt2"
# Kotlin 1.9.25: its stdlib is (almost) free of invokedynamic, which dx cannot desugar
KOTLINC="$TC/kotlin19/node_modules/kotlin-compiler/bin/kotlinc"
STDLIB="$TC/kotlin19/node_modules/kotlin-compiler/lib/kotlin-stdlib.jar"
ANDROID_JAR="$TC/lib/android.jar"
ECJ="$TC/lib/ecj.jar"
DX="$TC/lib/dx.jar"
APKSIGNER="$TC/lib/apksigner.jar"
KEYSTORE="$TC/nova.p12"
MANIFEST="$ROOT/app/src/main/AndroidManifest.xml"
RES="$ROOT/app/src/main/res"
ASSETS="$ROOT/app/src/main/assets"
SRC="$ROOT/app/src/main/java"
KS_PASS="android"

for f in "$AAPT2" "$KOTLINC" "$STDLIB" "$ANDROID_JAR" "$ECJ" "$DX" "$APKSIGNER" "$KEYSTORE"; do
  [ -e "$f" ] || { echo "FATAL: missing $f"; exit 1; }
done

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes"

echo "[1/8] aapt2 compile resources"
"$AAPT2" compile --dir "$RES" -o "$OUT/res.zip"

echo "[2/8] aapt2 link → base.apk (+R.java)"
"$AAPT2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" \
  --manifest "$MANIFEST" \
  --min-sdk-version 26 --target-sdk-version 28 \
  --version-code "$VER_CODE" --version-name "$VER_NAME" \
  --java "$OUT/gen" -A "$ASSETS" --auto-add-overlay \
  "$OUT/res.zip"

echo "[3/8] ECJ compile R.java"
RJAVA=$(find "$OUT/gen" -name 'R.java' | head -1)
[ -n "$RJAVA" ] || { echo "FATAL: R.java not generated"; exit 1; }
java -jar "$ECJ" -source 8 -target 8 -nowarn \
  -bootclasspath "$ANDROID_JAR" -d "$OUT/classes" "$RJAVA"

echo "[4/8] kotlinc"
KOTLINC_SOURCES=$(find "$SRC" -name '*.kt')
[ -n "$KOTLINC_SOURCES" ] || { echo "FATAL: no .kt sources"; exit 1; }
"$KOTLINC" -jvm-target 1.8 -nowarn \
  -Xlambdas=class -Xsam-conversions=class -Xstring-concat=inline \
  -classpath "$ANDROID_JAR:$OUT/classes" \
  -d "$OUT/classes" $KOTLINC_SOURCES

echo "[5/8] dx → classes.dex"
# strip multi-release/module-info entries from stdlib (dx cannot parse them)
python3 - "$STDLIB" "$OUT/stdlib-dex.jar" <<'PY'
import sys, zipfile
src, dst = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, 'w') as zout:
    for i in zin.infolist():
        n = i.filename
        if n.startswith('META-INF/') or n.endswith('module-info.class'):
            continue
        if n.endswith('.class'):
            zout.writestr(i, zin.read(n))
print('stdlib filtered ->', dst)
PY
java -cp "$DX" com.android.dx.command.Main --dex --min-sdk-version 26 \
  --output="$OUT/classes.dex" "$OUT/classes" "$OUT/stdlib-dex.jar"

echo "[5b/8] assert: our classes are indy-free (dx cannot desugar invokedynamic)"
python3 - "$OUT/classes" "$OUT/stdlib-dex.jar" <<'PY'
import sys, zipfile, os
classes_dir, stdlib = sys.argv[1], sys.argv[2]
# 1) our own classes: zero tolerance
bad_ours = []
for root, _, files in os.walk(classes_dir):
    for f in files:
        if f.endswith('.class'):
            p = os.path.join(root, f)
            d = open(p, 'rb').read()
            if b'LambdaMetafactory' in d or b'StringConcatFactory' in d:
                bad_ours.append(p)
if bad_ours:
    print('FATAL: our classes contain indy:', bad_ours)
    sys.exit(1)
# 2) stdlib: allow only the two known 1.9-era classes (unused by this app)
ALLOWED = {b'kotlin/comparisons/ComparisonsKt__ComparisonsKt.class',
           b'kotlin/streams/jdk8/StreamsKt.class'}
bad_std = []
with zipfile.ZipFile(stdlib) as z:
    for n in z.namelist():
        if n.endswith('.class'):
            d = z.read(n)
            if (b'LambdaMetafactory' in d or b'StringConcatFactory' in d) and n.encode() not in ALLOWED:
                bad_std.append(n)
if bad_std:
    print('FATAL: unexpected indy in stdlib:', bad_std)
    sys.exit(1)
print('indy check passed (ours=0, stdlib allowlist only) ✓')
PY

echo "[6/8] package dex into apk"
python3 - "$OUT/base.apk" "$OUT/classes.dex" "$OUT/packed.apk" <<'PY'
import sys, zipfile
src, dex, dst = sys.argv[1:4]
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, 'w') as out:
    for i in zin.infolist():
        out.writestr(i, zin.read(i.filename))
    out.write(dex, 'classes.dex')
print('packed', dst)
PY

echo "[7/8] zipalign + sign"
python3 "$TC/zipalign.py" align "$OUT/packed.apk" "$OUT/aligned.apk"
java -jar "$APKSIGNER" sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" \
  --key-pass "pass:$KS_PASS" --out "$OUT/final.apk" "$OUT/aligned.apk"
java -jar "$APKSIGNER" verify "$OUT/final.apk"

echo "[8/8] badging"
"$AAPT2" dump badging "$OUT/final.apk" | head -8

cp "$OUT/final.apk" "$REPO/$APK_NAME"
echo "APK ready: $REPO/$APK_NAME ($(stat -c%s "$REPO/$APK_NAME") bytes)"
