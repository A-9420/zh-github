# -*- coding: utf-8 -*-
"""从 zh-github.html 抽出词库，生成安卓 assets/trdict.js（供应用内网页注入用）。
单一数据源：词库只在 zh-github.html 维护一份，这里只做导出，禁止手工改 trdict.js。
用法：python3 tools/make-trdict.py [--check]
  --check  只比对，不一致时返回码 1（构建前校验用）
"""
import io
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HTML = os.path.join(ROOT, "zh-github.html")
OUT = os.path.join(ROOT, "android-app", "assets", "trdict.js")


def grab(src, name):
    m = re.search(r'const %s = "([^"]*)"' % name, src)
    if not m:
        raise SystemExit("找不到 %s" % name)
    return m.group(1)


def build():
    src = io.open(HTML, encoding="utf-8").read()
    lex_raw = grab(src, "TR_LEX_RAW")
    phrase_raw = grab(src, "TR_PHRASE_RAW")
    m = re.search(r"const TR_IRR = \{(.*?)\};", src, re.S)
    if not m:
        raise SystemExit("找不到 TR_IRR")
    irr = {}
    for k, v in re.findall(r"(\w+)\s*:\s*'([^']*)'", m.group(1)):
        irr[k] = v
    lex = {}
    order = []
    for seg in lex_raw.split("|"):
        if ":" not in seg:
            continue
        k, v = seg.split(":", 1)
        k = k.strip().lower()
        if not k or k in lex:
            continue
        lex[k] = v
        order.append(k)
    phrase = []
    for seg in phrase_raw.split("|"):
        if ":" not in seg:
            continue
        k, v = seg.split(":", 1)
        phrase.append([k.strip(), v.strip()])
    payload = {"v": "1", "lex": lex, "irr": irr, "phrase": phrase}
    js = (
        "/* 自动生成，勿手改：源 zh-github.html 的 TR_LEX_RAW / TR_PHRASE_RAW / TR_IRR\n"
        "   生成命令 python3 tools/make-trdict.py */\n"
        "window.MCTR=%s;\n" % json.dumps(payload, ensure_ascii=False, separators=(",", ":"))
    )
    return js, len(lex), len(phrase)


def main():
    js, nlex, nphrase = build()
    if "--check" in sys.argv:
        if not os.path.exists(OUT):
            print("trdict.js 不存在")
            return 1
        cur = io.open(OUT, encoding="utf-8").read()
        if cur != js:
            print("trdict.js 与 zh-github.html 不一致，请重新生成")
            return 1
        print("trdict.js 一致：%d 词 / %d 短语" % (nlex, nphrase))
        return 0
    io.open(OUT, "w", encoding="utf-8", newline="\n").write(js)
    print("已写 %s：%d 词 / %d 短语，%d 字节" % (OUT, nlex, nphrase, len(js.encode("utf-8"))))
    return 0


if __name__ == "__main__":
    sys.exit(main())
