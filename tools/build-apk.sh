#!/bin/bash
# 从源码目录直接构建可安装的 APK（无需 Gradle / Android Studio）
# 本文件是仓库内固化副本（来源：本机 apk-build-script 技能），
# 目的：让 GitHub Actions / 任意机器都能复现同一份构建，不依赖个人目录。
# 用法: build-apk.sh <项目目录> [-o 输出.apk] [--no-sign] [--min-api 21] [--target 34] [--ks 密钥库]
set -e

TC="${APK_TOOLCHAIN:-/home/user/.local/opt/apk-toolchain}"
BT="$TC/build-tools"
JDK="$TC/jdk17"
AJ="${ANDROID_JAR:-$TC/platform/android.jar}"
JAVAC="$JDK/bin/javac"
MIN_API=21
TARGET=Sdk34
OUT=""
SIGN=1
KS="$TC/debug.keystore"

PROJ="$1"; shift || true
while [ $# -gt 0 ]; do
  case "$1" in
    -o) OUT="$2"; shift 2;;
    --no-sign) SIGN=0; shift;;
    --min-api) MIN_API="$2"; shift 2;;
    --target) TARGET="$2"; shift 2;;
    --ks) KS="$2"; shift 2;;
    *) echo "未知参数: $1" >&2; exit 2;;
  esac
done

[ -d "$PROJ" ] || { echo "项目目录不存在: $PROJ" >&2; exit 2; }
PROJ=$(cd "$PROJ" && pwd)
OUT=${OUT:-$PROJ/build/app-release.apk}

BUILD="$PROJ/build"
rm -rf "$BUILD/classes" "$BUILD/dex" "$BUILD/res.zip"
mkdir -p "$BUILD/classes" "$BUILD/dex"

# 1) 编译 Java 源码（src/ 或 java/ 均可）
SRC_DIR=""
[ -d "$PROJ/src" ] && SRC_DIR="$PROJ/src"
[ -z "$SRC_DIR" ] && [ -d "$PROJ/java" ] && SRC_DIR="$PROJ/java"
if [ -n "$SRC_DIR" ]; then
  SRCS=$(find "$SRC_DIR" -name '*.java')
  if [ -n "$SRCS" ]; then
    echo "[1/5] javac 编译 $(echo "$SRCS" | wc -l) 个源文件"
    CP="$AJ"
    for j in "$PROJ"/libs/*.jar; do [ -f "$j" ] && CP="$CP:$j"; done
    "$JAVAC" -nowarn -source 8 -target 8 -cp "$CP" -d "$BUILD/classes" $SRCS
  fi
fi

# 2) d8 转 dex
if [ -d "$BUILD/classes" ] && [ -n "$(find "$BUILD/classes" -name '*.class' -print -quit)" ]; then
  echo "[2/5] d8 生成 classes.dex"
  "$BT/d8" --lib "$AJ" --min-api "$MIN_API" --release --output "$BUILD/dex" \
    $(find "$BUILD/classes" -name '*.class' | sort)
else
  echo "[2/5] 跳过 dex（无 Java 源码）"
fi

# 3) aapt2 编译并链接资源
RES_ARGS=""
if [ -d "$PROJ/res" ]; then
  echo "[3/5] aapt2 编译资源"
  "$BT/aapt2" compile --dir "$PROJ/res" -o "$BUILD/res.zip"
  RES_ARGS="$BUILD/res.zip"
fi
ASSET_ARG=""
[ -d "$PROJ/assets" ] && ASSET_ARG="-A $PROJ/assets"
echo "[3/5] aapt2 link 生成基础 APK（min=$MIN_API target=$TARGET）"
"$BT/aapt2" link -o "$BUILD/base.apk" -I "$AJ" \
  --manifest "$PROJ/AndroidManifest.xml" --min-sdk-version "$MIN_API" \
  --target-sdk-version "$TARGET" $ASSET_ARG $RES_ARGS

# 4) 合并 dex 进 APK
if [ -f "$BUILD/dex/classes.dex" ]; then
  ( cd "$BUILD/dex" && zip -q -j "$BUILD/base.apk" classes*.dex )
fi
# 合并 libs 中的原生库 / 额外资产（若存在）
[ -d "$PROJ/assets" ] || true

# 5) 对齐 + 签名
mkdir -p "$(dirname "$OUT")"
"$BT/zipalign" -f -p 4 "$BUILD/base.apk" "$BUILD/aligned.apk"
if [ "$SIGN" = "1" ]; then
  echo "[4/5] apksigner 签名（$KS）"
  KS_PASS=${KS_PASS:-android}
  "$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
    --out "$OUT" "$BUILD/aligned.apk"
  echo "[5/5] 校验签名"
  "$BT/apksigner" verify --print-certs "$OUT" | head -4
else
  cp "$BUILD/aligned.apk" "$OUT"
  echo "[4/5] 跳过签名（未签名包不可直接安装）"
fi
echo "✅ 产物: $OUT"
