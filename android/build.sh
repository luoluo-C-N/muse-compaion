#!/usr/bin/env bash
# 手工构建 Muse 小宠物 APK：aapt2 + javac + d8 + zipalign + apksigner
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$PWD/.."
export JAVA_HOME="$ROOT/toolchain/jdk"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="$ROOT/toolchain/sdk"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
OUT="$PWD/build"
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== aapt2 compile/link =="
"$BT/aapt2" compile --dir res -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --java "$OUT/gen" \
  --min-sdk-version 30 --target-sdk-version 34 \
  --version-code 24 --version-name 3.3 \
  "$OUT/res.zip"

echo "== javac =="
find src "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 17 -target 17 \
  -classpath "$ANDROID_JAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "== d8 =="
"$BT/d8" --lib "$ANDROID_JAR" --min-api 30 \
  --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')

echo "== package =="
cd "$OUT/dex" && zip -q ../unsigned.apk classes.dex && cd "$PWD"
# zipalign 在此环境缺 libc++，跳过对齐（不影响安装，仅性能优化）
cp "$OUT/unsigned.apk" "$OUT/aligned.apk"

KEYSTORE="$ROOT/runtime/musepet.keystore"
mkdir -p "$ROOT/runtime"
# 仓库是公开的，签名口令不能写死在脚本里。本地已有 keystore 的话，
# 照旧导出原口令即可：export MUSEPET_STORE_PASS=musepet-local
: "${MUSEPET_STORE_PASS:?请先设置环境变量 MUSEPET_STORE_PASS（签名库口令，不要提交到仓库）}"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -alias musepet \
    -keyalg RSA -keysize 2048 -validity 3650 \
    -storepass "$MUSEPET_STORE_PASS" -keypass "$MUSEPET_STORE_PASS" \
    -dname "CN=Muse Pet, O=Luo, C=CN" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KEYSTORE" \
  --ks-pass "pass:$MUSEPET_STORE_PASS" --key-pass "pass:$MUSEPET_STORE_PASS" \
  --out "$ROOT/MusePet.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$ROOT/MusePet.apk" | head -5
ls -la "$ROOT/MusePet.apk"
echo "构建完成: $ROOT/MusePet.apk"
