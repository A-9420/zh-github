#!/usr/bin/env bash
# 版本一致性校验（双线口径，v6.11.1 起）
#   主线 = 原生 APK（com.macang.app）：android-native/AndroidManifest ↔ version.json ↔ manifest.json ↔ manifest.pkg.json ↔ dist/<ver>/*.apk ↔ release-index.json
#   归档线 = H5/WebView 壳（历史 5.40.x）：zh-github.html APP_VER ↔ android-app/AndroidManifest ↔ 三端 html 逐字节一致
# 用法：bash tools/check-version.sh
set -u
cd "$(dirname "$0")/.." || exit 1

fail=0
say() { printf '  %-30s %s\n' "$1" "$2"; }
bad() { echo "  ✗ $1"; fail=1; }

echo "── 主线：原生 APK（com.macang.app）"
NVER=$(grep -o 'android:versionName="[^"]*"' android-native/AndroidManifest.xml | head -1 | sed 's/.*="\(.*\)"/\1/')
NCODE=$(grep -o 'android:versionCode="[0-9]*"' android-native/AndroidManifest.xml | head -1 | sed 's/.*="\([0-9]*\)"/\1/')
say "android-native/AndroidManifest" "name=${NVER:-缺失} code=${NCODE:-缺失}"
[ -n "${NVER:-}" ] && [ -n "${NCODE:-}" ] || bad "原生 AndroidManifest 读不到版本号"

JV=$(python3 -c "import json;print(json.load(open('version.json'))['version'])" 2>/dev/null)
JC=$(python3 -c "import json;print(json.load(open('version.json'))['code'])" 2>/dev/null)
JN=$(python3 -c "import json;print(json.load(open('version.json'))['apk_name'])" 2>/dev/null)
JS=$(python3 -c "import json;print(json.load(open('version.json'))['sha256'])" 2>/dev/null)
JZ=$(python3 -c "import json;print(json.load(open('version.json'))['size'])" 2>/dev/null)
say "version.json" "$JV / $JC / $JN"

MV=$(python3 -c "import json;print(str(json.load(open('manifest.json'))['version']).lstrip('v'))" 2>/dev/null)
MC=$(python3 -c "import json;print(json.load(open('manifest.json'))['versionCode'])" 2>/dev/null)
MN=$(python3 -c "import json;d=json.load(open('manifest.json'));print(d['apk']['name'])" 2>/dev/null)
MS=$(python3 -c "import json;d=json.load(open('manifest.json'));print(d['apk']['sha256'])" 2>/dev/null)
say "manifest.json" "$MV / $MC / $MN"

PV=$(python3 -c "import json;print(json.load(open('manifest.pkg.json'))['version'])" 2>/dev/null)
PC=$(python3 -c "import json;print(json.load(open('manifest.pkg.json'))['code'])" 2>/dev/null)
say "manifest.pkg.json" "$PV / $PC"

[ "$NVER" = "$JV" ] || bad "原生 Manifest($NVER) ≠ version.json($JV)"
[ "$NCODE" = "$JC" ] || bad "原生 versionCode($NCODE) ≠ version.json code($JC)"
[ "$NVER" = "$MV" ] || bad "version.json($JV) ≠ manifest.json($MV)"
[ "$JC" = "$MC" ] || bad "version.json code($JC) ≠ manifest.json($MC)"
[ "$NVER" = "$PV" ] || bad "version.json($JV) ≠ manifest.pkg.json($PV)"
[ "$JC" = "$PC" ] || bad "version.json code($JC) ≠ manifest.pkg.json($PC)"
[ "$JN" = "$MN" ] || bad "version.json apk_name($JN) ≠ manifest.json apk.name($MN)"
[ "$JS" = "$MS" ] || bad "version.json sha256 ≠ manifest.json apk.sha256"

# 主线产物：dist/<ver>/ 下的 APK 必须与清单同 code/name/sha/size
APK="dist/${NVER}/${JN}"
[ -f "$APK" ] || APK=$(ls -1t "dist/${NVER}"/*.apk 2>/dev/null | head -1)
if [ -n "${APK:-}" ] && [ -f "$APK" ]; then
  AAPT=${AAPT2:-/home/user/.local/opt/apk-toolchain/aapt2}
  [ -x "$AAPT" ] || AAPT=$(command -v aapt2 || command -v aapt)
  AV=$("$AAPT" dump badging "$APK" 2>/dev/null | head -1 | sed -n "s/.*versionCode='\([0-9]*\)'.*versionName='\([^']*\)'.*/\1 \2/p")
  REAL=$(sha256sum "$APK" | awk '{print $1}')
  RSZ=$(stat -f%z "$APK" 2>/dev/null || stat -c%s "$APK")
  say "dist 产物" "$AV  $(basename "$APK")  ${RSZ} B"
  [ "${AV%% *}" = "$NCODE" ] || bad "dist APK versionCode(${AV%% *}) ≠ 原生 Manifest($NCODE)"
  [ "${AV##* }" = "$NVER" ] || bad "dist APK versionName(${AV##* }) ≠ 原生 Manifest($NVER)"
  [ "$REAL" = "$JS" ] || bad "dist APK 实测 sha256(${REAL:0:16}…) ≠ version.json(${JS:0:16}…)"
  [ "$RSZ" = "$JZ" ] || bad "dist APK 字节数($RSZ) ≠ version.json size($JZ)"
else
  bad "dist/${NVER}/ 下找不到主线 APK（期望 $JN）"
fi

# release-index 最新一条必须与清单一致
RI=$(python3 - <<'PY' 2>/dev/null
import json
d=json.load(open('release-index.json'))
it=d.get('items') or []
print((it[0].get('tag','')+' '+str(it[0].get('sha256',''))[:16]) if it else '')
PY
)
say "release-index 最新" "${RI:-缺失}"
[ "${RI%% *}" = "v$NVER" ] || bad "release-index 最新 tag(${RI%% *}) ≠ v$NVER"

echo "── 归档线：H5/WebView 壳（历史）"
APP_VER=$(grep -o "const APP_VER = '[^']*'" zh-github.html | head -1 | sed "s/.*'\(.*\)'/\1/")
MVER=$(grep -o 'android:versionName="[^"]*"' android-app/AndroidManifest.xml | head -1 | sed 's/.*="\(.*\)"/\1/')
MCODE=$(grep -o 'android:versionCode="[0-9]*"' android-app/AndroidManifest.xml | head -1 | sed 's/.*="\([0-9]*\)"/\1/')
say "zh-github.html APP_VER" "${APP_VER:-缺失}"
say "android-app/AndroidManifest" "name=${MVER:-缺失} code=${MCODE:-缺失}"
[ -n "${APP_VER:-}" ] || bad "APP_VER 缺失"
[ "$APP_VER" = "$MVER" ] || bad "APP_VER($APP_VER) ≠ 壳 Manifest($MVER)"
cmp -s zh-github.html android-app/assets/index.html || bad "android-app/assets/index.html 与主程序不一致"
[ -f "pc/码仓-电脑版.html" ] && { cmp -s zh-github.html "pc/码仓-电脑版.html" || bad "pc/码仓-电脑版.html 与主程序不一致"; }

if [ "$fail" = 0 ]; then
  echo "版本一致性：通过（主线 原生 $NVER / code $NCODE；归档线 H5 $APP_VER / code $MCODE）"
else
  echo "版本一致性：不通过"
fi
exit "$fail"
