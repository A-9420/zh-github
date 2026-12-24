# -*- coding: utf-8 -*-
"""v5.37.0 补丁 D：撇号归一、短语先于被动归并、B2 放宽（含系动词主句 + by 分支）、
去掉与「you are in」抢位的短语。用法：python3 tools/patch-537d.py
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


# 1) 撇号归一 + 短语优先于被动归并（否则 is not allowed 先被拆成「未允许」，短语失效）
rep(
    """    let s = String(src).replace(/`[^`]*`|@[A-Za-z0-9][A-Za-z0-9-]{0,38}/g, m => { keep.push(m); return '\\u0001' + (keep.length - 1) + '\\u0002'; });
    s = trBePassive(s);                  // A1：被动结构先归并，后面逐词才顺
    const pc = { n: 0 };
    s = trPhrase(s, pc);                 // 先整段短语直译，再逐词兜底""",
    """    let s = String(src).replace(/`[^`]*`|@[A-Za-z0-9][A-Za-z0-9-]{0,38}/g, m => { keep.push(m); return '\\u0001' + (keep.length - 1) + '\\u0002'; });
    s = s.replace(/[\\u2018\\u2019]/g, "'");   // v5.37：弯撇号归一，否则 you'll / don't 类短语永不命中
    const pc = { n: 0 };
    s = trPhrase(s, pc);                 // 短语优先：固定搭配先定死，避免被被动规则拆散
    s = trBePassive(s);                  // A1：剩下没被短语覆盖的被动结构再归并""",
    "撇号归一 + 短语优先",
)

# 2) B2 放宽：允许主句含系动词（trBePassive 已把「is enabled」变成「已启用」），补 by 分支
rep(
    """    m = core.match(/^([\\s\\S]{6,}?)[,\\s]+for\\s+([A-Za-z0-9'\\u2019\\-]+(?:\\s+[A-Za-z0-9'\\u2019\\-]+){0,3})$/i);
    if (m) {
      const mw = m[1].trim().split(/\\s+/);
      const okMain = mw.length >= 3 && mw.length <= 14
        && !/\\b(that|which|who|whom|whose|is|are|was|were|am|be|been|being|do|does|did|don't|doesn't|didn't|not)\\b/i.test(m[1])
        && !/\\b(is|are|was|were|am|be|been|being)$/i.test(m[1].trim());
      if (okMain) {
        const main = trWordsCore(m[1].trim()), tail = trWordsCore(m[2].trim());
        if (trOkPart(main) && trOkPart(tail)) return tail.zh + '的' + main.zh;
      }
    }""",
    """    m = core.match(/^([\\s\\S]{6,}?)[,\\s]+(for|by)\\s+([A-Za-z0-9'\\u2019\\-]+(?:\\s+[A-Za-z0-9'\\u2019\\-]+){0,3})$/i);
    if (m) {
      const pz = m[2].toLowerCase();
      const mw = m[1].trim().split(/\\s+/);
      const okMain = mw.length >= 3 && mw.length <= 14
        && !/\\b(that|which|who|whom|whose)\\b/i.test(m[1])
        && !/\\b(is|are|was|were|am|be|been|being|do|does|did|don't|doesn't|didn't)$/i.test(m[1].trim());
      if (okMain) {
        const main = trWordsCore(m[1].trim()), tail = trWordsCore(m[3].trim());
        if (trOkPart(main) && trOkPart(tail)) {
          if (pz === 'for') return tail.zh + '的' + main.zh;   // X is enabled for this repository → 此仓库的X已启用
          return '由' + tail.zh + '，' + main.zh;               // was triggered by a push event → 由推送事件，工作流已触发
        }
      }
    }""",
    "B2 放宽 + by",
)

# 3) 去掉与「you are in」抢位的短语；you have 改「你有」
rep("in sudo mode:处于超级用户模式|", "", "删 in sudo mode 短语")
rep("you have:你已经|", "you have:你有|", "you have 改你有")

# 4) 重排入口也做撇号归一（trReorder 直接吃原串）
rep(
    """  function trReorder(core) {
    const p = (core.match(/[.!?;:]+$/) || [''])[0];""",
    """  function trReorder(core) {
    core = String(core).replace(/[\\u2018\\u2019]/g, "'");
    const p = (core.match(/[.!?;:]+$/) || [''])[0];""",
    "重排撇号归一",
)

io.open(HTML, "w", encoding="utf-8").write(src)
print("\n共 %d 处，已写回（%d 字节）" % (n, len(src.encode("utf-8"))))
