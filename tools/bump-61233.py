#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""v6.12.33 五清单回填：按字段精确改，不做全局替换。"""
import json, os

ROOT = "/home/user/Doubao/chats/38460760636777218"
VER = "6.12.33"
CODE = 144
DATE = "2027-01-01"
NAME = f"macang-v{VER}-native.apk"
SIZE = 672889
SHA = "c25a68b784b1c16b0ff0faea76c16c473e517f340f740cb60f35c96944adb4f8"
CDN = "https://aka.doubaocdn.com/s/GOfJaUh9b3"
REL = f"https://github.com/A-9420/zh-github/releases/tag/v{VER}"
UE = f"https://github.com/A-9420/zh-github/releases/download/v{VER}/{NAME}"
NOTE = ("v6.12.33：把「失败→重建→再失败」彻底掐死——GhApi 前置闸（没令牌 / 额度用尽）改成异步回调，"
        "任何页面 build() 里发请求都不会在同一条主线程栈里同步失败；其余 39 个页面 53 个自动加载点全部接 autoLoad 闸，"
        "宿主 rebuild 再加 2 秒 6 次的重建风暴熔断，漏接闸的页面也不会再刷屏")

NOTES = [
    "定责补全（v6.12.32 的 41 条深链全量实跑抓到 2 条 NG）：macang://stars、macang://gists 冷启照样停在 Splash——栈里是 StarredPage.build → GhApi.getList → StarredPage$11.fail → NativeActivity.rebuild 递归 6358 层；两条漏网原因是写法为 if (items.isEmpty() && !busy) load()，不在上一版 21 个已接闸的匹配模式里",
    "根因收敛到一处而不是逐个页面打补丁：GhApi 的前置闸（noToken / 额度用尽）在调用线程同步回 fail，页面 build() 又是在主线程里同步调 GhApi，于是「build → 同步 fail → rebuild → build」形成自激。本版新增 GhApi.later()，把 getList / getObj 的同步早退一律投递到主线程消息队列，从中心点断掉自激链",
    "页面侧补齐：按扫描结果一次性接闸 39 个文件 53 个自动加载点（含 RepoPage 的 8 个子加载、UserPage.loadFollow、MinePage.loadMe、SettingsPage 的包信息/额度/令牌、NotifyDetailPage.loadSub 等），并在 36 个页面的 onAction「refresh」里补 autoLoadReset()（单语句与花括号两种写法都覆盖），保证用户刷新仍能重新取数",
    "宿主侧兜底：NativeActivity.rebuild() 增加「2 秒窗口内最多 6 次」的重建风暴熔断——超限只记 CrashLog 并提示一次「页面反复重建，已停止自动重试」，用户点刷新即 resetStormGate() 复位；rebuildPending 的补跑从直接递归改成 post 到消息队列，pending 再也不会自激成深栈",
    "实测（自建 AVD Android 14 x86_64）：41 条深链逐条 force-stop 冷启全量复跑；三条历史卡死链（ghx/user/*、stars、gists）均已落地出图（截图 ≥78KB，焦点在 com.macang.app/.NativeActivity），无令牌态稳定显示红字错误提示而不是卡开屏",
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
