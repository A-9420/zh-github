# -*- coding: utf-8 -*-
"""v5.37.0 补丁 E：代码判定收紧（URL/@/owner-repo 不再一票否决整句）、
B2 要求 tail ≥2 词（避免把 by default 这类固定短语拆开）、补词条。
用法：python3 tools/patch-537e.py
"""
import io
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HTML = os.path.join(ROOT, "zh-github.html")
src = io.open(HTML, encoding="utf-8").read()
n = 0


def rep(old, new, tag):
    global src, n
    if src.count(old) != 1:
        raise SystemExit("✗ 命中 %d 次：%s" % (src.count(old), tag))
    src = src.replace(old, new, 1)
    n += 1
    print("✓ %s" % tag)


# 1) 代码判定：只有「整串就是」URL / @handle / owner-repo 才判为代码
rep(
    """  function trLooksLikeCode(t) {
    if (/ :\\/\\/|:\\/\\/|@/.test(t)) return true;""",
    """  function trLooksLikeCode(t) {
    /* v5.37 C3：只有整串才是 URL / @用户名 / owner/repo 才判代码，句中出现的交给占位保护 */
    if (/^(?:[a-z]+:\\/\\/|@)\\S*$/i.test(t)) return true;
    if (/^[A-Za-z0-9._-]{2,}\\/[A-Za-z0-9._-]{2,}$/.test(t)) return true;""",
    "代码判定收紧(上)",
)

rep(
    """    /* owner/repo 形态（分组标题、面包屑、链接文案）：仓库名与人名绝不翻译 */
    /* 出现 word/word 形态（仓库名、分支、路径、TCP/IP）：整段保留原文，译了反而认不出 */
    if (/[A-Za-z0-9._-]{2,}\\/[A-Za-z0-9._-]{2,}/.test(t)) return true;
    return false;
  }""",
    """    return false;
  }""",
    "代码判定收紧(下)",
)

# 2) 逐词阶段保护 URL 本体（保留原样，句子其余照译）
rep(
    """    let s = String(src).replace(/`[^`]*`|@[A-Za-z0-9][A-Za-z0-9-]{0,38}/g, m => { keep.push(m); return '\\u0001' + (keep.length - 1) + '\\u0002'; });""",
    """    let s = String(src).replace(/`[^`]*`|@[A-Za-z0-9][A-Za-z0-9-]{0,38}|https?:\\/\\/\\S+|[A-Za-z0-9._-]{2,}\\/[A-Za-z0-9._-]{2,}/g, m => { keep.push(m); return '\\u0001' + (keep.length - 1) + '\\u0002'; });""",
    "URL/仓库名占位保护",
)

# 3) B2：tail 至少 2 词，否则会把 by default 这类固定搭配拆坏
rep(
    """    m = core.match(/^([\\s\\S]{6,}?)[,\\s]+(for|by)\\s+([A-Za-z0-9'\\u2019\\-]+(?:\\s+[A-Za-z0-9'\\u2019\\-]+){0,3})$/i);
    if (m) {
      const pz = m[2].toLowerCase();""",
    """    m = core.match(/^([\\s\\S]{6,}?)[,\\s]+(for|by)\\s+([A-Za-z0-9'\\u2019\\-]+(?:\\s+[A-Za-z0-9'\\u2019\\-]+){1,3})$/i);
    if (m) {
      const pz = m[2].toLowerCase();""",
    "B2 tail≥2词",
)

# 4) 补词条
rep("|first:第一|", "|first:首先|", "first→首先")
rep(
    """|two factor:双因素|""",
    """|two factor:双因素|two-factor authentication:两步验证|two-factor:两步验证|read-write:读写|for details:查看详情|see details:查看详情|more details:更多详情|""",
    "补复合词/短语",
)

io.open(HTML, "w", encoding="utf-8").write(src)
print("\n共 %d 处，已写回（%d 字节）" % (n, len(src.encode("utf-8"))))
