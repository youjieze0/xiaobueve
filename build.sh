#!/usr/bin/env bash
# 构建 xiaobueve（肥鱼输入法）LSPosed 模块
#
# 依赖：
#   - JDK 11+（build-tools 34 的 d8 需要 JDK 11+）
#   - Android SDK build-tools（aapt2 / d8 / zipalign / apksigner）
#   - android.jar（platform 29+）
#
# 使用：
#   export ANDROID_JAR=/path/to/android.jar
#   export BUILD_TOOLS=/path/to/build-tools
#   export JAVA_HOME=/path/to/jdk
#   ./build.sh
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
OUT="$ROOT/build"
DIST="$ROOT/dist"
NAME="xiaobueve-v1"

JAVA_HOME="${JAVA_HOME:-}"
if [ -z "$JAVA_HOME" ]; then
    JAVA_BIN="$(command -v javac || true)"
    if [ -z "$JAVA_BIN" ]; then
        echo "找不到 javac，请设置 JAVA_HOME" >&2
        exit 1
    fi
    JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$JAVA_BIN")")")"
fi
export PATH="$JAVA_HOME/bin:$PATH"

if [ -z "${ANDROID_JAR:-}" ] || [ ! -f "$ANDROID_JAR" ]; then
    echo "请设置 ANDROID_JAR 指向 android.jar" >&2
    exit 1
fi
if [ -z "${BUILD_TOOLS:-}" ] || [ ! -x "$BUILD_TOOLS/aapt2" ]; then
    echo "请设置 BUILD_TOOLS 指向 build-tools 目录" >&2
    exit 1
fi

echo "JAVA_HOME   = $JAVA_HOME"
echo "ANDROID_JAR = $ANDROID_JAR"
echo "BUILD_TOOLS = $BUILD_TOOLS"

rm -rf "$OUT" "$DIST"
mkdir -p "$OUT/stub-classes" "$OUT/module-classes" "$OUT/dex" "$OUT/res-compiled" "$DIST"

# 1. 编译 Xposed API 桩（只用于编译，不打包）
javac -source 8 -target 8 -classpath "$ANDROID_JAR" \
    -d "$OUT/stub-classes" $(find "$ROOT/stub" -name '*.java')
(cd "$OUT/stub-classes" && jar cf "$OUT/stub.jar" de)

# 2. 编译模块
javac -source 8 -target 8 \
    -classpath "$ANDROID_JAR:$OUT/stub-classes" \
    -d "$OUT/module-classes" $(find "$ROOT/src" -name '*.java')
(cd "$OUT/module-classes" && jar cf "$OUT/module.jar" com)

# 3. d8 -> classes.dex
"$BUILD_TOOLS/d8" --release --min-api 29 \
    --lib "$ANDROID_JAR" --lib "$OUT/stub.jar" \
    --output "$OUT/dex" "$OUT/module.jar"

# 4. 资源 + manifest
"$BUILD_TOOLS/aapt2" compile --dir "$ROOT/res" -o "$OUT/res-compiled/res.zip"
"$BUILD_TOOLS/aapt2" link -o "$OUT/base.apk" \
    -I "$ANDROID_JAR" \
    --manifest "$ROOT/AndroidManifest.xml" \
    -R "$OUT/res-compiled/res.zip" \
    --min-sdk-version 29 --target-sdk-version 34 --auto-add-overlay

# 5. 加入 dex 与 xposed_init
python3 - "$OUT/base.apk" "$OUT/dex/classes.dex" "$ROOT/assets/xposed_init" <<'PY'
import sys, zipfile
apk, dex, init = sys.argv[1], sys.argv[2], sys.argv[3]
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(dex, 'classes.dex')
    z.write(init, 'assets/xposed_init')
PY

# 6. 对齐、签名
"$BUILD_TOOLS/zipalign" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"

KEYSTORE="$OUT/debug.keystore"
if [ ! -f "$KEYSTORE" ]; then
    keytool -genkeypair -keystore "$KEYSTORE" \
        -storepass android -keypass android \
        -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
"$BUILD_TOOLS/apksigner" sign \
    --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
    --out "$DIST/$NAME.apk" "$OUT/aligned.apk"

"$BUILD_TOOLS/apksigner" verify "$DIST/$NAME.apk"
echo "OK: $DIST/$NAME.apk"
