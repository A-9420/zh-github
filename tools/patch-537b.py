# -*- coding: utf-8 -*-
"""v5.37.0 补丁 B：句尾介词短语前置（for/in/on/about…）+ 句式短语补强。
用法：python3 tools/patch-537b.py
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


# 1) 句尾介词短语前置
rep(
    """    /* C. 句尾原因/目的从句：..., because ... / ..., so that ... */""",
    """    /* v5.37 B2：句尾 for/in/on/about 短语提到句首——「拉取请求已禁用在此仓库」→「此仓库的拉取请求已禁用」 */
    m = core.match(/^([\\s\\S]{6,}?)[,\\s]+(for|in|on|to|with|from|by|about|regarding)\\s+([A-Za-z0-9'\\u2019\\-]+(?:\\s+[A-Za-z0-9'\\u2019\\-]+){0,6})$/i);
    if (m && m[1].trim().split(/\\s+/).length <= 14) {
      const pz = m[2].toLowerCase();
      const main = trWordsCore(m[1].trim()), tail = trWordsCore(m[3].trim());
      if (trOkPart(main) && trOkPart(tail)) {
        if (pz === 'for') return tail.zh + '的' + main.zh;    // for this repository → 此仓库的…
        const G = { in: ['在', '中'], on: ['在', '上'], to: ['对', ''], with: ['用', ''],
                    from: ['从', ''], by: ['由', ''], about: ['关于', ''], regarding: ['关于', ''] };
        const g = G[pz] || ['在', ''];
        return g[0] + tail.zh + g[1] + '，' + main.zh;
      }
    }
    /* C. 句尾原因/目的从句：..., because ... / ..., so that ... */""",
    "B2 介词短语前置",
)

# 2) 句式短语补强（写在短语表尾部之前，靠长度排序自动优先）
rep(
    """per hour:每小时|""",
    """per hour:每小时|you are in:你处于|you are not:你不是|you are:你是|you'll only be asked to:系统只会要求你|will only be asked to:系统只会要求你|only be asked to:只会要求你|re-authenticate:重新验证身份|authenticate:验证身份|asked to:要求你|is required to:需要|are required to:需要|is not allowed to:不允许|are not allowed to:不允许|is unable to:无法|are unable to:无法|you'll be able to:你将能够|you will be able to:你将能够|be able to:能够|you should:你应|you may:你可以|you can also:你也可以|you need to:你需要|please note:请注意|note that:请注意|keep in mind:请留意|make sure:确保|be sure to:务必|feel free to:可以随时|do not hesitate to:尽管|
""",
    "句式短语补强",
)

io.open(HTML, "w", encoding="utf-8").write(src)
print("\n共 %d 处，已写回（%d 字节）" % (n, len(src.encode("utf-8"))))
