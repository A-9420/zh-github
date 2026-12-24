#!/usr/bin/env bash
# 冒烟回归入口：包装 tools/regress.sh，给 tests/ 一个稳定入口
# 用法：
#   bash tests/smoke.sh              # 全量（76 例）
#   bash tests/smoke.sh t83 t84      # 只跑指定用例
# 结果：/tmp/macang-regress/tNN.rc（0 = 通过）+ tNN.log
set -u
cd "$(dirname "$0")/.." || exit 1

echo "== 版本一致性 =="
bash tools/check-version.sh || exit 1

echo
echo "== 静态守卫 + 用例回归 =="
stdbuf -oL -eL bash tools/regress.sh "$@"
rc=$?

echo
if [ "$rc" = 0 ]; then echo "冒烟：通过"; else echo "冒烟：不通过（看 /tmp/macang-regress/*.log）"; fi
exit "$rc"
