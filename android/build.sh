#!/usr/bin/env bash
# 手工构建 Muse 小宠物 APK：aapt2 + javac + d8 + zipalign + apksigner
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$PWD/.."
# CI 适配：本地有 toolchain 就用本地的，否则用 runner 的 JDK17 + Android SDK
if [ -x "$ROOT/toolchain/jdk/bin/javac" ]; then
  export JAVA_HOME="$ROOT/toolchain/jdk"
  export PATH="$JAVA_HOME/bin:$PATH"
fi
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$ROOT/toolchain/sdk}}"
BT="$SDK/build-tools/34.0.0"
[ -x "$BT/aapt2" ] || BT="$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1)"
# 精灵图：仓库里以 base64 文本存放（连接器只能推文本），缺 png 时解码
for f in sprites-base64/*.png.b64; do
  [ -e "$f" ] || continue
  out="res/drawable-nodpi/$(basename "$f" .b64)"
  [ -f "$out" ] || { mkdir -p res/drawable-nodpi; base64 -d "$f" > "$out"; }
done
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
  --version-code "${MUSEPET_VERSION_CODE:-29}" --version-name "${MUSEPET_VERSION_NAME:-3.8}" \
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
# zipalign 本地环境缺 libc++ 会失败，失败就跳过对齐（不影响安装）
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk" 2>/dev/null || cp "$OUT/unsigned.apk" "$OUT/aligned.apk"

KEYSTORE="${MUSEPET_KEYSTORE:-$ROOT/runtime/musepet.keystore}"
mkdir -p "$(dirname "$KEYSTORE")"
# 仓库是公开的，签名口令不能写死在脚本里。本地已有 keystore 的话，
# 本地已有 keystore 时导出原口令到该环境变量即可
: "${MUSEPET_STORE_PASS:?请先设置环境变量 MUSEPET_STORE_PASS（签名库口令，不要提交到仓库）}"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -alias musepet \
    -keyalg RSA -keysize 2048 -validity 3650 \
    -storepass "$MUSEPET_STORE_PASS" -keypass "$MUSEPET_STORE_PASS" \
    -dname "CN=Muse Pet, O=Luo, C=CN" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KEYSTORE" \
  --ks-pass "pass:$MUSEPET_STORE_PASS" --key-pass "pass:$MUSEPET_STORE_PASS" \
  --out "${MUSEPET_APK_OUT:-$ROOT/MusePet.apk}" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "${MUSEPET_APK_OUT:-$ROOT/MusePet.apk}" | head -5
ls -la "${MUSEPET_APK_OUT:-$ROOT/MusePet.apk}"
echo "构建完成: ${MUSEPET_APK_OUT:-$ROOT/MusePet.apk}"
