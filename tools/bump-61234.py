#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""v6.12.34 五清单回填：按字段精确改，不做全局替换。"""
import json, os

ROOT = "/home/user/Doubao/chats/38460760636777218"
VER = "6.12.34"
CODE = 145
DATE = "2027-01-01"
NAME = f"macang-v{VER}-native.apk"
SIZE = 676985
SHA = "ab87d6253fa377c5e99b62d4b721f39e6e8e8df9cad1cd5bc972bd287ad43b4a"
CDN = "https://aka.doubaocdn.com/s/lviP7aWpx7"
REL = f"https://github.com/A-9420/zh-github/releases/tag/v{VER}"
UE = f"https://github.com/A-9420/zh-github/releases/download/v{VER}/{NAME}"
NOTE = ("v6.12.34：体感与省电一版——首次取数出骨架屏（5 个列表页）不再大片空白；重建保留滚动位置不再回顶；"
        "接口级失败退避 2s/5s/15s，退避窗口内不再真发注定失败的请求，状态页可看「退避中」清单，点刷新立即解除")

NOTES = [
    "骨架屏（新增 ui/Skeleton）：首次取数、列表还一条数据都没有时，先按页面结构画出占位（列表行 / 卡片 / 正文行三种形态），整块慢速呼吸；数据到就地换真内容。已接入 5 个高频列表页：星标（StarredPage）、代码片段（GistsPage）、问题（IssuesPage）、合并请求（PullsPage）、通知（NotifyPage）",
    "重建保留滚动位置（NativeActivity.rebuild）：重建前记下内容区第一个 ScrollView 的 scrollY，新视图挂上一帧后还原。原来任何一次 refresh/rebuild 都把长列表打回顶部，翻到第 20 屏点个刷新就全白翻",
    "接口级失败退避（GhApi）：同一接口连续失败按 2s → 5s → 15s 退避，退避窗口内的调用不再发真请求，直接把「先不重试，约 N 秒后再试，点刷新可立即重来」异步回给页面；一次成功即清零。没令牌 / 离线 / 被限流时不再白烧额度",
    "退避可见 + 可解（状态页 + 宿主）：状态页「接口额度」卡新增「退避中」一行，列出正在退避的接口与剩余秒数；用户点刷新（dispatchAction refresh）会调 GhApi.clearBackoff() 立即解除全部退避",
    "实测（自建 AVD emulator-5558 / Android 14 x86_64）：卸载旧版清数据后全新安装，41 条深链逐条 force-stop 冷启全量复跑全部落地出图；另定向复核骨架屏、滚动位置、错误态重试文案与状态页退避行",
]


def w(name, obj):
    p = os.path.join(ROOT, name)
    with open(p, "w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, indent=1)
        f.write("\n" if name != "version.json" else "")
    print("写", name)

for fn in ("version.json", "update.json"):
    p = os.path.join(ROOT, fn)
    d = json.load(open(p, encoding="utf-8"))
    d["version"] = VER
    d["code"] = CODE
    d["date"] = DATE
    d["note"] = NOTE
    d["notes"] = NOTE
    d["apk"] = CDN
    d["cdn"] = CDN
    d["apk_name"] = NAME
    d["size"] = SIZE
    d["sha256"] = SHA
    d["release"] = REL
    d["url"] = UE
    d["native"] = True
    w(fn, d)

p = os.path.join(ROOT, "manifest.json")
d = json.load(open(p, encoding="utf-8"))
d["version"] = VER
d["versionCode"] = CODE
d["path"] = f"根目录/码仓/v{VER}/"
d["uploadedAt"] = "2027-01-01T07:30:00+08:00"
d["github"]["dir"] = f"项目工程/码仓/版本迭代记录/v{VER}/"
d["github"]["release"] = REL
a = d["apk"]
a["name"] = NAME
a["version"] = VER
a["code"] = CODE
a["versionCode"] = CODE
a["date"] = DATE
a["note"] = NOTE
a["notes"] = NOTES
a["apk"] = CDN
a["cdn"] = CDN
a["apk_name"] = NAME
a["size"] = SIZE
a["sha256"] = SHA
a["release"] = REL
a["url"] = UE
a["native"] = True
w("manifest.json", d)

p = os.path.join(ROOT, "manifest.pkg.json")
d = json.load(open(p, encoding="utf-8"))
d["version"] = VER
d["code"] = CODE
d["versionCode"] = CODE
d["size"] = SIZE
d["sha256"] = SHA
d["date"] = DATE
d["apk"] = CDN
d["apk_name"] = NAME
d["native"] = True
w("manifest.pkg.json", d)

p = os.path.join(ROOT, "release-index.json")
d = json.load(open(p, encoding="utf-8"))
d["updated"] = DATE
d["note"] = NOTE
items = [it for it in d["items"] if it.get("tag") != f"v{VER}"]
items.insert(0, {"tag": f"v{VER}", "name": NAME, "size": SIZE, "sha256": SHA, "url": UE, "cdn": CDN})
d["items"] = items
w("release-index.json", d)
print("条目数", len(items))
print("完成")
