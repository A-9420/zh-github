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

# JDK 兼容：CI runner 默认 JAVA_HOME 是 JDK 25，javac 25 对 -source 8 支持不稳，
# 这里若拿到的高于 21，自动往下找 17（再退 21），只有实在没有才用原值。
_jv() { "$1/bin/javac" -version 2>&1 | sed -n 's/^javac \([0-9][0-9]*\).*/\1/p' | head -1; }
if [ -x "$JDK/bin/javac" ]; then
  _v=$(_jv "$JDK")
  if [ -n "$_v" ] && [ "$_v" -gt 21 ]; then
    for _c in /usr/lib/jvm/temurin-17-jdk-amd64 /usr/lib/jvm/java-17-openjdk-amd64 \
              /usr/lib/jvm/temurin-21-jdk-amd64 /usr/lib/jvm/java-21-openjdk-amd64; do
      if [ -x "$_c/bin/javac" ]; then JDK="$_c"; break; fi
    done
    echo "[jdk] 原 javac 主版本 $_v 过高，改用 $JDK ($(_jv "$JDK"))"
  fi
fi
JAVAC="$JDK/bin/javac"
_JV=$(_jv "$JDK"); _JV=${_JV:-17}
if [ "$_JV" -ge 21 ]; then JAVAC_FLAGS="--release 8"; else JAVAC_FLAGS="-source 8 -target 8"; fi
echo "[jdk] javac=$JAVAC 主版本=$_JV flags=$JAVAC_FLAGS"
MIN_API=21
TARGET=Sdk34
OUT=""
SIGN=1
KS=""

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

# 密钥库：必须显式 --ks 指定发布证书（CI 从 Secrets 解码后传入）。
# 不传时回落到本机调试证书，仅用于本地自测——发布包绝不能用调试证书签。
# 发布证书：CN=MaCang，私钥在仓库 Secrets，公开仓库里不留任何 keystore 文件。
if [ -z "$KS" ]; then
  _self=$(cd "$(dirname "$0")" && pwd)
  for _k in "$TC/debug.keystore" "$_self/debug.keystore" "$PROJ/debug.keystore"; do
    [ -f "$_k" ] && KS="$_k" && break
  done
  [ -n "$KS" ] || KS="$TC/debug.keystore"
fi

# v6.12.29 前置闸：签名库必须在、口令必须给、指纹必须打出来。
# 教训：v6.12.27 的库放在 /tmp，机器清理后私钥不可复得，v6.12.28 被迫轮换证书、老用户只能卸载重装。
# 现在缺库/缺口令直接退出（rc=2），不再悄悄回落到调试证书去签发布包。
if [ "$SIGN" = "1" ] && [ -n "$KS" ]; then
  if [ ! -f "$KS" ]; then
    echo "[preflight] 找不到签名库: $KS" >&2
    echo "[preflight] 发布包不接受调试证书兜底；请把库放到项目私有位置（如 keys/macang-release.ks，600 权限、不入库）后用 --ks 指定" >&2
    exit 2
  fi
  if [ -z "$KS_PASS" ]; then
    echo "[preflight] 未设置 KS_PASS（签名库口令），拒绝继续" >&2
    exit 2
  fi
  _fp=$(keytool -list -v -keystore "$KS" -storepass "$KS_PASS" 2>/dev/null | sed -n 's/.*SHA256: *//p' | head -1 | tr -d '\r')
  if [ -z "$_fp" ]; then
    echo "[preflight] 用 KS_PASS 打不开签名库（口令错或库损坏）: $KS" >&2
    exit 2
  fi
  echo "[preflight] 签名库 OK: $KS"
  echo "[preflight] 证书 SHA-256: $_fp"
fi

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
    "$JAVAC" -nowarn $JAVAC_FLAGS -cp "$CP" -d "$BUILD/classes" $SRCS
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
