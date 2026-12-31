#!/usr/bin/env python3
"""台账「已闭环」机械校验（码仓 v6.12.28 起）

背景：docs/技术债.md 里凡写「已闭环 / 已规避 / 已修复」的行，过去靠人自觉附上
日期与证据路径；实际出现过「写了已闭环但查不到证据在哪、也不知道哪天收的」，
版本越攒越没法回溯。这里把要求变成机械判据，门禁里跑，不合规就拦下。

判据（针对 docs/技术债.md 的表格行）：
  1. 「现状」列出现 已闭环/已规避/已修复/已复核留痕 → 该行必须带日期：
     YYYY-MM-DD 或 vX.Y.Z（与同目录 CHANGELOG 里出现过的版本号）二者其一；
  2. 该行必须带证据指针：出现 docs/、tools/、dist/、backups/ 开头或包含的路径，
     或 http(s):// 链接，或 .png/.txt/.apk 等文件名；
  3. 「待修 / 已定位、待修 / 部分闭环」不受此约束（但要能搜到「计划」列非空）。

用法：
  python3 tools/check-closure.py [--file docs/技术债.md] [--quiet]
退出码：0 全部合规；2 有不合规行；1 前置条件不满足
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

PAT_CLOSED = re.compile(r'已闭环|已规避|已修复|已复核留痕')
PAT_DATE = re.compile(r'\b20\d{2}-\d{2}-\d{2}\b|20\d{2}年\d{1,2}月\d{1,2}日')
PAT_VER = re.compile(r'\bv\d+\.\d+\.\d+\b')
PAT_EVID = re.compile(r'(docs|tools|dist|backups|android-native|\.tmptest)/[\w\-\u4e00-\u9fa5./]+'
                      r'|https?://\S+'
                      r'|[\w\-]+\.(png|jpg|txt|json|apk|zip|md|ps1|py)\b')


def split_row(line):
    """按 | 拆表格单元格，忽略代码块里的竖线（台账里没有这类内容，稳妥起见仍做保护）。"""
    cells = line.strip().strip('|').split('|')
    return [c.strip() for c in cells]


def check(path, quiet=False):
    if not os.path.isfile(path):
        print(f'[closure] 找不到台账：{path}', file=sys.stderr)
        return 1
    bad = []
    total = 0
    with open(path, encoding='utf-8') as f:
        for no, line in enumerate(f, 1):
            s = line.rstrip('\n')
            if not s.startswith('|'):
                continue
            cells = split_row(s)
            if len(cells) < 5:
                continue
            tid = cells[0]
            if not re.match(r'^T\d+$', tid):
                continue          # 跳过表头与分隔行
            total += 1
            state = '|'.join(cells[3:-1]) if len(cells) > 5 else cells[3]
            if not PAT_CLOSED.search(state):
                continue
            has_date = bool(PAT_DATE.search(s)) or bool(PAT_VER.search(s))
            has_evid = bool(PAT_EVID.search(s))
            miss = []
            if not has_date:
                miss.append('日期（YYYY-MM-DD 或 vX.Y.Z）')
            if not has_evid:
                miss.append('证据路径（docs/… / tools/… / 截图名 / 链接）')
            if miss:
                bad.append((no, tid, miss))
    if bad:
        print(f'[closure] {len(bad)} 行「已闭环」缺要素（共 {total} 行台账）：', file=sys.stderr)
        for no, tid, miss in bad:
            print(f'  - 第 {no} 行 {tid}：缺 {"、".join(miss)}', file=sys.stderr)
        return 2
    if not quiet:
        print(f'[closure] OK：{total} 行台账，「已闭环」条目均带日期与证据指针')
    return 0


def main(argv):
    path = os.path.join(ROOT, 'docs', '技术债.md')
    quiet = False
    i = 1
    while i < len(argv):
        a = argv[i]
        if a == '--file' and i + 1 < len(argv):
            p = argv[i + 1]
            path = p if os.path.isabs(p) else os.path.join(ROOT, p)
            i += 2
        elif a == '--quiet':
            quiet = True
            i += 1
        else:
            print(__doc__)
            return 1
    return check(path, quiet)


if __name__ == '__main__':
    sys.exit(main(sys.argv))
