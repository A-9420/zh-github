#!/usr/bin/env bash
# 码仓 基线可恢复性演练：把 backups/<版本>-baseline 还原到临时目录，
# 逐文件比对 baseline.json 里的 sha256，确认「真能回退」而不是只存了一份文件。
# 用法：bash tools/check-baseline.sh [基线目录名，默认 v5.37.0-baseline]
set -u
cd "$(dirname "$0")/.." || exit 1
B=${1:-v5.37.0-baseline}
SRC="backups/$B"
[ -d "$SRC" ] || { echo "❌ 找不到基线目录 $SRC"; exit 1; }
[ -f "$SRC/baseline.json" ] || { echo "❌ 基线缺 baseline.json"; exit 1; }

TMP=$(mktemp -d /tmp/macang-baseline-XXXXXX)
trap 'rm -rf "$TMP"' EXIT
mkdir -p "$TMP/android-app/assets"
cp "$SRC/zh-github.html" "$TMP/" 2>/dev/null
cp "$SRC"/assets/*.js "$TMP/android-app/assets/" 2>/dev/null
cp "$SRC/AndroidManifest.xml" "$TMP/" 2>/dev/null

BASE="$SRC" ROOT="$TMP" python3 - <<'PY'
import json, hashlib, io, os
base = os.environ["BASE"]; root = os.environ["ROOT"]
spec = json.load(io.open(os.path.join(base, "baseline.json"), encoding="utf-8"))
files = spec.get("files", {})
DEST = {"zh-github.html": "zh-github.html",
        "assets/trdict.js": "android-app/assets/trdict.js",
        "assets/trpage.js": "android-app/assets/trpage.js",
        "AndroidManifest.xml": "AndroidManifest.xml"}
bad = 0
for k, want in files.items():
    rel = DEST.get(k, k)
    p = os.path.join(root, rel)
    if not os.path.exists(p):
        print("MISSING ", k); bad += 1; continue
    got = hashlib.sha256(open(p, "rb").read()).hexdigest()
    if got == want:
        print("OK       ", k, got[:16])
    else:
        print("MISMATCH ", k, got[:16], "!=", want[:16]); bad += 1
print("版本：%s / code %s" % (spec.get("version", "?"), spec.get("versionCode", "?")))
print("恢复演练：%s（%d/%d 文件 sha256 一致）" % ("通过" if not bad else "不通过", len(files) - bad, len(files)))
raise SystemExit(1 if bad else 0)
PY
RC=$?
echo
echo "回退命令（如需真回退，逐条执行）："
echo "  cp backups/$B/zh-github.html . && cp backups/$B/assets/*.js android-app/assets/ \\"
echo "    && cp zh-github.html android-app/assets/index.html && cp zh-github.html pc/码仓-电脑版.html"
exit $RC
