# -*- coding: utf-8 -*-
"""把 .tmpdata 下的补充词表合并进 zh-github.html 的 TR_LEX_RAW / TR_PHRASE_RAW。
规则：
- 现有词条优先（不覆盖），OVERRIDE 表里点名的除外；
- 新词去重、剔除非单词形态的连写脏数据；
- 短语按长度降序写回，与运行期排序一致；
用法：python3 tools/expand-lex.py [--dry]
"""
import glob
import io
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HTML = os.path.join(ROOT, "zh-github.html")
DATA = os.path.join(ROOT, ".tmpdata")

OVERRIDE = {
    "read": "读取",
    "note": "备注",
    "owner": "所有者",
    "account": "账户",
    "accounts": "账户",
    "profile": "个人资料",
    "email": "邮箱",
    "credential": "凭据",
    "credentials": "凭据",
    "scope": "范围",
    "scopes": "范围",
    "plan": "套餐",
    "plans": "套餐",
    "usage": "用量",
    "limit": "上限",
    "limits": "上限",
    "features": "功能",
    "legacy": "旧版",
    "topic": "话题",
    "topics": "话题",
    "readme": "自述文件",
    "activity": "动态",
    "snippet": "代码片段",
    "snippets": "代码片段",
    "issues": "议题",
    "assignee": "受理人",
    "assignees": "受理人",
    "reaction": "表情回应",
    "reactions": "表情回应",
    "unsubscribe": "退订",
    "stars": "星标",
    "starred": "已加星标",
    "forks": "复刻",
    "payment": "付款",
    "payments": "付款",
    "enterprise": "企业",
    "general": "常规",
    "trending": "趋势",
    "funding": "资助",
    "wiki": "维基",
}

# 明确是连写脏数据、不会作为单词命中，剔除
DROP = set("""finegrained couldnot failedto unableto notfound notallowed notsupported
notavailable alreadyexists ratelimited toolarge toomany showmore showless loadmore
viewall seeall nextpage prevpage reconnecting tryagain oops sorry mandatory
generalavailability earlyaccess releasecandidate featureflag optin optout
perseat includedminutes rate limiting badpractice simi larto youmaylike getstarted
learnmore readmore viewdocs seedocs reportbug requestfeature statuspage opensource
freesoftware adminorg adminpublickey deleterepo readuser repohook writeorg
writepackages writepublickey writerepo branchprotection pushrules iplist
blocklist allowlist dismissals depotcodes archivedby""".split())


def grab(src, name):
    m = re.search(r'const %s = "([^"]*)"' % name, src)
    if not m:
        raise SystemExit("找不到 %s" % name)
    return m.group(0), m.group(1)


def parse_pairs(raw):
    out = []
    for seg in raw.split("|"):
        if ":" not in seg:
            continue
        k, v = seg.split(":", 1)
        k = k.strip()
        v = v.strip()
        if k and v:
            out.append((k, v))
    return out


def main():
    dry = "--dry" in sys.argv
    src = io.open(HTML, encoding="utf-8").read()
    lex_line, lex_raw = grab(src, "TR_LEX_RAW")
    ph_line, ph_raw = grab(src, "TR_PHRASE_RAW")

    lex = {}
    order = []
    for k, v in parse_pairs(lex_raw):
        lk = k.lower()
        if lk in lex:
            continue
        lex[lk] = v
        order.append(lk)
    base_lex = len(lex)

    ph = {}
    ph_order = []
    for k, v in parse_pairs(ph_raw):
        lk = k.lower()
        if lk in ph:
            continue
        ph[lk] = v
        ph_order.append(lk)
    base_ph = len(ph)

    added, conflict, dropped = 0, [], 0
    for f in sorted(glob.glob(os.path.join(DATA, "lex*.txt"))):
        for line in io.open(f, encoding="utf-8"):
            line = line.strip()
            if not line or line.startswith("#") or "\t" not in line:
                continue
            k, v = line.split("\t", 1)
            k, v = k.strip().lower(), v.strip()
            if not k or not v:
                continue
            if k in DROP or not re.match(r"^[a-z][a-z'\-]*$", k):
                dropped += 1
                continue
            if k in OVERRIDE:
                if lex.get(k) != OVERRIDE[k]:
                    lex[k] = OVERRIDE[k]
                continue
            if k in lex:
                if lex[k] != v:
                    conflict.append((k, lex[k], v))
                continue
            lex[k] = v
            order.append(k)
            added += 1

    ph_added = 0
    for line in io.open(os.path.join(DATA, "phrase.txt"), encoding="utf-8"):
        line = line.strip()
        if not line or line.startswith("#") or ":" not in line:
            continue
        k, v = line.split(":", 1)
        k, v = k.strip().lower(), v.strip()
        if not k or not v or k in ph:
            continue
        if " " not in k and k in lex:      # 单词短语交给词库，避免两套译文打架
            continue
        ph[k] = v
        ph_order.append(k)
        ph_added += 1

    lex_out = "|".join("%s:%s" % (k, lex[k]) for k in order)
    ph_sorted = sorted(ph_order, key=lambda x: -len(x))
    ph_out = "|".join("%s:%s" % (k, ph[k]) for k in ph_sorted)

    print("词库 %d -> %d（新增 %d，剔除连写 %d）" % (base_lex, len(lex), added, dropped))
    print("短语 %d -> %d（新增 %d）" % (base_ph, len(ph), ph_added))
    if conflict:
        print("冲突（保留原值，供人工复核）%d 条：" % len(conflict))
        for k, a, b in conflict[:40]:
            print("  %-18s 原=%-8s 新=%s" % (k, a, b))
    if dry:
        return
    src = src.replace(lex_line, 'const TR_LEX_RAW = "%s";' % lex_out, 1)
    src = src.replace(ph_line, 'const TR_PHRASE_RAW = "%s";' % ph_out, 1)
    io.open(HTML, "w", encoding="utf-8").write(src)
    print("已写回 %s（%d 字节）" % (os.path.basename(HTML), len(src.encode("utf-8"))))


if __name__ == "__main__":
    main()
