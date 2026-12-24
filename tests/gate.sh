#!/usr/bin/env bash
# 工程门禁入口：机械检查 + 人工项提醒
# 用法：bash tests/gate.sh [--quiet]
set -u
cd "$(dirname "$0")/.." || exit 1
GATE="/home/user/.doubao/agent_mode/workspace/.user_skills/dev-workflow-standard/scripts/gate_check.py"

echo "== 机械门禁 =="
python3 "$GATE" . "$@"
g=$?

echo
echo "== 版本一致性 =="
bash tools/check-version.sh
v=$?

echo
echo "== 基线可恢复性演练 =="
bash tools/check-baseline.sh
b=$?

echo
echo "== 人工项（脚本不替代） =="
echo "  [ ] 装包验证：卸载旧版 → 清数据（pm clear com.macang.app）→ 全新安装 → 走关键路径"

[ "$g" = 0 ] && [ "$v" = 0 ] && [ "$b" = 0 ] || exit 1
