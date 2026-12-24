# -*- coding: utf-8 -*-
"""v5.37.0 补丁 C：收紧 B2（只对 for 前置，其余介词交短语表）、
修 trTidy/trZhPunct 顺序（中文标点规则此前被英文逗号挡掉）、补高频短语。
用法：python3 tools/patch-537c.py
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


# 1) B2 收紧：只 for 前置，主句 ≥3 词、≤14 词、不含关系词、不以系动词/助动词结尾
rep(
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
    }""",
    """    /* v5.37 B2（收紧）：只把句尾 for 短语做成定语——「拉取请求已禁用在此仓库」→「此仓库的拉取请求已禁用」。
       其他介词交给短语表，避免把「You are in sudo mode」拆成「在X中，你是」。 */
    m = core.match(/^([\\s\\S]{6,}?)[,\\s]+for\\s+([A-Za-z0-9'\\u2019\\-]+(?:\\s+[A-Za-z0-9'\\u2019\\-]+){0,3})$/i);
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
    "B2 收紧为 for",
)

# 2) trTidy / trZhPunct 顺序：中文标点换完再清理，否则「，和 → ，且」等规则永远不触发
rep(
    """      if (ok) return trZhPunct(trTidy(out.join('，')));
    }
    const one = trOnePiece(core);
    return one ? trZhPunct(one) : '';""",
    """      if (ok) return trTidy(trZhPunct(trTidy(out.join('，'))));
    }
    const one = trOnePiece(core);
    return one ? trTidy(trZhPunct(trTidy(one))) : '';""",
    "trTidy/trZhPunct 顺序",
)

# 3) 高频短语再补一批（固定搭配，避免逐词直译把语序搞乱）
rep(
    """do not hesitate to:尽管|""",
    """do not hesitate to:尽管|by default:默认|in sudo mode:处于超级用户模式|sudo-protected action:受超级用户保护的动作|this hour:本小时|this month:本月|this week:本周|this year:本年|the selected date:所选日期|the access for:访问|access for:访问|to access:访问|has access to:可访问|no access:无访问权限|full access:完全访问|read access:读取权限|write access:写入权限|admin access:管理权限|any time:随时|at any time:随时|the following:以下|the above:以上|as shown below:如下所示|shown below:如下所示|see below:见下文|more details:更多详情|more information:更多信息|necessary permissions:必要权限|required permissions:必需权限|personal tokens:个人令牌|your organization:你的组织|your repository:你的仓库|your account:你的账户|your settings:你的设置|your profile:你的个人资料|your password:你的密码|your email:你的邮箱|the owner of:…的所有者|owned by:归…所有|managed by:由…管理|powered by:由…驱动|built with:使用…构建|made by:由…制作|created by:由…创建|updated by:由…更新|reviewed by:由…审查|approved by:由…批准|requested by:由…请求|assigned to:指派给|linked to:关联到|added to:添加到|removed from:从…移除|moved to:移动到|sent to:发送到|back to top:回到顶部|go to settings:前往设置|open settings:打开设置|learn about:了解|what is:什么是|how to:如何|why is:为什么|where is:在哪里|when to:何时|who can:谁可以|which is:也就是|as of:截至|up to date:最新|out of date:已过期|on behalf of:代表|in spite of:尽管|in terms of:就…而言|in front of:在…前面|in case:以防|in fact:实际上|in general:通常|in practice:实践中|in short:简言之|in total:总共|in common:共同|in progress:进行中|in place:就位|in time:及时|in detail:详细|in return:作为回报|in other words:换句话说|in the meantime:同时|in addition:此外|in the end:最终|not only:不仅|such as:例如|rather than:而不是|as well:也|as long as:只要|as soon as:一…就|as much as:尽可能|as usual:照常|as needed:按需|as expected:符合预期|at least:至少|at most:最多|at first:起初|at last:最后|at once:立即|at times:有时|at present:目前|at the end:在末尾|at the beginning:在开头|at the same time:同时|at a glance:一目了然|by hand:手动|by far:远远|by now:到现在|by then:到那时|
""",
    "高频固定搭配",
)

io.open(HTML, "w", encoding="utf-8").write(src)
print("\n共 %d 处，已写回（%d 字节）" % (n, len(src.encode("utf-8"))))
