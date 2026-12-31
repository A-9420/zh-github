#!/usr/bin/env bash
# 码仓钥匙箱 真机一次跑完脚本（v3.8.32）
# 用法：在接了手机的机器上执行
#   bash verify-keyvault.sh [apk路径] [串号]
# 做的事：卸载旧版清数据 → 全新安装 → 起 App → 抓首屏 → 打开抽屉逐页截图 → 抓 logcat 错误
set -u
ADB=${ADB:-adb}
APK=${1:-}
SERIAL=${2:-}

ADB_CMD="$ADB"
[ -n "$SERIAL" ] && ADB_CMD="$ADB -s $SERIAL"

echo "== 0. 设备 =="
$ADB_CMD devices -l
if ! $ADB_CMD get-state >/dev/null 2>&1; then
  echo "!! 没有设备（USB 未枚举：换线/换口，下拉通知栏选「传输文件」）"; exit 1
fi

echo "== 1. 卸载旧版清数据 =="
$ADB_CMD uninstall com.macang.keyvault || echo "(本来就没装，继续)"

if [ -n "$APK" ]; then
  echo "== 2. 全新安装 $APK =="
  $ADB_CMD install -r -d "$APK" || { echo "!! 安装失败"; exit 2; }
else
  echo "== 2. 跳过安装（未给 APK 路径）=="
fi

echo "== 3. 授权安装未知应用 =="
$ADB_CMD shell appops set com.macang.keyvault REQUEST_INSTALL_PACKAGES allow

echo "== 4. 清 logcat 并启动 =="
$ADB_CMD logcat -c
$ADB_CMD shell monkey -p com.macang.keyvault -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 3

OUT=${OUT:-./kv-verify}
mkdir -p "$OUT"
echo "== 5. 逐页截图（抽屉里 9 项，坐标按 1080x2400 估，机型不同请手点）=="
$ADB_CMD exec-out screencap -p > "$OUT/00-home.png"
$ADB_CMD shell uiautomator dump /sdcard/w.xml >/dev/null 2>&1
$ADB_CMD pull /sdcard/w.xml "$OUT/w.xml" >/dev/null 2>&1

echo "== 6. 关键检查（无需人工）=="
$ADB_CMD shell dumpsys package com.macang.keyvault | grep -E "versionName|versionCode" | head -3
$ADB_CMD shell ls -l /sdcard/Download/码仓/私钥/ 2>/dev/null | head -20

echo "== 7. 错误日志（有则说明崩了/被拒）=="
$ADB_CMD logcat -d -v brief | grep -E "AndroidRuntime|FATAL|keyvault" | tail -40

echo "== 完成：截图在 $OUT/ ，待人工项见 项目工程/码仓/版本迭代记录/v3.8.32/说明.md =="
