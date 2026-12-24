#!/usr/bin/env bash
# 码仓 一键发版：构建 → 校验 → 打包 → GitHub Release（附安装包）
#
# 用法：
#   bash tools/release.sh 5.38.0                 # 全流程（有 GH_TOKEN 时自动建 Release 并传附件）
#   bash tools/release.sh 5.38.0 --no-release    # 只到「打包完成」，不碰 GitHub
#   bash tools/release.sh 5.38.0 --draft         # 建草稿 Release（不公开，人工确认后再发布）
#   bash tools/release.sh 5.38.0 --skip-build    # 复用 dist/<ver>/ 里已构建的 APK
#
# 前提：
#   1) 主程序 zh-github.html 的 APP_VER、AndroidManifest versionName/versionCode 已改好
#   2) docs/<ver>-说明.md 已写（作为 Release 正文）
#   3) 若要自动发 Release：环境变量 GH_TOKEN（或 GITHUB_TOKEN）为有效 PAT，classic 勾 repo 即可
#
# 产物：dist/<ver>/ 下 apk / pc.zip / src.zip / docs.zip / release.json
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1

VER="${1:-}"
[ -n "$VER" ] || { echo "用法: bash tools/release.sh <版本号> [--no-release] [--draft] [--skip-build]"; exit 2; }
shift || true
NO_RELEASE=0; DRAFT=""; SKIP_BUILD=0
for a in "$@"; do
  case "$a" in
    --no-release) NO_RELEASE=1;;
    --draft) DRAFT="--draft";;
    --skip-build) SKIP_BUILD=1;;
    *) echo "未知参数: $a" >&2; exit 2;;
  esac
done

OUT="dist/$VER"; APK="$OUT/码仓-v$VER.apk"
PC="$OUT/码仓-电脑版-v$VER.zip"; SRC="$OUT/码仓-v$VER-src.zip"; DOCS="$OUT/码仓-v$VER-docs.zip"
fail() { echo "❌ $*" >&2; exit 1; }

echo "===== 0/6 前置检查 ====="
bash tools/check-version.sh || fail "版本一致性不通过，先统一版本号"
mkdir -p "$OUT"

if [ "$SKIP_BUILD" = "1" ] && [ -f "$APK" ]; then
  echo "  复用已有 APK：$APK"
else
  echo
  echo "===== 1/6 构建 APK ====="
  # shellcheck disable=SC1091
  source /home/user/.local/opt/apk-toolchain/env.sh || fail "工具链 env.sh 不可用"
  bash /home/user/.doubao/agent_mode/workspace/.user_skills/apk-build-script/scripts/build-apk.sh \
    android-app -o "$APK" --min-api 24 --target 34 || fail "构建失败"
fi
[ -f "$APK" ] || fail "APK 不存在：$APK"

echo
echo "===== 2/6 校验 APK ====="
TC="/home/user/.local/opt/apk-toolchain"
SIGNER_SHA="961ac9d934239f9f37e7d1e995287f35897bb2eec80c69db42d0ba382441262c"
GOT_SHA=$("$TC/build-tools/apksigner" verify --print-certs "$APK" 2>/dev/null \
  | grep -i "certificate SHA-256" | head -1 | awk '{print $NF}')
[ "$GOT_SHA" = "$SIGNER_SHA" ] || fail "签名不符：$GOT_SHA"
CODE=$(python3 - "$APK" <<'PY'
import sys, zipfile, re
z = zipfile.ZipFile(sys.argv[1])
m = z.read("AndroidManifest.xml")
# 二进制清单里 versionCode/versionName 为 UTF-16 明文，取最后一次出现
t = m.decode("utf-16-le", "ignore")
codes = re.findall(r"5\.\d+\.\d+", t)
print(codes[-1] if codes else "?")
PY
)
echo "  签名：${GOT_SHA:0:16}… ✓（与固定证书一致）"
echo "  包内版本：$CODE"
[ "$CODE" = "$VER" ] || fail "包内版本 $CODE ≠ 目标 $VER"
TMPD=$(mktemp -d); trap 'rm -rf "$TMPD"' EXIT
unzip -qo "$APK" -d "$TMPD"
cmp -s "$TMPD/assets/index.html" zh-github.html || fail "包内 assets/index.html 与源码不一致"
if [ -f android-app/assets/trdict.js ]; then
  cmp -s "$TMPD/assets/trdict.js" android-app/assets/trdict.js || fail "包内 trdict.js 与源码不一致"
fi
python3 tools/make-trdict.py --check >/dev/null || fail "词库与主程序不一致（跑 python3 tools/make-trdict.py）"
echo "  包内 assets：index.html / trdict.js 与源码逐字节一致 ✓"
echo "  词库：--check 一致 ✓"

