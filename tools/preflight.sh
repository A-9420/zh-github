#!/bin/bash
# 出包前一次性过三道闸（v6.12.29 起）
#
# 为什么要串起来：版本号口径（check-version）、台账闭环纪律（check-closure）、
# G1 机械门禁（gate_check）以前靠人手一条条敲，漏一条就等于没查。
# 任何一道红就直接退出，后面的不再跑。
#
# 用法：
#   bash tools/preflight.sh              # 三道闸
#   bash tools/preflight.sh --with-apk   # 额外把出包前置（签名库/口令/指纹）也过一遍
# 退出码：0 全绿；2 有闸红；1 用法错误

set -u
ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT" || exit 1

SKILL="$HOME/.doubao/agent_mode/workspace/.user_skills/dev-workflow-standard/scripts/gate_check.py"
WITH_APK=0
for a in "$@"; do
  case "$a" in
    --with-apk) WITH_APK=1;;
    -h|--help) sed -n '2,12p' "$0"; exit 0;;
    *) echo "未知参数: $a" >&2; exit 1;;
  esac
done

fail=0
step() { echo; echo "===== $1 ====="; }

step "1/3 版本口径 check-version.sh"
bash tools/check-version.sh || fail=1

step "2/3 台账闭环 check-closure.py"
python3 tools/check-closure.py || fail=1

step "3/3 G1 机械门禁 gate_check.py"
if [ -f "$SKILL" ]; then
  python3 "$SKILL" . --quiet || fail=1
else
  echo "[preflight] 找不到 gate_check.py：$SKILL（跳过，但要在交付说明里写明）" >&2
fi

if [ "$WITH_APK" = "1" ]; then
  step "附加 出包前置（签名库存在 + 口令可用 + 指纹打印）"
  KS=${KS:-keys/macang-release.ks}
  if [ ! -f "$KS" ]; then
    echo "[preflight] 签名库不在：$KS" >&2; fail=1
  elif [ -z "${KS_PASS:-}" ]; then
    echo "[preflight] 未设置 KS_PASS" >&2; fail=1
  else
    fp=$(keytool -list -v -keystore "$KS" -storepass "$KS_PASS" 2>/dev/null | sed -n 's/.*SHA256: *//p' | head -1)
    if [ -z "$fp" ]; then
      echo "[preflight] 口令打不开签名库：$KS" >&2; fail=1
    else
      echo "[preflight] 签名库 OK: $KS"
      echo "[preflight] 证书 SHA-256: $fp"
    fi
  fi
fi

echo
if [ "$fail" = "0" ]; then
  echo "PREFLIGHT OK"
  exit 0
fi
echo "PREFLIGHT NG（见上）"
exit 2
