#!/usr/bin/env bash
# 版本一致性校验：APP_VER / AndroidManifest / version.json / manifest.json / dist 内 APK
# 用法：bash tools/check-version.sh
set -u
cd "$(dirname "$0")/.." || exit 1

fail=0
say() { printf '  %-28s %s\n' "$1" "$2"; }

# 1. 主程序 APP_VER
APP_VER=$(grep -o "const APP_VER = '[^']*'" zh-github.html | head -1 | sed "s/.*'\(.*\)'/\1/")
say "APP_VER" "${APP_VER:-缺失}"
[ -n "${APP_VER:-}" ] || fail=1

# 2. AndroidManifest
MVER=$(grep -o 'android:versionName="[^"]*"' android-app/AndroidManifest.xml | head -1 | sed 's/.*="\(.*\)"/\1/')
MCODE=$(grep -o 'android:versionCode="[0-9]*"' android-app/AndroidManifest.xml | head -1 | sed 's/.*="\([0-9]*\)"/\1/')
say "AndroidManifest" "name=$MVER code=$MCODE"

# 3. version.json / manifest.json
JV=$(python3 -c "import json;print(json.load(open('version.json'))['version'])" 2>/dev/null)
JC=$(python3 -c "import json;print(json.load(open('version.json'))['code'])" 2>/dev/null)
MV=$(python3 -c "import json;d=json.load(open('manifest.json'));print(str(d['version']).lstrip('v'))" 2>/dev/null)
MC=$(python3 -c "import json;print(json.load(open('manifest.json'))['versionCode'])" 2>/dev/null)
say "version.json" "$JV / $JC"
say "manifest.json" "$MV / $MC"

# 4. dist 内最新 APK（存在才校验）
APK=$(ls -1t dist/*/*.apk 2>/dev/null | head -1)
if [ -n "$APK" ]; then
  AAPT=${AAPT2:-aapt2}
  AV=$("$AAPT" dump badging "$APK" 2>/dev/null | head -1 | sed -n "s/.*versionCode='\([0-9]*\)'.*versionName='\([^']*\)'.*/\1 \2/p")
  say "dist APK" "$AV  ($(basename "$APK"))"
  [ "${AV%% *}" = "$MCODE" ] || { echo "  ✗ dist APK versionCode 与 Manifest 不一致"; fail=1; }
  [ "${AV##* }" = "$MVER" ]  || { echo "  ✗ dist APK versionName 与 Manifest 不一致"; fail=1; }
else
  say "dist APK" "无（跳过）"
fi

# 5. 一致性
[ "$APP_VER" = "$MVER" ] || { echo "  ✗ APP_VER($APP_VER) ≠ Manifest($MVER)"; fail=1; }
[ "$APP_VER" = "$JV" ]   || { echo "  ✗ APP_VER($APP_VER) ≠ version.json($JV)"; fail=1; }
[ "$MCODE" = "$JC" ]     || { echo "  ✗ versionCode($MCODE) ≠ version.json code($JC)"; fail=1; }
[ "$JV" = "$MV" ]        || { echo "  ✗ version.json($JV) ≠ manifest.json($MV)"; fail=1; }
[ "$JC" = "$MC" ]        || { echo "  ✗ version.json code($JC) ≠ manifest.json code($MC)"; fail=1; }

# 6. 副本同步
cmp -s zh-github.html android-app/assets/index.html || { echo "  ✗ android-app/assets/index.html 与主程序不一致"; fail=1; }
cmp -s zh-github.html pc/码仓-电脑版.html            || { echo "  ✗ pc/码仓-电脑版.html 与主程序不一致"; fail=1; }

if [ "$fail" = 0 ]; then echo "版本一致性：通过（$APP_VER / code $MCODE）"; else echo "版本一致性：不通过"; fi
exit "$fail"
