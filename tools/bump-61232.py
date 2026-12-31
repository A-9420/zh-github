#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""v6.12.32 五清单回填：按字段精确改，不做全局替换。"""
import json, os

ROOT = "/home/user/Doubao/chats/38460760636777218"
VER = "6.12.32"
CODE = 143
DATE = "2027-01-01"
NAME = f"macang-v{VER}-native.apk"
SIZE = 668793
SHA = "ebba3bbf19888f42f3ed10d24218e667ac5b1d3f9e335d8ea90d1fc6880aaeaf"
CDN = "https://aka.doubaocdn.com/s/1eUOz67W4d"
REL = f"https://github.com/A-9420/zh-github/releases/tag/v{VER}"
UE = f"https://github.com/A-9420/zh-github/releases/download/v{VER}/{NAME}"
NOTE = ("v6.12.32：修 P0 卡开屏——页面在 build 里同步加载、失败回调又同步 rebuild，导致 build↔fail 无限递归，"
        "主线程原地转圈、开屏不出第一帧（v6.12.31 的 ghx/user/* 深链就这样）；本版给 Page 加一次性自动加载闸"
        "（autoLoad 槽位，刷新才重开），宿主 rebuild 加重入保护，21 个页面 + UserPage 双载入点全部接闸")

NOTES = [
    "P0 卡开屏定责（自建设备 dumpsys + kill -3 取证）：macang://ghx/user/{login}、/events、/activity 三条深链冷启 20 秒仍停在 Splash Screen，主线程栈为 UserPage.build ↔ GhApi.user ↔ UserPage$7.fail 的无限递归——根因是「build 里发请求 + 同步失败 + fail 里 host.rebuild()」三件套",
    "页面侧修法：Page 基类新增一次性自动加载闸 autoLoad(String slot)（每页每槽只放行一次）与 autoLoadReset()（只在 onAction(\"refresh\") 里重开）；21 个页面的自动加载点全部接闸，UserPage 的双载入（用户信息 / 仓库列表）各占一个槽",
    "宿主侧修法：NativeActivity.rebuild() 加 building/rebuildPending 重入保护——build 期间被调用的 rebuild 先记账、本趟收尾后补一次；配合页面闸，补的那次不再发请求，最终停在错误态而非死循环；build 抛异常改记 CrashLog.js 不再中断整页",
    "顺带清掉「空结果 ≠ 未加载」的同类隐患：闸的语义是「失败后不再自动重试」，用户刷新仍照常重发，避免失败即空转打接口",
    "全部结论在自建云设备（AVD / Android 14 x86_64 / 1080x2400@420）实跑取证，未占用物理真机",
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
d["uploadedAt"] = "2027-01-01T07:10:00+08:00"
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
