#!/usr/bin/env bash
# 码仓 一键全量回归：静态守卫 + 全部 Playwright 用例
# 用法：
#   bash tools/regress.sh                 # 全量，默认串行（JOBS=N 可并发，但多用例写死 8899 会互相抢端口，见技术债 T13）
#   bash tools/regress.sh t59 t60         # 指定用例，串行跑
# 每个用例自起 http.server（自选空闲端口），并发不会互相抢端口。
set -u
cd "$(dirname "$0")/.." || exit 1
export PYTHONUNBUFFERED=1
export BASH_XTRACEFD=  # 输出重定向到文件时保持行缓冲
LOG=/tmp/macang-regress
JOBS=${JOBS:-1}
mkdir -p "$LOG"
rm -f "$LOG"/*.rc 2>/dev/null

echo "===== 1/2 静态守卫 ====="
node tools/guard.js; GUARD=$?

echo
echo "===== 2/2 用例 ====="

# 少数老用例写死了 8899，这里起一个共享只读静态服务兜底（被杀掉会自动重启）
PHPORT=8899
ensure_srv() {
  local i
  for i in 1 2 3 4 5 6 7 8 9 10; do
    lsof -ti:$PHPORT >/dev/null 2>&1 && return 0
    (cd . && exec python3 tools/static-server.py $PHPORT --bind 127.0.0.1 >/dev/null 2>&1) &
    SRV=$!
    sleep 0.6
  done
  echo "  ⚠️  共享静态服务 $PHPORT 起不来" >&2
}
lsof -ti:$PHPORT 2>/dev/null | xargs -r kill -9 2>/dev/null
ensure_srv

CASES=("$@")
if [ ${#CASES[@]} -eq 0 ]; then
  CASES=(t9 t11 t14 t15 t16 t17 t19 t20 t21 t22 t23 t24 t25 t26 t27 t28 t29 t30 t31 t32 t33 t34 t35 t36 t37 t38 t39 t40 t41 t42 t43 t44 t45 t46 t47 t48 t49 t50 t51 t52 t53 t54 t55 t56 t57 t58 t59 t60 t61 t62 t63 t64 t65 t66 t67 t68 t69 t70 t71 t72 t73 t74 t75 t76 t77 t78 t79 t80 t81 t82 t83 t84 t85 t86 t87 t88)
fi

run_one() {   # $1=用例名；结果写 $LOG/<c>.rc，输出写 $LOG/<c>.log
  local c=$1 f=".tmptest/$1.py"
  ensure_srv
  if [ ! -f "$f" ]; then echo 127 > "$LOG/$c.rc"; : > "$LOG/$c.log"; return; fi
  timeout 420 python3 "$f" > "$LOG/$c.log" 2>&1
  echo $? > "$LOG/$c.rc"
}

T0=$(date +%s)
if [ ${#CASES[@]} -eq 1 ]; then
  printf '  → %-6s ' "${CASES[0]}"; run_one "${CASES[0]}"
  [ "$(cat "$LOG/${CASES[0]}.rc" 2>/dev/null)" = "0" ] && echo PASS || echo "FAIL（日志 $LOG/${CASES[0]}.log）"
else
  i=0; PIDS=()
  for c in "${CASES[@]}"; do
    printf '  → %-6s ' "$c"
    run_one "$c" &
    PIDS+=($!)
    i=$((i+1))
    if [ $((i % JOBS)) -eq 0 ]; then wait "${PIDS[@]}"; PIDS=(); ensure_srv; fi
  done
  [ ${#PIDS[@]} -gt 0 ] && wait "${PIDS[@]}"   # 只等用例，不等共享静态服务
  ensure_srv
  echo
fi
T1=$(date +%s)

# 失败项串行重跑一次，排除并发抢资源造成的偶发
PASS=0; FAIL=0; RERUN=""; SUMMARY=""
for c in "${CASES[@]}"; do
  rc=$(cat "$LOG/$c.rc" 2>/dev/null || echo 1)
  if [ "$rc" = "0" ]; then PASS=$((PASS+1)); SUMMARY="$SUMMARY\n  ✅ $c"; continue; fi
  if [ ${#CASES[@]} -gt 1 ]; then
    run_one "$c"
    rc=$(cat "$LOG/$c.rc" 2>/dev/null || echo 1)
    if [ "$rc" = "0" ]; then PASS=$((PASS+1)); RERUN="$RERUN $c"; SUMMARY="$SUMMARY\n  ✅ $c（重跑通过）"; continue; fi
  fi
  FAIL=$((FAIL+1)); SUMMARY="$SUMMARY\n  ❌ $c"
  echo "  FAIL（日志 $LOG/$c.log）"; tail -n 6 "$LOG/$c.log" | sed 's/^/       /'
done

lsof -ti:$PHPORT 2>/dev/null | xargs -r kill -9 2>/dev/null
kill $SRV 2>/dev/null

echo
echo "===== 汇总（$((T1-T0)) 秒 · ${JOBS} 路并发）====="
echo -e "$SUMMARY"
[ -n "$RERUN" ] && echo -e "\n重跑才通过的：$RERUN"
echo
echo "静态守卫：$([ $GUARD -eq 0 ] && echo 通过 || echo 有问题) · 用例：$PASS 通过 / $FAIL 失败"
[ $FAIL -eq 0 ] && [ $GUARD -eq 0 ] && echo "🎉 全部通过" || echo "⚠️ 有失败项，日志在 $LOG"
exit $((FAIL + GUARD))