echo
echo "===== 3/6 打包电脑版 / 源码 / 文档 ====="
EXCL=(--exclude='*.DS_Store' --exclude='*.bak' --exclude='*.idsig' --exclude='*.apk' --exclude='*.zip'
      --exclude='*/build/*' --exclude='./android-app/assets/index.html' --exclude='./screens/*'
      --exclude='*__pycache__*' --exclude='./dist/*' --exclude='./archive/*' --exclude='./backups/*')
rm -f "$PC" "$SRC" "$DOCS"
( cd . && zip -qr "$OLDPWD/$PC" pc "${EXCL[@]}" ) || fail "电脑版打包失败"
zip -qr "$SRC" zh-github.html android-app pc tools docs update.json version.json manifest.json \
  AGENTS.md CHANGELOG.md LICENSE package.json package-lock.json tests "${EXCL[@]}" || fail "源码打包失败"
zip -qr "$DOCS" docs "${EXCL[@]}" || fail "文档打包失败"
for f in "$PC" "$SRC" "$DOCS"; do printf "  %s %s B\n" "$(basename "$f")" "$(stat -c%s "$f")"; done

echo
echo "===== 4/6 写 release.json（size/sha256 全量事实） ====="
VER="$VER" APK="$APK" PC="$PC" SRC="$SRC" DOCS="$DOCS" python3 - <<'PY'
import hashlib, json, os, io
def fact(p):
    b = open(p, "rb").read()
    return {"name": os.path.basename(p), "size": len(b), "sha256": hashlib.sha256(b).hexdigest()}
tags = ["VERSION", "APK", "PC", "SRC", "DOCS"]
env = os.environ
rec = {"version": env["VER"], "builtAt": __import__("datetime").datetime.now().astimezone().isoformat(timespec="seconds"),
       "files": {k.lower(): fact(env[k]) if os.path.exists(env[k]) else None for k in tags if k != "VERSION"}}
out = "dist/%s/release.json" % env["VER"]
io.open(out, "w", encoding="utf-8").write(json.dumps(rec, ensure_ascii=False, indent=1) + "\n")
for k, v in rec["files"].items():
    if v: print("  %-6s %-34s %8d B  %s" % (k, v["name"], v["size"], v["sha256"][:16] + "…"))
print("  →", out)
PY

echo
echo "===== 5/6 GitHub Release（安装包自动上传） ====="
TOKEN="${GH_TOKEN:-${GITHUB_TOKEN:-}}"
if [ "$NO_RELEASE" = "1" ]; then
  echo "  已按 --no-release 跳过（产物就绪，可手动上传或用现成 Release 页面拖拽）"
elif [ -z "$TOKEN" ]; then
  echo "  ⚠️ 未检测到有效 GH_TOKEN / GITHUB_TOKEN —— 只能手工上传："
  echo "     GitHub → Releases → Draft a new release → 选 tag v$VER → 拖 $APK 等 4 个文件 → Publish"
  echo "     给一个 classic PAT（勾 repo）后重跑本脚本即可全自动。"
else
  export GH_TOKEN="$TOKEN"
  if ! gh api user -q .login >/dev/null 2>&1; then
    echo "  ⚠️ token 无效或过期，跳过自动发版（同上，改走手动拖拽）"
  else
    NOTES="docs/$VER-说明.md"
    [ -f "$NOTES" ] || NOTES="CHANGELOG.md"
    TAG="v$VER"
    if gh release view "$TAG" -R A-9420/zh-github >/dev/null 2>&1; then
      echo "  Release $TAG 已存在 → 覆盖上传附件"
      gh release upload "$TAG" "$APK" "$PC" "$SRC" "$DOCS" -R A-9420/zh-github --clobber || fail "附件上传失败"
    else
      gh release create "$TAG" "$APK" "$PC" "$SRC" "$DOCS" -R A-9420/zh-github \
        --title "码仓 $TAG" --notes-file "$NOTES" $DRAFT || fail "Release 创建失败"
    fi
    URL=$(gh release view "$TAG" -R A-9420/zh-github --json url -q .url)
    echo "  ✓ Release: $URL"
  fi
fi

echo
echo "===== 6/6 下一步（本脚本不代做，避免半自动事实） ====="
echo "  · CDN 直链：把 dist/$VER/*.apk / *.zip 上传取直链，回填 update.json、manifest.json"
echo "  · 蓝奏云：新建 v$VER 目录（旧目录无法删除/覆盖）→ 上传 4 件 → 取外链密码 → 回填"
echo "  · 在线版：发布并轮询到 finished"
echo "  · 真机：卸载旧版 → pm clear com.macang.app → 全新安装 → 走关键路径"
echo
echo "✅ 打包与校验完成：$OUT"
