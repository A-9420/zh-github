## v6.12.34（code 145）· 2027-01-01

主题：**体感与省电一版**——首屏不再大片空白、刷新不再回顶、注定失败的请求不再反复发。

1. **骨架屏**（新增 `ui/Skeleton`）：首次取数、列表还一条数据都没有时，先按页面结构画占位（列表行 / 卡片 / 正文行三种形态，`呼吸` 慢速透明度动画）。已接入 5 个高频列表页：星标、代码片段、问题、合并请求、通知。口径是「页面已经在了，内容在填」，不是 spinner，不阻塞操作、不发请求。
2. **重建保留滚动位置**（`NativeActivity.rebuild`）：重建前记下内容区第一个 `ScrollView` 的 `scrollY`，新视图挂上一帧后还原。此前任何一次刷新/重建都把长列表打回顶部（翻到第 20 屏点刷新等于白翻）。
3. **接口级失败退避**（`net/GhApi`）：同一接口连续失败按 2s → 5s → 15s 退避，退避窗口内的调用不再发真请求，直接把「先不重试，约 N 秒后再试，点刷新可立即重来」异步回给页面；一次成功即清零。没令牌 / 离线 / 被限流时不再白烧额度，也不再让用户连点刷新反复打空。
4. **退避可见可解**：状态页「接口额度」卡新增「退避中」一行（列出接口与剩余秒数）；宿主在 `dispatchAction("refresh")` 里调 `GhApi.clearBackoff()`，用户手动刷新立即解除全部退避。
5. **实测**：自建 AVD（emulator-5558 / Android 14 x86_64）卸载旧版清数据后全新安装，41 条深链逐条 force-stop 冷启全量复跑；骨架屏在无令牌态不可见（失败即时返回），本版标注「未在有令牌环境观测」。

门禁：`javac` 零错误（105 源文件）；`check-version.sh` 6.12.34/145 通过；`check-closure.py` 0 违规；G1 通过 15 · 告警 8 · 阻塞 0；签名证书仍为 `524a5b0f…84daf4`。证据见 `docs/v6.12.34-说明.md` 与 `emu145/`。

## v6.12.33（code 144）· 2027-01-01

主题：**把「失败 → 重建 → 再失败」从中心点掐断**——上一版只按四种字符串模式给 21 个页面接闸，漏掉的 53 个点照样把主线程钉死。

1. **上一版 2 条 NG 定责**：41 条深链全量复跑为 39/41，`macang://stars`（截图 49 352 B）、`macang://gists`（49 112 B）仍停在开屏。`kill -3` 拉 `/data/anr/trace_01`，主线程栈为 `StarredPage.build → GhApi.getList → StarredPage$11.fail → NativeActivity.rebuild ×6358`。漏网原因：这两页写法是 `if (items.isEmpty() && !busy) load();`，不在上一版匹配的模式里。
2. **中心点修法（根治）**：`net/GhApi.java` 新增 `later(Runnable)`，把 `getList` / `getObj` 的三处同步早退（`noToken()`、`rateExhaustedText()`）改成投递到主线程。口径明确为「GhApi 对外回调只准异步」——页面在 `build()` 里同步发请求，失败结论最早也要下一帧才回来，自激链在源头断掉；不再依赖「记住每种页面写法」。
3. **页面侧补全**：按全工程扫描一次性接闸 **39 个文件 / 53 个自动加载点**（`RepoPage` 8 个子加载、`StarredPage`、`GistsPage`、`UserPage.loadFollow`、`MinePage.loadMe/loadUnread`、`SettingsPage` 包信息/额度/令牌、`NotifyDetailPage.loadSub` 等），并在 36 个页面 `onAction("refresh")` 里补 `autoLoadReset()`（单语句与花括号两种写法都覆盖），保证用户刷新仍能重新取数。
4. **宿主侧兜底**：`NativeActivity.rebuild()` 增加「2 秒窗口内最多 6 次」重建风暴熔断，超限记 `CrashLog` 并只提示一次，用户点刷新即 `resetStormGate()` 复位；`rebuildPending` 的补跑从直接递归改为 `post` 到消息队列，pending 不再自激成深栈。
5. **实测**：自建 AVD（Android 14 x86_64）41 条深链逐条 force-stop 冷启 **41/41 通过**，`ng.txt` 为空，41 张截图大小互不相同（排除假绿）；`stars`/`gists` 及 `ghx/user/*` 三条历史卡死链均落地出图并显示无令牌错误态。

门禁：`javac` 零错误（104 源文件）；`check-version.sh` 6.12.33/144 通过；`check-closure.py` 0 违规；G1 通过 15 · 告警 8 · 阻塞 0；签名证书仍为 `524a5b0f…84daf4`。证据见 `docs/v6.12.33-说明.md` 第三节与 `emu144/`。

## v6.12.32（code 143）· 2027-01-01

主题：**修 P0「深链卡在开屏」**——v6.12.31 把 30 个页面接上深链后，一打就撞出埋在底座里的无限递归。

1. **缺陷与取证**：`macang://ghx/user/{login}`、`.../events`、`.../activity` 冷启 20 秒仍停在开屏（`mCurrentFocus=null`、`dumpsys` 里只剩 `Splash Screen com.macang.app`）。自建设备 `adb root` 后 `kill -3` 拉 `/data/anr/trace_00`，主线程栈是同一段反复几十层：`UserPage.build → GhApi.user → UserPage$7.fail → NativeActivity.rebuild → UserPage.build …`。
2. **根因**：页面在 `build()` 里顺手发请求，请求**同步失败**（无令牌 → `noToken()` 前置闸直接回调 401）时，`fail` 里复位 `busy=false` 再 `host.rebuild()`，下一次 build 又满足 `!busy` —— build ↔ fail 无限递归，栈只增不减，第一帧永远画不出。不是 user 页独有，是全工程「build 里取数 + 失败即重建」的写法共性。
3. **页面侧修法**：`page/Page.java` 新增一次性自动加载闸 `autoLoad(String slot)` 与 `autoLoadReset()`（只在 `onAction("refresh")` 里重开）。口径改为「进场顺手取一次，失败不再自动重试，要再取由用户刷新」。21 个页面的 21 处自动加载点全部接闸（`grep` 断言裸写法 0 处），`UserPage` 的「用户信息 / 仓库列表」两份数据各占一个槽位。
4. **宿主侧修法**：`NativeActivity.rebuild()` 加 `building` / `rebuildPending` 重入保护——build 期间被回调调用的 rebuild 先记账，本趟收尾后补一次；配合页面闸，补的那次不再发请求，页面停在「失败 + 错误文案」而不是死循环。build 抛异常不再静默穿透，改记 `CrashLog.js`。
5. **顺带收益**：失败即空转打接口的老毛病一并收口（闸的语义就是「失败不自动重试」），避免离线/无令牌时把限额烧在无意义的轮询上。

门禁：`javac` 零错误；`check-version.sh` 6.12.32/143 通过；`check-closure.py` 0 违规；G1 通过 16 · 告警 7 · 阻塞 0；签名证书仍为 `524a5b0f…84daf4`。深链逐条复验见 `docs/v6.12.32-说明.md` 第四节与 `emu143/`。

## v6.12.31（code 142）· 2027-01-01

主题：**30 个网页跳转点一次性原生化**。用户一句「30 个调用点！一次性做完！」，本版把这 30 处全改完，
不留「这一步先去网页版」的偷懒路径。

1. **渲染类 6 处** — 新增 `ui/MarkdownView`（标题/列表/引用/代码块/表格/分隔线/行内标记剥离，本机自绘）、`ui/DiffView`（unified patch 逐行上色、`@@` 行号、横滚不折行）、`ui/BarsView`（横向条形图）。据此：`CommitDiffPage`（提交逐行差异）、`PullDiffPage`（PR 差异 + 行内意见 + `PUT /merge`）、`ReadmePage`（README 全文 + 源码视图）、`GistFullPage`（片段全文 + `PATCH /gists/{id}`）、`IssuePage` 正文改 Markdown 排版（可切源码）。
2. **真缺口 10 处** — `RunDetailPage`（`/runs/{id}/jobs` 作业+步骤+耗时+重跑失败作业）、`OrgPanelPage`（组织成员/团队）、`SearchAllPage`（仓库/用户/代码三档并排）、`NotificationsAllPage`（未读→全部→仅参与）、`PeopleAllPage`（`per_page=100&page=N` 原生翻页，>100 人不再推网页）、`InsightsGraphPage`（语言占比/52 周提交/贡献者/复刻四张本机图）、`UserActivityPage`（公开事件时间线译成人话）、分区行与 `iconRow/row/go` 全部改走 `host.openHash()`。
3. **写操作 12 处** — `MilestoneEditPage`（新建/改标题到期日/开合）、`RepoDangerPage`（归档开合 + **删除仓库须手输完整仓库名**再确认）、`SshKeyEditPage`（`POST /user/keys`、`DELETE /user/keys/{id}`）、`SecurityAlertPage`（Dependabot 三种关闭理由 / secret-scanning 撤销与误报）、归档全部复刻改为原生逐个 `PATCH archived=true` 并报成功/失败计数；宿主新增 `confirm()` / `prompt()` 两个二次确认入口。
4. **兜底与外链 2 处** — `NativeActivity.dispatch` 的 `default:` 与「非码仓 scheme」都不再往 WebView 塞，改落新增的 `LinkPage`（说明 + 系统浏览器 / 复制链接）；`UpdateInfoPage` 的 Release 页交 `openExternal()` 给系统浏览器。`openWeb` 更名 `openLegacyWeb` 并注明「唯一保留的显式兜底，页面里别再调」——全工程剩 1 处定义、0 处调用。
5. **死代码清零** — 删 `page/TabStubPage.java`（`new TabStubPage` 一直是 0 次，却在包里且还 import 着），`NativeActivity` 的 import 同步移除。
6. **路由补齐 14 条深链** — 新页各给一条：`.../commit/{sha}/diff`、`.../pull/{n}/diff`、`.../actions/{runId}`、`.../readme`、`.../insights/graph`、`.../milestones/edit`、`.../danger`、`.../collaborators/all`、`ghx/org/{org}`、`.../members/all`、`ghx/search/{kw}`、`ghx/notifications/all`、`ghx/gist/{id}/full`、`settings/keys/edit`。上一版漏过 `org/{org}` 这种形态会判 WEB，这次把匹配口径改成「先剥 `ghx/` 再按第一段判域」，并用 JVM 直调 `parseHash` 跑了 19 条样本回归（新 14 条全中，旧 `repo`/`settings`/`search` 未被抢走，`#/archive` 仍落 LinkPage）。
7. **验机通道扩表** — `tools/verify/routes.json` 27 → 41 条，新页深链全部进矩阵。

门禁：`javac` 零错误（104 个源文件）；`check-version.sh` 6.12.31/142 通过；`check-closure.py` 0 违规；G1 通过 16 · 告警 7 · 阻塞 0；签名证书仍为 `524a5b0f…84daf4`。

自建设备实测见 `docs/v6.12.31-说明.md` 第四节。

## v6.12.30（code 141）· 2027-01-01

本版不加用户功能，专治「验机通道自己不可信」：上了设备级互斥锁、掉包/黑图/别名三类假绿的判据全部换成可取证的做法，
并新增三条只在验机用的调试深链，把「造崩」「剪贴板清洗」这类靠手工的项变成脚本能自证的项。

1. **设备级验机锁（跨机器互斥）** — 除本地 `%TEMP%\macang-emu-<port>.lock` 外，脚本再在设备侧写 `/data/local/tmp/macang-verify.lock`（内容 `epoch 主机名/PID`，30 分钟有效、正常结束即删、异常靠过期自愈）；被占时退出码 **3**。上一版只锁本机，换台电脑或另一个会话同时跑同一台 AVD 仍会互删包（T30）。
2. **掉包即取证（`PathOf` / `WatchPkg`）** — 装包后、每条路由之后各查一次 `pm path`；包一旦从设备消失，立刻打印「掉包点 + 当时前台包 + 同期 logcat 关键行」，并把 `$dropAt` 计入最终判绿条件。以前这类现象只能事后猜。
3. **黑图判据回填四处** — `01-launch`、`40-back-0-start`、`50-login`、`60-crashpage` 全部改走 `Painted()`（均值/极差判非纯黑，最多等 10 秒）。v6.12.29 只覆盖了路由截图，这四处仍是「焦点到就截」，冷启时拿到过纯黑图。
4. **三条调试深链（仅调试区解锁后生效）** — `macang://debug/unlock`（写 `Store.setBool("macang-dev-unlocked", true)` 并进设置页）、`macang://debug/crash`（3 秒后后台线程抛 `IllegalStateException`）、`macang://debug/paste`（打开登录页并在 1.2 秒后调 `fillTestToken()`）。造崩和剪贴板清洗从此不用点屏幕。
5. **剪贴板端到端自证** — `LoginPage.fillTestToken()` 自己往剪贴板写 `"  ghp_dbgtoken…\n"`（首尾带空白，用来验清洗）再 `doPaste()`，结果打一行 `MACANG-DBG paste-check=OK/NG len=… expect=…`，脚本 grep logcat 判绿；调试态登录页多一个「填入测试令牌」按钮。
6. **别名回归表（`tools/verify/routes.json`，27 条）** — `alias→uri→expect`，含三条 debug；矩阵逐条 `force-stop` 后首启，判据「焦点落 NativeActivity」，焦点瞬时为空时回落到 `ActivityRecord` 判据（必须存在 NativeActivity、且没有 MainActivity 记录）。别名表改了漏一条，以前只能靠人肉点。
7. **环境自愈与就绪等待** — 先等 `shell echo ok` + `service check activity` 真就绪（最多 40×3 秒，不就绪 `exit 2` 而不是整轮假失败），再关系统错误弹窗、必要时重启 systemui 并回桌面，打印「环境体检」结论。
8. **收尾段拆成可重跑脚本（`tools/verify/alias-tail.ps1`）** — 宿主上还有别的会话在起停自己的 AVD，会不定时掐掉我的 pwsh，长脚本一次跑不到尾；把「别名回归 + 12 次深链单实例 + 内存/崩溃」单列成一段，随时可补跑。
9. **单实例判据改为按窗口** — 12 次深链判据从「NativeActivity 记录数 = 1」改成「12 次全落同一个窗口 id、且没有 MainActivity 记录」。`dumpsys` 里 `ActivityRecord` 条数会把正在 finish 的记录也算进去（实测 `emu141i` 记录数=2 但窗口恒为 `Window{700f36}`，属正常）。

门禁：`javac` 零错误（86 个源文件）；`check-version.sh` 6.12.30/141 通过；`check-closure.py` 台账 0 违规；G1 见下；签名证书指纹仍为 `524a5b0f…84daf4`。

自建设备实测（分两段取证，同一台设备 `emulator-5558` / Android 14 x86_64）：
- 主矩阵段（`emu141g2`）：冷启 3 402 ms；8/8 路由落 `NativeActivity`；返回键 3 次 pid 恒 7256 不闪退；登录页 dump 命中「粘贴/显示明文/登录」；崩溃日志页 OK；调试区解锁 OK；**`paste-check=OK len=40 expect=40`**；造崩「进程已退出」→ 崩溃页复验 OK。
- 收尾段（`emu141i`，含重跑）：**别名回归 25/25 OK**（27 条表里 2 条 debug 专项另验）；12 次深链全部同一窗口；NativeActivity 记录 2 / MainActivity 0；Native Heap 23 449 KB（同列 PSS 36 580 KB）；logcat FATAL 0。

未验项如实标注：带只读 PAT 复核热门/通知/星标/SSH 真实数据（需要把令牌注入设备，本轮机制未落地）；物理真机 `bce0ea8e` 按用户要求全程未占用。

产物：`macang-v6.12.30-native.apk`（627 833 B，`sha256 571b0c81a2fefec5e30863f9486c77808beaccdb88e1040bce5780992789cd52`）。

## v6.12.29（code 140）· 2027-01-01

本版是纯结构加固版：不新增用户功能面，把「路由一处改、出包有病就停、验机不被自己踩」这三件事钉死。

1. **路由单一数据源（`router/NativeRouter`）** — `parse` 里原来散落一长串 `if ("x".equals(head)) { r.kind = K; return r; }`，五版下来越加越长、两份 org 分支还重复了一遍。现在收成 `HEADS` 静态别名表 + `private static void head(String alias, int kind)` 注册：`home/mine/settings/login/cloud/trend|hot|trending/new/stars/search/notifications/crash|crashlog|crash-log/updates/gists/packages/keys|ssh-keys/cache|caches/status/myissues|my-issues` 一条一行，新增别名只加一行；`notifications/{id}`、`ghx|repo` 两类多段分支提前判定，重复的 org 分支删掉。行为与 v6.12.28 一致，8 条路由全部复验落地。
2. **出包前置闸（`tools/build-apk.sh`）** — 没库、没口令、口令打不开库三种情况一律 `rc=2` 且不出包，成功时打印 `[preflight] 证书 SHA-256: …`。实测：故意给错口令被正确拦下（v6.12.28 就是因为库丢在 `/tmp` 才发现得等打出来才炸）。
3. **一键门禁（新增 `tools/preflight.sh`）** — 串跑 `check-version.sh` → `check-closure.py` → G1 `gate_check.py`，`--with-apk` 额外检签名库，任一步失败即停。
4. **验机脚本扩面加固（`tools/verify/emu-matrix.ps1`，225 → 293 行）** — ① 路由从 5 条扩到 8 条（新增 `stars` / `notifications` / `ssh-keys`，专防 HEADS 重构误伤）② **单实例锁**：同一台设备只允许一份脚本，第二份直接退出码 3 ③ 焦点判据加重试（最多 3 秒），并承认「`mCurrentFocus=null` + 恰好 1 条 NativeActivity 记录」也算落地 ④ 截图前等焦点落到本包、再等画面不是纯黑（最多 10 秒），否则证据是黑图。
5. **一条新根因定责（T30）** — 前三次跑全都退出码 2、且出现「跑着跑着包从设备消失 / `Activity class does not exist`」。查设备日志：`am_kill … due to deletePackageX`，删包发生在 install 之后十几秒，且同一时刻还有另一份脚本处在它自己的第一步 `uninstall`。定责结论：**同一台设备上并行跑了两份验机脚本，一份装、另一份卸，互删**（前几次由后台任务超时后残留的 pwsh 进程造成）。已用单实例锁堵住；清掉残留进程后单跑一次即全绿。

门禁：`javac` 零错误（86 个源文件）；dex 关键类命中（`NativeRouter`/`NativeActivity`/`CrashLogPage`/`LoginPage`）；`check-version.sh` 6.12.29/140 通过；`check-closure.py` 台账 0 违规；G1 见下方门禁段；签名证书指纹仍为 `524a5b0f…84daf4`（与 v6.12.28 同证书）。

自建设备终态（AVD `abpro` / Android 14 x86_64 / 1080×2340@440）：`RESULT launch=OK route=OK single=OK crash=0 back=OK crashpage=OK login=OK`，退出码 0；8 条路由全落 `NativeActivity`；矩阵后 `NativeActivity 1 / MainActivity 0`、pid 活着；Native Heap 24 056 KB（PSS 27 252 KB）；logcat 无 FATAL/VerifyError/ClassNotFound/NoSuchMethod。

产物：`macang-v6.12.29-native.apk`（623 737 B，`sha256 83c91fa219fbb5625014532ee7c7b9e81f6ac5139f17a4508994f6dd2548ea83`）。

## v6.12.28（code 139）· 2027-01-01

上一版自建设备跑出的 D10/T26 修完，顺手把「验机能复跑、结论能追溯」这两件事补齐：

1. **热门深链修好（D10/T26）** — `router/NativeRouter.parse` 原来只认 `trend`/`hot` 两种写法，`macang://trending` 归一化后 `head=trending` 未命中，落 `default: openWeb()` 被转交给 H5 壳。现在三种写法并列命中 `TREND`，`NativeActivity.dispatch` 的 `switchTab(2)` 才真正生效。自建设备复验：5 条路由（repo/mine/settings/trending/crash）全部落 `NativeActivity`，热门页显示「共 50 个 · 按星标降序」真实列表。
2. **崩溃日志可直达（新增 `macang://crash`）** — 新增 `NativeRouter.CRASH=50` 与 `crash/crashlog/crash-log` 三个别名，`dispatch` 接 `CrashLogPage`。清装无崩溃时页面显示「还没有崩溃记录（清数据或换包后为空属正常）」，副标题标明写入 `files/crash.log`。
3. **登录页令牌体验（掩码 / 明文 / 粘贴）** — 输入类型仍用普通文本（安全键盘会挡粘贴），显示层改用 `PasswordTransformationMethod`；一键「显示明文」核对、再点「改为掩码」收回；新增「粘贴」从剪贴板取令牌并清掉换行与空白。设备实测：输入 `ghp_masktest…` 后掩码为圆点，点「显示明文」变明文、按钮转「改为掩码」，点回即掩码；剪贴板为空时点「粘贴」给「剪贴板是空的」。
4. **验机工具链加固** — `emu-matrix.ps1` 加 4 项：① `Ensure()` 自愈（设备把包置成 DISABLED 时先 `pm enable`，首跑就撞到过，不修会误判成「路由挂了」）② `StartApp()` 起包失败自动带显式组件重试 ③ 12 次深链循环内每轮 `Calm()` 清自家抢占包 ④ 单实例判据改成「恰好 1 个 NativeActivity + 0 个 MainActivity + 进程活着」，防止包被禁用、什么都查不到时误判 OK。`matrix.ps1` 并入 `Calm()` 与 `-f 0x20`（停止态包默认被排除，隐式 VIEW 会 unable to resolve）。
5. **台账纪律机械化** — 新增 `tools/check-closure.py`：`docs/技术债.md` 里凡写「已闭环/已规避/已修复」的行，必须带日期（`YYYY-MM-DD` 或 `vX.Y.Z`）与证据指针（`docs/…`、`tools/…`、截图名、链接），否则退出码 2。本次据此补齐 T13/T11/T19/T25 四处缺证。
6. **返回键逐级退页终于取证（T15 欠账项）** — 冷启 `macang://ghx/repo/A-9420/zh-github/releases`：返回 1 次到仓库详情页（`zh-github`，左上返回箭头在）、返回 2 次回 tab 根「登录」页，进程全程存活（pid 恒 3036），三次返回后焦点仍在本包。

门禁：`javac` 零错误（86 个源文件）；dex 关键类 `dexdump` 命中（`NativeRouter`/`NativeActivity`/`CrashLogPage`/`LoginPage`）；`check-version.sh` 6.12.28/139 通过；`check-closure.py` 27 行台账 0 违规；G1 见下方门禁段。自建设备终态 `RESULT launch=OK route=OK single=OK crash=0 back=OK crashpage=OK login=OK`，退出码 0。

**签名证书轮换**：上一版密钥库落 `/tmp` 随机器清理丢失（私钥不可复得），本版重新生成：`SHA-256 524a5b0f4f6262bdc4c3293bb1b90e947b95260856289e7983b2cd7bda84daf4`（旧 `155c1d2f…3c397` 作废）。因为证书变了，**升级必须卸载旧版再装**，恰好与「装包前先清数据」的硬规则一致；从本版起签名口径以新指纹为准。

产物：`macang-v6.12.28-native.apk`（623 737 B，`sha256 c3331056079b174029321dbb813427db609c1f1e2b3464204f5303aa9db243e8`）。

## v6.12.27（code 138）· 2026-12-31

上一版真机跑出的两个缺陷修完，崩溃日志从「验不到」变成「看得见」：

1. **深链单实例（D7/T23）** — `NativeActivity` 加 `launchMode="singleTask"`。真机矩阵 28 条深链后实例恒为 **1**（改前 31 个），`Hist` 只有 `MainActivity, NativeActivity`，28/28 Native、退出码 0。
2. **无令牌前置闸（D8/T24）** — 新增 `GhApi.noToken()/noTokenText()`，`getList`/`getObj` 在记账后即前置失败（401），不再发匿名请求；`errText` 的 401 改为「有令牌才算令牌失效」，匿名 403 单独措辞。真机：清数据首屏只给登录页，深链进内页文案为「没有令牌：去「我的 → 切换账号 / 重新填令牌」填一个（这期间不发请求）」。
3. **崩溃日志统一写入器（D9/T25，本版自己跑出的新缺陷）** — 原来网页壳写 `crash.log`、原生壳 `CrashGuard` 写 `native-crash.log`，从 `NativeActivity` 冷启动只装后者，设置页只读前者，于是「崩了也确实退出」却显示「还没有崩溃记录」。新增 `core/CrashLog` 作为唯一入口（幂等安装 + 六要素头 + 旧文件并入 + 读取兜底），`CrashGuard` 退化为兼容壳。真机复验：造崩后 438 字节，头为 `2026-12-31 23:12:12 / 码仓 v6.12.27 (138) / 23049RAD8C / Android 15`、`线程 macang-dev-crash · 路由（未进入页面） / 页面 SettingsPage / 最近请求 rate:buckets ← pkgs:docker:1 ← pkgs:rubygems:1`。
4. **崩溃日志详情页（新增 `page/CrashLogPage`）** — 设置页那一行原来只能「复制」，手机上根本读不到内容；现在点行进原生详情页，全文可选中、可复制、可清空。
5. **白屏守卫真触发（T21）** — 调试区 dm5「打断网页壳服务」关掉内置静态服务，进壳层即出原生兜底页（`net::ERR_CONNECTION_REFUSED`），点「重试网页壳」恢复渲染。
6. **会话恢复与内存基线** — 进程存活时 `am start` 只前置并停在原页；杀进程重开回上次仓库页（「返回键逐级退页」未单独取证，如实标部分验）；内存基线落 `docs/基准值表.md`（空闲 1 实例 Native 13 036 / Dalvik 4 054 KB；矩阵后 Native 34 736 / Dalvik 11 652 KB）。

门禁：`javac` 零错误（85 个源文件）；dex **707** 类，关键类逐条 `dexdump` 命中；`check-version.sh` 6.12.27/138 通过；G1 通过 16 · 告警 7 · 阻塞 0。出包三轮（首包 401 文案被页面覆写、次包文案不一致、末包定稿），最终 `sha256 9ca34370…874c9d`。

## v6.12.26（code 137）· 2026-12-31

同一份数据在两个壳里不打架、出错能自证、验收能复跑：

1. **H5 壳与原生登录态打通** — `Bridge.loginName/saveLoginName/nativeLogged`；网页 `ghLoad()` 缺账号名时向原生要一次并写回 `macang-gh`，`saveAcc()` 回写原生。真机网页壳首屏 `@A-9420 · 33 个仓库`。
2. **包列表分组真机样本** — 造真实包 `@a-9420/macang-hello@1.0.0`（npm private），真机呈现 `npm · 1 个` 组头 + 条目，分组不再是只走空态的分支。
3. **额度耗尽降级可复现** — 「我的 → 关于」连点 5 次解锁调试区，「模拟额度耗尽」开关打开后列表页直接给「模拟 0/5000，HH:MM 后恢复」，不空发请求（T20 闭环）。
4. **无障碍第三轮：行读法带角色** — `RowItem` 加 role/toggleOn，朗读变「链接，标题，副标题，右值」「开关，已开/已关，…」；真机 dump 已取到。
5. **真机验收矩阵入仓** — `tools/verify/matrix.ps1`：卸载清数据 → 装包 → 冷启动计时 → 28 条深链截图 → 判焦点 Activity → 未命中深链单实例 → 退出码 0/1/2；首次真机跑抓到脚本自身两处缺陷（焦点写法 `包名/包名.类` 认不出、别的 App 抢前台全判 FAIL）当场修掉，修后 28/28 Native、退出码 0。
6. **崩溃日志六要素** — 新增 `core/Trace`（路由 / 页面 / 最近 3 条请求），崩溃头补版本+code / 机型 / Android / 线程 / 路由 / 页面；调试区加「崩溃日志」一键复制。

真机另跑出新缺陷两个，本版不改，进 v6.12.27：**D7** 深链每来一次新开一个 `NativeActivity` 实例（矩阵跑完同时挂 31 个，`launchMode` 没写）；**D8** 未登录时仍走匿名请求且把失败说成「额度用完了」。

门禁：`javac` 零错误（84 个源文件）；dex 700 个类，关键类逐条 dexdump 命中；`check-version.sh` 6.12.26/137 通过；G1 通过 16 · 告警 7 · 阻塞 0。

## v6.12.23（code 134）· 2026-12-31

原生化第四批（A 类收尾 + 代码搜索修饰符）：

1. **Projects v2 原生只读** — 新增 `ProjectsPage`（GraphQL `repository.projectsV2`）：编号 / 标题 / 进行中或已关闭 / 简要说明 / 改于日期，
   点行复制项目链接。**不做拖拽**，建项目与改卡片仍留网页版（REST 的 classic projects 已下线）。
2. **SSH 公钥只读** — 新增 `SshKeysPage`（`/user/keys`）：标题 + 短指纹 + 建于日期，点行复制整把公钥；增删属账号安全写，不放开。
3. **资料一屏** — 「我的」页新增简介 / 公司 / 所在地 / 博客（可复制）/ 加入时间 / 关注与被关注；改资料仍留网页版。
4. **代码搜索修饰符** — `searchCodeAll(kw, language, path)`：语言档循环（java/js/python/go/kotlin/html）+ `path:` 输入框，语义对齐网页版。
5. **新页深链兜底** — `#/ghx/keys`、`#/ghx/repo/<full>/projects`、`#/ghx/packages` 都由 `NativeRouter` 原生落地，不再交回 H5。
6. **台账回填** — `docs/原生化覆盖台账.md` 标注 v6.12.20–23 已消化项。

门禁：`javac` 零错误（83 个源文件）；dex 617 304 → 629 140 字节；`badging` 134 / 6.12.23；签名未变。

## v6.12.22（code 133）· 2026-12-31

原生化第三批（A 类剩余 + B 类写操作）：

1. **包管理原生** — 新增 `PackagesPage`（`/user/packages` 分页 30）；拿不到时说明缺 `read:packages`，不显示成「0 个包」。
2. **安全告警原生只读** — 新增 `SecurityPage`：`/dependabot/alerts` + `/secret-scanning/alerts`，403/404 说明缺哪个 scope，处置留网页版。
3. **Gist 就地编辑** — 改描述、整份替换某文件内容（`PATCH /gists/{id}`，`files.{name}.content`）。
4. **Gist 删除** — 二次确认 → `DELETE /gists/{id}`，204 与 404 都算成功，成功后 `goBack()`。
5. **Release 编辑** — 标题 + 说明一次提交；预发布 ↔ 正式切换（`PATCH /releases/{id}`，**不改 tag_name**，改 tag 会动到引用）。
6. **全站代码搜索** — 搜索页新增第四档「代码」（`/search/code`），命中「仓库 / 路径」直接进原生 `FilePage`；明注只索引默认分支。

门禁：`javac` 零错误（81 个源文件）；dex 595 540 → 617 304 字节；`badging` 133 / 6.12.22；签名未变。

## v6.12.21（code 132）· 2026-12-31

原生化第二批（A 类域）：

1. **讨论区原生列表** — 新增 `GhApi.gqlObj`（GraphQL 通用入口，显式判 `errors[]`）+ `discussions` 分页；
   `DiscussionsPage` 按最近更新取 30 条，「加载更多」走 `pageInfo.endCursor`。
2. **讨论详情原生** — `DiscussionPage`：`bodyText` 正文 + 前 30 条回复 + `isAnswer` 标记；回复与「标记回答」仍留网页版。
3. **讨论筛选** — 「只未回答」是本机筛（GraphQL 没有服务端未答参数，页面明写只作用于已取回的页）+ 按分类循环切换。
4. **仓库页新增「讨论」入口**（原本该域在原生侧连入口都没有）。
5. **统计原生页** — `InsightsPage`：`/stats/commit_activity`、`/stats/participation`、`/stats/code_frequency`，
   纯 View 自绘条图（近 12 周）；`/stats/*` 首次可能 202，如实提示「GitHub 在后台算」不当成零数据；`/traffic/*` 需 push 权限故不做。
6. **团队成员原生化** — 新增 `TeamPage`（`/orgs/{org}/teams/{slug}/members`），团队行不再直接交回网页版。

门禁：`javac` 零错误（78 个源文件）；dex 569 068 → 595 540 字节；四个新类均在 dex 中；`badging` 132 / 6.12.21。

## v6.12.20（code 131）· 2026-12-31

原生版六项：

1. **目录页原生支持任意 ref** — `GhApi.contentsAt` + `FilesPage(…, ref)`：分支 / tag / 提交都能按 `?ref=` 看目录与文件，
   撤掉 v6.12.19「带 ref 一律交回网页版」的临时补丁；`FILES` 路由把 `ref` 直接交给原生页。
2. **里程碑原生页**（新增 `MilestonePage`）— `/milestones?state=all` 排成「完成 x/y（p%）· 还差 n 条 · 到期日」，
   过期红字；点行复制 `github.com/<full>/milestone/<n>`。建与改仍留网页版，不做半套写操作。
3. **通知详情「在这条线程里回复」** — issue / PR 都能就地回（PR 评论也走 `/issues/{n}/comments`），发完刷新本页不跳走。
4. **复制浅克隆命令** — `git clone --depth 1 <url>`，只要最新一次提交时省掉整库历史。
5. **设置页「本机包信息」** — versionName / code / 包名 / `sourceDir` / 大小 / SHA-256（在 `Http.pool()` 里算，不裸起线程）。
6. **草稿箱按类型分组** — 评论 / 新议题各一栏，头部给「共 N 条 · 评论 x（x 字）· 新议题 y（y 字）」。

门禁：`javac` 零错误（75 个源文件）；dex 556 272 → 569 068 字节；`badging` 131 / 6.12.20；签名 SHA-256 未变。

## v6.12.19（2026-12-31，code 130）

上一版剥 query 带来一个连带回归，这版先修它，再补五个「能直接粘出去」的入口：

1. **`code?ref=<branch>` 回归修复** — v6.12.18 让 `parseHash` 先把 `?` 之后单独存，副作用是分支页链接 `#/ghx/repo/o/n/code?ref=main` 的 tail 又变回 `code`，被原生目录页接住、ref 静默丢失，打开的还是默认分支。现在 `FILES` 分支先查 `ref`：有 ref 交回网页版（原生目录页不支持任意分支），无 ref 仍走原生。**这是"补丁打出来的新洞"，写进 CHANGELOG 是为了下次别重复。**
2. **分支行复制分支名** — 点一行 = 复制分支名；长按 = 去网页版看这一支的代码。以前点行只能跳网页版，名字取不出来。
3. **复制完整 sha** — 提交详情头部新增一行，值就是 40 位全 sha（列表里只显 7 位，贴给别人不够用）。
4. **Release 链接复制** — 发布列表每条头部点按即复制 `https://github.com/<full>/releases/tag/<tag>`。
5. **Gist 两个链接** — gist 主页 `https://gist.github.com/<id>` 与当前文件 `https://gist.githubusercontent.com/<id>/raw/<file>`，后者可直接 curl。
6. **导出补「最慢 5 次」** — v6.12.18 只在页面上加了这个面板，导出的 txt 里没有；现在文件里也带一段，报问题时把 txt 发出来就能看卡在哪。

**门禁**：`javac` 零错误（74 个源文件）；dex 内 `复制完整 sha`/`复制分支名`/`复制 gist 链接`/`最慢 5 次请求`/`这条 Release 的链接已复制` 均命中，dex 553 472 → 556 272 字节；`badging` = 130 / 6.12.19；签名一致；APK 590 969 B（跨过 4096 对齐边界，体积终于变了）。**真机未验**（手机离线，累积二十版）。

## v6.12.18（2026-12-31，code 129）

这一版先修上一版自己留下的洞，再补六个体验缺口：

1. **深链认 `?ref=`** — v6.12.17 的 `FilePage.path()` 已经往 hash 里写 `?ref=<sha>`，但 `NativeRouter.parseHash` 把整个 query 当成路径的一段，深链一打开就落到 `?ref=...` 这种假文件上。现在 parseHash 先把 `?` 之后的部分单独存进 `Route.query`，配 `NativeRouter.param(query,"ref")` 取值，`FILE_VIEW` 分发时真把 ref 传进 `FilePage`。
2. **最近搜索** — 键 `mc-search-recent`（`\u0001` 分隔，最多 10 条，去重、新的在前）；搜索页顶部列出，点一条回填并重搜，可一键清空。按语言限定时记成 `kw  language:Java`，回填能复现同一次搜索。
3. **复制克隆地址 / 仓库链接** — 仓库页动作区两个入口，分别是 `https://github.com/<full>.git` 与 `https://github.com/<full>`，走系统剪贴板。
4. **议题与 PR 的固定链接** — 按 `pull_request` 字段分派前缀：PR 用 `/pull/<n>`，议题用 `/issues/<n>`；以前一律拼 issues 会把 PR 链接拼错。
5. **发布 0 条时说明** — 空列表不再是干巴巴一行：一条「不是加载失败，GitHub 上这个仓库确实一条 Release 也没有（接口返回空数组）」，一条「怎么发第一条」并直接跳到「发布」tab。
6. **最慢 5 次请求** — `Http` 增一个降序有序的 5 槽环（成功失败都记，只在严格更慢时进榜，避免同毫秒反复替换），`resetStats()` 一并清空；日志页顶部一屏显示「N ms ＋ 方法 ＋ 短地址」，用来分清是网慢还是接口本身慢。

**构建侧一条经验**：连续三版 APK 字节数都恰好 586 873 —— 不是没改，是 apksigner 的签名块按 4096 字节对齐填充，同区间内增删代码不会改变总长。所以验证必须看 `sha256` 与 dex 内新串，**不能拿体积当改动证据**。

**门禁**：`javac` 零错误（74 个源文件）；dex 内 `最慢 5 次请求`/`复制克隆地址`/`复制这条的固定链接`/`清空最近搜索`/`为什么是空的` 五个新串均在，dex 由 548 044 → 553 472 字节且与上一版二进制不同；`badging` = 129 / 6.12.18；签名 SHA-256 与历版一致。**真机未验**（手机离线，累积十九版）。

## v6.12.17（2026-12-31，code 128）

1. **分组折叠记忆** — `HomePage` 两个分组（我建立的 / 公开仓库）的折叠状态写入 `mc-home-open-mine` / `mc-home-open-pub`，首次进页读一次后以内存为准，切页回来不再复位。
2. **ref 版本提示** — 带 ref 打开的文件页，标题栏显示 `full @ <短sha>`，正文顶部一条「正在看 <短sha> 时的版本 · 不是默认分支最新版」，右侧「回最新」直接换不带 ref 的实例；页面 hash 也带上 `?ref=`，可分享。
3. **直链复制** — 提交详情展开文件后，除「看那一刻的内容」再给一行「复制这个提交的下载直链」，形如 `https://raw.githubusercontent.com/<repo>/<sha>/<path>`，空 sha 时退回 HEAD 而不是拼出半截地址。
4. **草稿状态明示** — 评论区输入框下方实时显示「草稿已自动保存 · N 字（本机，不上传）」，空稿显示「还没有内容」，并给「清空草稿」——以前草稿存了但界面上看不出来，用户不知道写完退出会不会丢。
5. **全部标已读二次确认** — 第一次点按钮变成「再点一次确认全部标已读（N）· 不可撤销」，再点才真发。GitHub 侧没有批量反标已读的接口，误点只能逐条重开。
6. **草稿箱字数** — 条目副标题追加正文长度，判断哪条值得续写不用点进去。

**门禁**：`javac` 零错误（74 个源文件），dex 内 `草稿已自动保存`/`回最新`/`在这个提交的下载直链`/`再点一次确认`/`草稿已清空` 五个新串均在且与 127 的 dex 二进制不同；`badging` = 128 / 6.12.17；签名 SHA-256 与历版一致。**真机未验**（手机离线，累积十八版）。

## v6.12.16（2026-12-31，code 127）

原生版第六项收口，六条一次改完：

1. **议题/PR 锁定对话** — `PUT /issues/{n}/lock` 带 `{"lock_reason":"resolved"}`，解锁走 DELETE。PR 没有 `/pulls/{n}/lock`，同样打 issues 端点。锁定状态以服务端 `locked` 字段为准，改完重新拉一次详情而不是本地硬改；403 明确提示"这条需要 push 权限"。
2. **重跑失败任务** — `POST /actions/runs/{id}/rerun-failed-jobs`，只针对列表里最近一次 `failure`/`timed_out` 的 run，不会把跑成功的再跑一遍。成功延迟 2.5s 再拉列表（太早拉还是旧数据）；403 如实提示"这条 run 可能没有失败 job，或令牌缺 actions:write"。
3. **按 ref 看历史文件** — `GhApi.contentOf(full,path,ref)` 三参重载 + `FilePage` 带 ref 构造。提交详情展开文件后多一行"看 X 在这次提交时的内容"，打开的是那一刻的版本，而不是默认分支最新版。
4. **单条线程订阅** — `PUT /notifications/threads/{id}/subscription` 订阅、DELETE 退订。与 v6.12.10 的"整仓静音"分层：一个是这条线程，一个是整个仓库。
5. **离线草稿箱** — 新增 `core/Drafts.java`（本机 `mc-drafts`，`kind|key|标题|正文|时间`，换行与竖线转义）与 `page/DraftsPage.java`。评论与新建议题的输入实时落盘，切页、断网发送失败、杀进程都不丢；发送成功自动清，正文清空自动删，不攒空记录。设置页"草稿"分组显示条数并进管理页。
6. **日志导出分享** — 日志页"导出成文件并分享"，写 `cacheDir/share/macang-log-时间.txt`，走 `ShareProvider`（`content://com.macang.app.files/share/<name>`）进系统分享面板。文件只含方法/地址/状态码/原因，不含令牌与响应正文。

**门禁**：`javac` 零错误（新增 2 个源文件，共 74 个），dex 侧核对 `DraftsPage`/`Drafts`/`LogsPage`/`NotifyDetailPage`/`ActionsPage`/`FilePage` 均在包里；`aapt2 dump badging` = 127 / 6.12.16；签名 SHA-256 与历版一致。**真机未验**（手机仍离线，累积十七版）。

## v6.12.15 — 原生 · code 126（2026-12-31）

六项一次改完：

1. **标签与指派真下发**：`setLabels`（`PUT /repos/{full}/issues/{n}/labels`）、`addAssignee`（POST `/assignees`）、`removeAssignee`（DELETE `/assignees`）。**标签接口是全量替换语义**——送什么就是最终集合，不是追加，所以页面按「勾选集整体提交」，并在提交行写明「没勾的会被去掉」。指派一次只加/减一个人，避免一次错加一串。DELETE 带 body 在部分代理下会被吃掉，失败时明确提示「移除没生效」并提示可能是 404 被丢弃，**不谎报成功**。
2. **「这个仓库最近在干什么」**：仓库页新增一卡，最近 3 条提交（sha 短号 + 日期，点进原生提交详情）+ 最近 3 条未关闭议题。**议题列表接口会把 PR 混进来**（`/issues` 同时返回 issue 与 PR），这里按 `pull_request` 字段剔掉，否则「最近议题」里全是 PR。两接口各自失败互不影响；都空时给「最近没有提交与议题」而不是空卡。
3. **通知页「只我参与」**：真把 `participating=true` 下发（原来只在网页版能做到）。而「指派给我的」**通知接口没有这个参数**（只有 all / participating / since / before），所以那档不造假按钮，改成一行入口指向 `/issues?filter=assigned` 的原生「我的问题」页，并在行里写明原因。`MyIssuesPage` 因此加了带 filter 的构造。
4. **复制拆两个入口**：v6.12.12 的「复制这一段」在没选区间时其实是整份，文案有歧义。现在固定给「复制整份文件（N 行 · X 字符）」，区间存在时另给「复制第 N…M 行」。超过 512KB 会提示粘贴可能卡顿——一次性往剪贴板塞几 MB 是真的会卡。
5. **令牌权限自检**：`GET /user` 拿 login + `x-oauth-scopes` 响应头，逐条列出 scope 与用途，`repo` / `delete_repo` / `admin:org` / `write:org` 这类范围偏大的标红，再汇总缺哪些常用权限（repo / gist / read:org / notifications）以及对应功能会 404/403。**细粒度令牌不返回这个头**，此时如实说「读不到范围」，不猜成「没有权限」。
6. **日志二级过滤**：逐条档上再加「全部 / 只看 4xx / 只看 5xx / 只看网络异常」，按结构化条目里的码分档（v6.12.13 存的那份 URL 与码在这里第二次派上用场），组标题带档位与条数，空档给「这个档位下没有记录」而不是空白。

产物：`dist/6.12.15/macang-v6.12.15-native.apk` 578 681 B / sha256 `a5f623f0d4783e508f00ff1cc0bc2c37b6f2566954cc8964844dadbff0d70c16`；CDN `https://aka.doubaocdn.com/s/DGwVp3YKKJ`；Release `v6.12.15`（505001207，含 `.sha256` 93 B）。

自检：`javac` 72 个源文件零错误 → dex 类校验（IssuePage 30 / RepoPage 40 / NotifyPage 20 / FilePage 12 / SettingsPage 20 / LogsPage 8 / MyIssuesPage 5）→ `aapt2` 报 `126 / 6.12.15` → `apksigner` v2+v3 通过 → `check-version.sh` 双线门禁。

**真机验收未做**（USB 断连，自 v6.12.0 起累积十六版）。

## v6.12.14 — 原生 · code 125（2026-12-31）

六项一次改完：

1. **议题 / 合并请求就地改标题与正文**：`GhApi.editIssue`（`PATCH /repos/{full}/issues/{n}`）与新 `GhApi.editPull`（`/pulls/{n}`）。**PATCH 只送 title 与 body 两个字段**——送什么改什么，不送 state 就不会顺手把「关闭/进行中」改掉。页面里一个「编辑」行展开标题框 + 多行正文框 + 保存，PR 与 issue 由 `pull_request` 字段判断走哪条接口，**同一个按钮分派**，不让用户去记两个不同端点。保存成功后用返回对象覆盖本地数据，页面立刻反映新标题。
2. **三个列表共用一套本机置顶**：新 `core/Pin.java`，按类型（`file` / `issue` / `pull`）在本机存一组 id（文件=仓库内路径，议题/PR=仓库全名#编号），列表渲染时 `Pin.reorder` 把置顶项按置顶顺序排前，其余保持原顺序（**不重排未置顶项**——人在列表里认的是原顺序）。**没做长按**：`RowItem.onTouchEvent` 只处理 DOWN/UP，从不调 `performLongClick`，所以每页给一个显式的「置顶管理」开关，打开后点行 = 置顶/取消置顶，关掉恢复正常点击。置顶项行首加 ★ 并用强调色。
3. **提交列表按作者筛**：`GhApi.commitsByAuthor` 走 `?author=`，**过滤在接口侧下发**，所以翻页拿到的也是该作者的提交，不是本地翻完再筛那种假筛。清除后回到全仓提交；提示行会标明「@xxx 的提交 N 条」。文件历史模式（带 path）下不显示作者卡，避免两个窄条件叠在一起让人误解为空。
4. **星标批量取消**：进入多选模式后点行勾选（☑/☐），再点「取消这 N 个星标」执行。**串行逐条**发 `DELETE /user/starred/{full}`——并发几十个 DELETE 容易被二级限流打成一片 403，出问题也分不清是哪条。`204` 与 `404`（本来就没星标）都算成功，成功的从本地列表移掉，失败的逐条记账并在结果里列出来（超过 5 条折成「等」）。
5. **缓存分项做实**：`Store.cacheGroupsDetail()` 把 `mc-cache-at:*` 一起读出来，缓存页改成按体积降序，每组显示「条数 · 体积 · 占总量百分比 · 最后写入时刻」。原来只有条数和体积，分不清「刚写的快照」和「一个月没动过的死数据」，清理只能瞎猜。
6. **接口日志「按码聚合」**：新增视图档，按返回码 `TreeMap` 计数，每条给一句含义和处置建议（401 令牌失效、403 权限/限流、404 不存在、409 空仓库、422 参数、5xx 服务端、0=网络异常），5xx 与 401/403 标红。出问题时先看是「码型集中」还是「全是网络异常」，比翻 120 行字符串快。

产物：`dist/6.12.14/macang-v6.12.14-native.apk` 570 489 B / sha256 `4419e348267b612592038fe9eda3a014fb81e823406a7d9bbfca468be553373d`；CDN `https://aka.doubaocdn.com/s/vgxwVyyZG9`；Release `v6.12.14`（504996220，含 `.sha256` 93 B）。

自检：`javac` 72 个源文件零错误 → dex 类校验（Pin 3 / IssuePage 21 / PullPage 20 / CommitsPage 7 / StarredPage 14 / CachePage 4 / LogsPage 7）→ `aapt2` 报 `125 / 6.12.14` → `apksigner` v2+v3 通过 → `check-version.sh` 双线门禁。

**真机验收未做**（USB 断连，自 v6.12.0 起累积十五版）。

## v6.12.13 — 原生 · code 124（2026-12-31）

六项一次改完：

1. **「标记为已完成」做完就退回列表**：上一版 done 成功只弹一个 Toast、人还停在详情页，看着像没生效。现在成功后 `host.goBack()` 直接回通知列表，列表 `onShown` 重取，那条自然就不在了；回不去（详情页是根）时才就地重建。
2. **星标页「视图记忆」**：排序档和语言筛选写进本机（`mc-stars-sort` / `mc-stars-lang`），下次进来沿用上次的选择。同时补了一个真缺陷：从仓库页取消星标返回时星标列表不刷新，现在 `onShown` 会重拉。
3. **运行记录三档筛选**：全部 / 只看失败 / 只看成功。**接口侧没有「按结论筛」的参数，只能本地筛**，所以筛选只作用于已加载的这批，页面提示里写明「筛出 N / 总数」；失败口径含 `failure`、`timed_out`、`cancelled`（取消≠成功，单列出来更接近排查需要）。
4. **文件预览「在文件里找」**：关键词搜索（大小写不敏感）→ 命中行用强调色整行着色，另给命中行号列表（最多列 20 条，超出提示缩小关键词），点一条直接把「跳到某几行」设成那一行。**着色只改颜色不改文本**，行号仍是原文行号；与上一版的注释着色互斥（命中优先），不叠两层颜色。
5. **「跟随系统」深浅档**：`Theme` 模式从 light/dark 两档扩到三档，auto 档读 `Configuration.UI_MODE_NIGHT_MASK` 定深浅；设置页第三行「跟随系统」并把当前实际结果写进副标题（「跟随系统（当前夜）」）。强调色卡标题顺带显示「当前 色名 + hex + 模式」，用来确认持久化真的落了盘。
6. **接口日志的一键重试**：`ApiLog` 原来只存一行展示字符串（方法/路径/码），没有可重放的完整 URL。现在另存一份结构化条目（方法 + 完整 URL + 码 + 原因，仍在 `SharedPreferences`，仍只有本机），日志页每条 GET 失败行可点「重试」，结果（码 + message）回写顶部提示。**非 GET 一律不给重试**：重放 POST/PATCH/DELETE 会真的再发一条评论、再建一个 issue，这种「方便」是坑。同一时刻只允许一条重放在跑，防连点烧额度。

产物：`dist/6.12.13/macang-v6.12.13-native.apk` 558 201 B / sha256 `c203bd9679abb81a06aeddb5e8391951e93a2d4cdbea370eeed4bd09a048f890`；CDN `https://aka.doubaocdn.com/s/zmzbUQ5EyQ`；Release `v6.12.13`（504980442，含 `.sha256` 93 B）。

自检：`javac` 72 个源文件零错误 → dex 类校验（LogsPage 6 / StarredPage 9 / ActionsPage 4 / FilePage 11 / SettingsPage 17 / NotifyDetailPage 23）→ `aapt2` 报 `124 / 6.12.13` → `apksigner` v2+v3 通过 → `check-version.sh` 双线门禁。

**真机验收未做**（USB 断连，自 v6.12.0 起累积十四版）。

## v6.12.12 — 原生 · code 123（2026-12-31）

六项一次改完：

1. **通知「标记为已完成」走 GraphQL**：v6.12.11 只能标已读，页面里写明「done 只有 GraphQL 有」。新增 `GhApi.markThreadDone`（`markNotificationAsDone`），node id 按 gid 规则 `base64("010:NotificationThread<id>")` 生成 —— **这条规则官方没文档化**，所以失败路径必须做实：GraphQL 错误是 `200 + errors`（不能当成功），一旦失败自动退回 REST 标已读并在提示里说清原因，不做「点了没反应」的按钮。
2. **提交 / PR 详情的文件历史入口**：v6.12.10/6.12.11 的文件行点开是行号区间。现在展开块里再加一行「这个文件的提交历史」，直达原生 `CommitsPage(full, path)`。**没用长按**：`RowItem` 自己的 `onTouchEvent` 只处理 DOWN/UP，从不调 `performLongClick`，长按在这套自绘 UI 上根本不会触发。
3. **仓库页「最近发布」摘要卡**：`releasesPaged(full,1)` 首条 → 标签 / 正式·预发布·草稿 / 发布日期 / 资产数，点一行进原生发布列表；仓库没有发布就整块不显示，不摆空卡。
4. **星标页排序切换**：星标时间（接口顺序）/ 最近推送（`pushed_at`）/ 星标最多 / 名字，与 v6.12.9 的语言筛选叠加，**排序与筛选都只在已加载数据里做**，页面已有「只对已加载的 N 个生效」的说明保持一致。
5. **文件预览跳行与区间复制**：加「跳到某几行」卡 —— 起止行输入 + 「看这段」（只渲染该区间，行号仍是原文行号）+ 「复制这一段」（写剪贴板）+ 「看全文」回退。长文件里找一处改动不用再逐屏滚。
6. **设置页额度三桶卡**：`/rate_limit` 拿 `resources` 里的 core / search / graphql 三桶（**core 与 search 分开计费，混着看会误判限流来源**），每桶给剩余 / 上限 / 本地时间重置时刻，剩余不足一成标红，可手动刷新；`/rate_limit` 本身不消耗额度。

产物：`dist/6.12.12/macang-v6.12.12-native.apk` 554 105 B / sha256 `958e94e8e9afdd1449ac8a69177aea1551120eedc150490f3d43ea36a40c1727`；CDN `https://aka.doubaocdn.com/s/Nhns8vkHZA`；Release `v6.12.12`（504974369，含 `.sha256`）。

真机验收未做（手机 USB 断连，自 v6.12.0 起累积十三版）。

## v6.12.11 — 原生 · code 122（2026-12-31）

六项一次改完：

1. **仓库页「最新运行」摘要卡**：原来要知道「刚才那次 CI 过没过」得先进「运行记录」页。新增 `GhApi.latestRun`（`/actions/runs?per_page=1`），仓库页直接给结论 / 工作流 / 分支 / 事件 / 耗时 + 颜色档，点一行进原生运行记录。**运行结论与耗时语义抽到 `GhApi.runVerdict / runDurationMs / durText / runTone`**，`ActionsPage` 删掉私有双份实现（原来同一套判断写了两处）。
2. **时间线内联引用**：v6.12.10 的时间线条目只读，想引用其中某条评论还得切回评论档。现在时间线里的评论条目带「引用」，点了就把原文 `> @某人 写道：` 带进回复框。
3. **通知分组整仓开关**：v6.12.10 的整仓静音要先进详情页。现在每个仓库分组内有一行「这个仓库的通知设置」，展开即为「静音整仓 / 取消整仓静音 / 退订整仓 / 重读状态」，状态按 `GET /subscription` 实时读（404 记「未订阅」，限流记「状态未知」不谎报）；退订成功后该仓库通知就地移出列表。
4. **代码搜索目录选择器**：手打路径容易拼错。新增按 `GET /contents/{path}` 逐级点的目录浏览（返回上级 / 用这个目录 / 子目录列表），选定即写入 `path:` 限定，不用记路径。
5. **文件预览：注释着色 + 长行折叠 + 结构统计**：按扩展名定注释前缀（C 系 `//`、hash 族 `#`、HTML `<!--`、SQL `--`），注释行整行降级着色（**只给整行上色，不做词法着色**，避免自绘 UI 上做高风险实现）；超过 180 字符的行默认折叠并标注「+N 字符已折叠」，可一键展开（minified JSON 不再一行撑爆整屏）；元信息里给「C 系源码 · 共 N 行 · 空行 X · 注释行 Y」。
6. **设置页缓存与请求面板**：`Http.doReq` 每次请求打点（次数 / 失败 / 累计耗时 / 最慢 / 最近一条方法+路径+耗时），设置页「运行状态」段给请求统计、最近一次请求、清零统计、清空全部缓存四行。计数器是 `AtomicLong`，跑在既有线程池里，不额外起线程。

产物：`dist/6.12.11/macang-v6.12.11-native.apk` 550 009 B / sha256 `2cd75497587f7de001425fd4d5637264b7b72a70712ef360b7d613aa69fbd233`；CDN `https://aka.doubaocdn.com/s/YnAHtAN083`；Release `v6.12.11`（504970332，含 `.sha256`）。

真机验收未做（手机 USB 断连，自 v6.12.0 起累积十二版）。

## v6.12.10 — 原生 · code 121（2026-12-31）

六项一次改完：

1. **提交详情按文件展开行号区间**：v6.12.2 的提交详情只给「改了哪些文件 + 增删行数」，想知道「改在第几行」只能去网页版看 diff。新增 `core/Patch`（把 v6.12.9 写在 `PullPage` 里的 `@@` 头解析抽出来，**消除双份实现**），`CommitPage` 文件行点开即展开「原第 a 起 b 行 → 新第 c 起 d 行 · +x -y」（最多 8 处，超出的如实说「还有 N 处，去网页版」）；`patch` 缺失（二进制 / 超大）时行内直接提示，不假装没有改动。
2. **README 目录（按标题分节阅读）**：长 README 在手机上滚到底也找不到某一章。现在按 Markdown 一到六级标题生成「目录」卡（层级缩进 + 起始行号），点一节只读那一节，正文区间 = 该标题下一行起到下一个「同级或更高」标题前；代码块（```）里的 `#` 不算标题，避免注释被当成章节。
3. **问题 / 合并请求时间线**：评论接口只回评论，「什么时候被关的、谁加了标签、谁被指派、谁请求了评审」全看不到。新增 `GhApi.timeline`（`/issues/{n}/timeline`，50 条/页 + 续页，按 `id|created_at` 去重），页内加「评论 / 时间线」两档，时间线把评论与事件按发生顺序混排，事件文案覆盖 closed / reopened / labeled / assigned / review_requested / merged / referenced / committed / milestoned 等。
4. **通知详情的仓库级开关**：v6.12.9 只能静音单条线程，同一个仓库天天推就得逐个点。新增 `muteRepo`（`PUT /repos/{full}/subscription` 只发 `ignored`）与 `unsubscribeRepo`（`DELETE`，204/404 都算成功），详情页给「整仓状态行 / 静音整个仓库 / 取消整仓静音 / 退订整个仓库」。**「标记已完成」REST 没有这个接口**（只有 GraphQL `markNotificationAsDone`），页面里如实写明并指向网页版，不做一个点了没效果的按钮。
5. **搜索历史分档 + 结果落本机**：历史原来只存词，从「用户」档点回历史会按仓库档去搜（档丢了）。现在每条存 `mode|lang|kw`，旧数据按仓库档兼容读取；结果按「档 + 语言 + 词」写本机，重进页面先用缓存秒开并标注「本机缓存 · MM-dd HH:mm」，不把缓存当实时。
6. **仓库内代码搜索加路径过滤**：`/search/code` 支持 `path:` 限定符，原来只能全仓搜。新增路径输入 + 「限定」按钮，页面明确写「按路径前缀匹配，不是通配符」；仓库里没这个路径就是 0 条，不报错。

产物：`dist/6.12.10/macang-v6.12.10-native.apk` 541 817 B / sha256 `6ca9921484a01553d6a66d1c87cd38699005b2d6b8f1091ad5bf22c1587f84a0`；CDN `https://aka.doubaocdn.com/s/Tyo55ph2bn`；Release `v6.12.10`（504959933，含 `.sha256`）。

真机验收未做（手机 USB 断连，自 v6.12.0 起累积）。

## v6.12.9 — 原生 · code 120（2026-12-31）

六项一次改完：

1. **提交列表分页 + 单个文件的提交历史**：`commits` 原来写死 `per_page=30` 无 page，第 31 条之后看不到；文件页也完全没有「这个文件谁动过」。新增 `commitsPaged / commitsOfPath`（`/commits?path=`），`CommitsPage` 支持带路径构造 + 滚底续页（按 sha 去重），`FilePage` 加「这个文件的提交历史」入口。
2. **发布列表分页 + 预发布/草稿标记**：`releases` 原来也是 30 条封顶。新增 `releasesPaged`；**角标逻辑修正** —— 原来「最新」写死 `i == 0`，仓库最新一条是预发布时，正式版永远拿不到「最新」；现在「最新」只认第一条非预发布非草稿版本，预发布标「预发布」、草稿标「草稿 · 未发布」。
3. **问题筛选**：列表原来只有 state 三档。新增 `issuesFiltered`（`labels` / `assignee` 服务端参数）与 `searchIssues`（`/search/issues?q=repo:… is:issue …`）—— 仓库问题列表接口**不支持自由文本 q**，关键词必须走搜索接口，这是两条不同链路，代码里按「关键词非空就切搜索」分流。筛选卡带关键词 / 标签 / 指派人三个输入框，标题上带当前条件摘要。
4. **合并请求评审 + 文件行号定位**：原来 PR 详情只有改动合计与文件增删，没有「谁批了」；文件行也只显示 +a/-d。新增 `pullReviews`（`/pulls/{n}/reviews`）评审组（已批准 / 要求修改 / 留了评论 / 已作废），文件行点开按 patch 的 `@@ -a,b +c,d @@` 头解析出「原第 a 起 b 行 → 新第 c 起 d 行 · +x -y」，最多列 8 处，不渲染 diff 内容。
5. **通知单条订阅与静音**：原来只有「标已读」，不想被某条吵只能整仓退订。新增 `threadSubscription / setThreadSubscription / deleteThreadSubscription`（`/notifications/threads/{id}/subscription`），详情页给「取消订阅这条 / 静音 / 恢复提醒」三行 + 当前状态行；静音只动 `ignored`，不动 `subscribed`。
6. **我的星标分页 + 按语言筛选**：原来只取第一页 100 个。补续页（`per_page=100`，按 full_name 去重）+ 语言筛选 chip（选项来自已加载数据，页面明确写「只对已加载的 N 个仓库生效」，不假装筛了全部）。

产物：`dist/6.12.9/macang-v6.12.9-native.apk` 533 625 B / sha256 `823d0135d7d903d67e9a88fcc656dc6e68753a2a93d27deb8f625753879873bf`；CDN `https://aka.doubaocdn.com/s/LlgAsTIexT`；Release `v6.12.9`（504949961）。静态门禁 15/15，版本一致性通过。

真机验收未做（手机 USB 断连）。

## v6.12.8 — 原生 · code 119（2026-12-31）

六项一次改完：

1. **问题 / 合并请求列表分页**：两个列表原来只取第一页 30 条 —— 第 31 条之后在原生侧根本看不到，滚到底也没路。现在滚到接近底部自动续页（`per_page=30&page=N`），按编号去重，没有更多就明说「已经到底了」，同时保留手动「加载下一页」。
2. **评论分页**：`issueComments` 原来一次性 `per_page=50` 封顶，超过 50 条的长帖老评论翻不到。改为 30/页 + 「查看更多评论」（追加 + 按评论 id 去重），问题页与合并页同步。
3. **仓库「关于」信息块**：原先只有一行「★N ⑂N 语言」，许可证、语言占比、watchers、未关闭数、创建时间、官网、话题一概没有。新增 `GhApi.languages`（`/repos/{full}/languages`）+ 关于卡：许可证、按字节算的前三语言占比、★/⑂/👁/未关闭、创建时间、官网（走系统浏览器）、话题。
4. **通知按仓库分组折叠**：同一仓库的通知原来混排在一条长列表里。现在按 `repository.full_name` 分组、组头可折叠、默认展开、展开态只记内存。**顺带修掉一个硬缺陷**：整块列表原先挂在 `items.size() > 0 && !all` 里，切到「全部」档数据取回来了却一条都不渲染。
5. **首页贡献日历格视图**：REST 没有贡献日历接口，只能开网页版看。新增 GraphQL `contributionsCollection.contributionCalendar` 调用（失败如实提示、不摆空格子）+ `ui/ContribGrid` 自绘 7 行 × N 列格视图（0 次→线色，其余按当日/峰值三档取强调色），缓存 10 分钟。
6. **仓库收藏者 / 关注者名单**：原先只有一个「★N」数字，名单只能去网页版。新增 `page/RepoPeoplePage`（`stargazers` / `subscribers` 两模式，每页 100），行点进原生 `UserPage`；仓库页加两行入口。

深链：`#/ghx/repo/{owner}/{name}/stargazers|watchers`（新增 `REPO_PEOPLE` = 40）。

产物：`dist/6.12.8/macang-v6.12.8-native.apk` 521 337 B / sha256 `26ee40f2eeb109f264eef5c72b272b0624796f2c838e9de1ecceb1a344a105f8`；CDN `https://aka.doubaocdn.com/s/9b73XDpMc0`；Release `v6.12.8`（504942766）。静态门禁 15/15，版本一致性通过。

真机验收未做（手机 USB 断连）。

## v6.12.7 — 原生 · code 118（2026-12-31）

六项一次改完：

1. **通知两档**：`GhApi.notifications` 加 `all` 重载（原来写死 `all=false`，已读掉的通知在原生侧永久查不到）。`NotifyPage` 加「未读 / 全部」分段，全部档已读条目标「已读」，只有未读档显示「全部标为已读」。
2. **README 顶部**：`GhApi.readme`（`/repos/{full}/readme`）+ `RepoPage` README 卡：纯文本折 12 行、可展开/收起、可复制；404 时 `readmeDone=true` 不反复重试。
3. **评论引用**：`IssuePage` / `PullPage` 评论行点击生成 `> @作者 写道：` 引用块插到草稿最前（消费后置空，只插一次）；`draft/cmtDraft` + `TextWatcher` 保草稿，rebuild 不丢字。
4. **PR 原生评论**：`PullPage` 补回复框 —— v6.12.5 只补了问题页，PR 一直只能去网页版回。走同一个 `/issues/{n}/comments`。
5. **组织成员 / 团队**：新增 `page/OrgPeoplePage.java` + `GhApi.orgMembers / orgTeams`；成员进原生主页，团队进网页版团队页（如实标注，不假装原生）；`OrgPage` 加两行入口。
6. **搜索三档 + 总览页**：`GhApi.searchReposInLang`（`language:` 限定）+ `SearchPage` 第三档；新增 `page/StatusPage.java` 一屏看额度剩余/重置时刻、缓存分组、线程池、令牌、版本，并给按模块清缓存与接口日志入口。

防坑：`PullPage` 里 `draft` 已被「草稿 PR」的 boolean 占用，评论草稿改名 `cmtDraft`（否则 `setText` 收到 boolean 编译不过）；引用块插完必须置空 `quote`，不然每次 rebuild 再插一层。

深链：`#/ghx/status`、`#/ghx/org/{org}/members|teams`（新增 `STATUS / ORG_PEOPLE`）。

产物：`dist/6.12.7/macang-v6.12.7-native.apk` 513 145 B / sha256 `e0c2e708893eadd1cbd279296b0bdd74243057ffeb1adcfe48fe82c6c7ae2084`；CDN `https://aka.doubaocdn.com/s/mfXD3jAiqt`；Release `v6.12.7`（504935558）。静态门禁 15/15，版本一致性通过。

真机验收未做（手机 USB 断连）。

## v6.12.6 — 原生 · code 117（2026-12-31）

六项一次改完：

1. **代码搜索直达文件**：`CodeSearchPage` 命中行由 `openWeb("...?path=")` 改 `new FilePage(...)` —— v6.12.5 已有原生文件页，搜索却还把人甩回网页版，链路自相矛盾，本条修掉。
2. **文件页行号 + 复制路径**：`withLineNumbers()` 加 4 位右对齐行号 + 竖线；新增「复制路径与链接」行（`{repo}/blob/HEAD/{path}` 进剪贴板）。
3. **通知详情原生**：新增 `page/NotifyDetailPage.java` + `GhApi.thread`。先把标题/类型/仓库/原因/时间看清，再决定标已读；`entityPath()` 按 `subject.url` 形状分流到原生问题/合并/提交/发布页；`NotifyPage` 行点击改详情，`onShown` 重取同步已读。
4. **问题关闭 / 重开**：`GhApi.setIssueState`（`PATCH /repos/{full}/issues/{n}`）+ `IssuePage` 状态行，按钮语义取当前 state 的反面。
5. **合并请求关闭 / 重开**：`GhApi.setPullState`（`PATCH /pulls/{n}`）+ `PullPage` 状态行；**`merged_at` 非空时整块不渲染** —— 已合并的 PR 不接受 `state=open`，不给假按钮。
6. **附件删除 + 关注粉丝列表**：`GhApi.deleteAsset`（`DELETE /releases/assets/{id}`）+ `ReleasesPage` 附件行**长按**确认删除（短按复制/安装语义不变），删后强制重取并清 `shaOfApk`；新增 `page/FollowPage.java` + `GhApi.following/followers`，`UserPage` 加「关注的人 / 粉丝」。

深链：`#/ghx/notifications/{id}`、`#/ghx/user/{login}/following|followers`（新增 `NOTIFY_DETAIL / FOLLOWING / FOLLOWERS`）。

产物：`dist/6.12.6/macang-v6.12.6-native.apk` 504 953 B / sha256 `4f20223e5174b440e95bd912f7ae81446a7806c55e837f602ad12729a9124065`；CDN `https://aka.doubaocdn.com/s/vscdjOpdsv`；Release `v6.12.6`（504932086）。静态门禁 15/15，版本一致性通过。

真机验收未做（手机 USB 断连）。

## v6.12.5 — 原生 · code 116（2026-12-31）

六项一次改完：

1. **仓库代码浏览原生**：新增 `page/FilesPage.java` + `GhApi.contents`（`/repos/{full}/contents/{path}`，路径逐段编码）。文件夹在前、显示大小与短 sha，可逐层进入与返回上级；`RepoPage` 的「代码」行由 `openWeb` 改原生。
2. **文件预览原生**：新增 `page/FilePage.java` + `GhApi.contentOf`。base64 解码 → 等宽文本直显、可选中复制；解码含 NUL 判二进制，超 512 KB 或接口不返回内容时如实提示 + 网页版入口（不把乱码当内容）。
3. **新建问题原生**：新增 `page/NewIssuePage.java` + `GhApi.createIssue`。标题必填、正文可选，成功后自动进刚建好的 `IssuePage`；`IssuesPage` 顶部加「新建问题」入口，闭环成立。
4. **问题评论原生**：`IssuePage` 底部回复框 + `GhApi.addComment`。发送中锁按钮、成功后清空输入、新评论落到本地列表并就地刷新。
5. **订阅与复刻原生**：`RepoPage` 加关注行（`GET /subscription` 的 200/404 判状态，`PUT`/`DELETE` 切换）与复刻行（`POST /repos/{full}/forks`，成功直接进自己名下复刻仓）；星标/订阅/复刻三把独立门闩。
6. **Gist 详情与用户关注原生**：新增 `page/GistPage.java` + `GhApi.gist`（多文件切换 + 等宽预览，`truncated`/无内容如实提示），`GistsPage` 点击改原生；`UserPage` 加关注行（204/404 判定 + `PUT`/`DELETE`）。

防坑：`/contents` 分支路径必须逐段编码（整体编码斜杠变 `%2F` 必 404）；contents 对文件返回对象、目录返回数组，空数组 + 非根路径时探一次详情再决定进目录还是文件；深链末段带点号按 `FILE_VIEW` 直开。

深链：`#/ghx/repo/{o}/{n}/code[/path]`、`#/ghx/repo/{o}/{n}/newissue`、`#/ghx/gist/{id}`（新增 `FILES / FILE_VIEW / NEW_ISSUE / GIST_DETAIL` 四个 kind）。

产物：`dist/6.12.5/macang-v6.12.5-native.apk` 496 761 B / sha256 `5eb43fc49fba786fe86738739cf7d3d84fa0f59cf03fe22fa93873eaf1c7f4e2`；CDN `https://aka.doubaocdn.com/s/zXiRvBEUTB`；Release `v6.12.5`（504919815）。静态门禁 15/15，版本一致性通过。

真机验收未做（手机 USB 断连）。

## v6.12.4 — 原生 · code 115（2026-12-31）

六项一次改完：

1. **我的问题聚合**：新增 `page/MyIssuesPage.java` + `GhApi.myIssues`（`/issues?filter=assigned|created|mentioned`）。三种筛选 × 三种状态；返回里带 `pull_request` 的条目自动按 PR 处理，点进去是原生 `PullPage`，其余进 `IssuePage`。我的页入口。
2. **Actions 运行记录原生**：新增 `page/ActionsPage.java` + `GhApi.actionRuns`（`/actions/runs`，`workflow_runs` 解包）。结论成功/失败/取消/跳过、分支、事件、耗时（`run_started_at` → `updated_at`），成功绿、失败红。`RepoPage` 的 Actions 行不再 `openWeb`。
3. **分支列表原生**：新增 `page/BranchesPage.java` + `GhApi.branches`。默认分支先取仓库详情（缓存秒回）标「默认」，受保护标「保护」，点一条进网页版对应 ref 的代码页。
4. **标签与里程碑原生**：新增 `page/LabelsPage.java` + `GhApi.labels / milestones`。里程碑进度 `closed/total` 百分比 + 截止日；标签带自身颜色圆点（`emojiColor` 用标签 hex）。
5. **搜索历史**：`SearchPage` 记最近 10 个关键词（去重、最近在前，存 `mc-search-hist`），列表可点即再搜，另有「清空搜索历史」；脏数据当空处理，不让搜索页打不开。
6. **下拉刷新**：新增 `ui/PullRefreshLayout.java` 包住内容区。只在列表已到顶、下滑超 64dp 时才 `onInterceptTouchEvent` 接管（之前一律子 View 正常点击），抬手只触发一次；`doPullRefresh()` 对没声明 `refresh` 的页面兜底 `clearCache + rebuild`，不留「拉了没反应」的死手势。

深链：`#/ghx/myissues` 与 `repo/{o}/{n}/{actions|branches|labels}`（新增 `MY_ISSUES / ACTIONS / BRANCHES / LABELS` 四个 kind）。

产物：`dist/6.12.4/macang-v6.12.4-native.apk` 488 569 B / sha256 `43448cbdec5af69b5d974da55cd36b8a63652c8595d88f7ff9daa36c11cd2cf0`；CDN `https://aka.doubaocdn.com/s/7WZuURaNro`；Release `v6.12.4`（504916463）。静态门禁 14/14，版本一致性通过。

真机验收未做（手机 USB 断连）。

## v6.12.3 — 原生 · code 114（2026-12-31）

六项一次改完：

1. **仓库设置原生**：新增 `page/RepoSettingsPage.java` + `GhApi.patchRepo`（`PATCH /repos/{full}`）。描述、默认分支、私有/公开一次提交；归档单独一块（可再取消）；删除仓库只给网页版入口，不在原生做不可逆动作。`RepoPage` 的「设置」行不再 `openWeb`。
2. **协作者原生**：新增 `page/CollaboratorsPage.java` + `GhApi.collaborators`。权限位翻中文（管理员 / 维护 / 可推送 / 分诊 / 只读），点一位进原生 `UserPage`。加人删人仍留网页版。
3. **仓库内代码搜索原生**：新增 `page/CodeSearchPage.java` + `GhApi.codeSearch`（`/search/code?q=kw+repo:{full}`）。命中文件列表，点一条进网页版看具体行；提示里说明「小仓库可能未被索引」。
4. **代码片段（Gist）原生**：新增 `page/GistsPage.java` + `GhApi.gists`（`/gists`）。描述 / 文件表 / 公开私密 / 更新时间，我的页入口。新建与编辑留网页版。
5. **缓存管理页**：新增 `page/CachePage.java`，`Store.cacheGroups()`（按 key 前缀分组 → 条数 + 字节）与 `clearCacheGroup()`（键与时间戳一起清，不留孤儿）。可单清一块、可全清；设置页「缓存快照」行改为可点进。
6. **启动恢复**：`Page.path()` 给出可恢复 hash；宿主 `recordPath()` 每次切页记栈顶、`restoreLast()` 在 `onCreate` 恢复（只恢复原生化域，网页版域与登录页不恢复）；tab 根页会清掉记录，避免每次启动都跳回旧子页。

深链补齐：`#/ghx/gists`、`#/ghx/cache`、`repo/{o}/{n}/{settings|collaborators|search}`（`NativeRouter` 新增 `REPO_SETTINGS / COLLABORATORS / CODE_SEARCH / GISTS / CACHE` 五个 kind）。

产物：`dist/6.12.3/macang-v6.12.3-native.apk` 476 281 B / sha256 `bbb72d3935dbba1a6d7097360dcd9ebec6e042b1aafce798b165c292502c271d`；CDN `https://aka.doubaocdn.com/s/SG5SspP1lg`；Release `v6.12.3`（504914066）。静态门禁 15/15，版本一致性通过。

真机验收未做（手机 USB 断连），待办并入同一批。

## v6.12.2 — 原生 · code 113（2026-12-31）

六项一次改完（都在 v6.12.1 已经原生化之后仍留着 WebView 一跳的位置）：

1. **问题详情原生**：新增 `page/IssuePage.java` + `GhApi.issue / issueComments`。标题、状态、标签、作者、时间、正文原样（纯文本，不假渲染 Markdown）、评论（作者 + 日期 + 正文）。`IssuesPage` 点行不再 `openWeb`。
2. **合并请求详情原生**：新增 `page/PullPage.java` + `GhApi.pull / pullFiles`（`/pulls/{n}/files`）。分支从哪到哪、可合并/有冲突、`+a -d`、改动文件数、逐文件增删与状态、说明、评论（PR 与 issue 共用编号，评论走 `/issues/{n}/comments`）。
3. **提交详情原生**：新增 `page/CommitPage.java` + `GhApi.commit`。短 sha / 作者 / 日期、`stats` 合计、`files[]` 逐文件统计、多行提交说明。
4. **用户最近动态原生**：新增 `page/EventsPage.java` + `GhApi.userEvents`（`/users/{login}/events/public`）。类型翻人话：推送 / 点亮星标 / 建仓建分支建标签 / 发版 / 提问题 / 合并请求变动 / 复刻；点条目进原生仓库页。`UserPage` 增「最近动态」行。
5. **断网统一横幅 + 统一重试**：新增 `core/Net.java` 与 `ui/NetBanner.java`；宿主在顶栏下挂一条琥珀横幅，断网才显示、点击统一重试、`onResume` 与每次 `showTop/rebuild` 同步，联网立刻收起（不留空白占位）。三个详情页错误态都带「再试一次」。
6. **接口日志**：新增 `core/ApiLog.java`（环形 120 条，时间 / 方法 / 路径 / 码 / 原因，只记路径不记 query，存 SharedPreferences 单键）+ `page/LogsPage.java`；`Http.doReq` 所有非 2xx 与网络异常自动入库；设置页「接口日志」入口，可整段复制、可清空。

同时补齐深链：`repo/{o}/{n}/issue/{num}`、`/pull/{num}`、`/commit/{sha}`、`user/{login}/events` 全部进原生详情页（`NativeRouter` 新增 `ISSUE_DETAIL / PULL_DETAIL / COMMIT_DETAIL / EVENTS` 四个 kind，`NativeActivity.dispatch` 接上，入栈先压仓库页再压详情，返回分层正确）。

产物：`dist/6.12.2/macang-v6.12.2-native.apk` 468 089 B / sha256 `a21f8618e0831eec666eae3c13069a9e23b43695c8874a01b06f88b38d50affa`；CDN `https://aka.doubaocdn.com/s/0aJw4vSDlg`；Release `v6.12.2`（504909190）。静态门禁 14/14，版本一致性通过。

真机验收未做（手机 USB 断连），待办并入同一批。

## v6.12.1 — 原生 · code 112（2026-12-31）

六项一次改完：

1. **我的星标**：新增 `StarredPage`，`GhApi.starredRepos`（`GET /user/starred`）。点行进原生仓库页，页内取消星标，返回后 `onShown()` 重取，列表同步。
2. **用户主页原生**：新增 `UserPage`（`GhApi.user` 资料卡：bio / 公开仓库数 / 关注数 / 归属）+ 公开仓库列表（`GhApi.userRepos`）。搜索页用户档由「跳网页版」改为进原生主页。
3. **提交列表**：新增 `CommitsPage`（`GET /repos/{full}/commits`，30 条），短 sha + 首行信息 + 作者 + 日期；点一条看 diff（diff 渲染留 H5）。仓库页「提交」行不再 `openWeb`。
4. **合并请求**：新增 `PullsPage`（`GET /repos/{full}/pulls`），进行中 / 已关闭 / 全部三档，草稿标记与已合并状态可见；点一条看 diff。
5. **深链补齐**：`NativeRouter` 新增 `STARS / SEARCH / NOTIFY / UPDATES / USER / ISSUES / COMMITS / PULLS` 八种 kind，`NativeActivity.dispatch` 全部接上；`macang://stars|search|notifications|updates|user/{login}` 与 `repo/{o}/{n}/{issues|commits|pulls}` 均进原生，不再掉回网页版。
6. **设置页「运行状态」**：线程池实际规模与活跃数（`Http.poolInfo()`）、缓存快照条数与体积（`Store.cacheStat()`）、接口额度与重置时间（`GhApi.rateText()`）、令牌状态、本机版本与 code。

产物：`dist/6.12.1/macang-v6.12.1-native.apk` 455 801 B / sha256 `09431f724c219965b5d3bdfc1df573767a536b88d476dc171411de607de6fc1b`；CDN `https://aka.doubaocdn.com/s/KuemmapdKP`；Release `v6.12.1`（504904792）。静态门禁 11/11。

真机验收未做（手机 USB 断连），待办并入同一批。

## 码仓 v6.12.0（原生 · 2026-12-31 · code 111）
- 星标原生化：`GET /user/starred/{full}`（204 已星标 / 404 未星标）判状态，`PUT` / `DELETE` 切换，行右侧「已星标 / 未星标」；读不到就保持未知，不谎报。
- 搜索原生化：新增 `SearchPage`（仓库 / 用户两档），首页与热门的放大镜都接上；仓库点行进原生仓库页，用户点开网页版主页。原 `GhApi.searchRepos` 曾是死代码。
- 通知原生化：`NotifyPage` 取 `GET /notifications` 未读列表，点行 `PATCH /notifications/threads/{id}` 标已读 + 「全部标为已读」；我的页显示未读数。
- 问题列表原生化：`IssuesPage` 未关闭 / 全部 / 已关闭三档 + 标签 + 评论数 + 更新时间；`/issues` 里带 `pull_request` 的 PR 已剔除。
- 更新清单页 `UpdateInfoPage`：version.json 全字段摊开，并与本机包逐项比对（同 code 且同 sha 才算同一份），可复制清单 JSON、重算本机指纹、跳 Release。
- 基础设施：全 App 统一自适应线程池 `Http.pool()`（core=max(2,min(CPU,6))、max=min(CPU*2,16)、30s 回收），去掉 Http 固定 8 线程、MainActivity 固定 6 线程与桥接裸 `new Thread`。
- 修：`HttpURLConnection` 不支持 PATCH（`Invalid HTTP method`），`Http.doReq` 加反射改 `method` 字段，否则「标已读」必失败。
- 新增 `GhApi.errText`（401 令牌失效 / 403 限流或权限 / 404 无权 / 422 参数被拒 / 5xx 服务异常）与 `x-ratelimit-*` 记录，我的页「接口额度」显示剩余与重置时间。
- 产物：`dist/6.12.0/macang-v6.12.0-native.apk` 447 609 B · sha256 `56dc3912…ac3c21e`；Release `v6.12.0` 已挂包与 `.sha256`；`version.json` 指向本版。

## 码仓 v6.11.1（原生 · 2026-12-30 · code 110）
- 头部指纹覆盖度：新增 `shaCoverage() `，统计全部 Release 的 `.apk` 附件与已得指纹 → 头部「最新 v6.10.1（装 v6.11.1） · 指纹 23/23」。
- 附件弹窗给完整指纹：`apkMenu()` 读 `shaOfApk`，弹窗 body 显示 64 位 SHA-256，`setNeutralButton("复制指纹")`。
- 本机包自算指纹：`fillOwnSha()` 用 `ApplicationInfo.sourceDir` 走 `shaFile()` 现算并补进缓存，正在用的包不再空指纹。
- 状态行过长截断：6.11.0 的串被 ellipsize，改短为「最新 vX（装 vY）· 指纹 N/M」，一行显示完整。
- 数据侧：`release-index.json` 由 2 条全量回填到 23 条；不再收录 CI 误挂的旧包。
- 链路修：`apk.yml` 上传由 `dist/macang-v*.apk` 通配改为只挂 `dist/macang-v${TAG#v}.apk`；清理 10 个 Release 上误挂的 `v5.40.11`，并在其自身 Release 上原样恢复（sha256 `6c17b0e5…bd1b`）。
- 产物：`dist/6.11.1/macang-v6.11.1-native.apk` 435 321 B · sha256 `0969e584…b2f498`。

## 码仓 v6.10.1（原生 · 2026-12-30 · code 108）
- 发布清单改纯离线拼装：旧实现按版本串行 `Http.get` 每个 `.sha256`（约 20 多次请求、单次 15 s 超时），真机上几十秒无反馈；现在完全不发网络请求，只用已读到的 `release-index.json` 缓存拼装，按包名去重。
- `emitInventory` 从 3 段行改收 4 段行（`r[3]` 为 sha）；删除已成死代码的 `fetchSha`。
- 真机结果：点一下即 toast「已复制 20 个 APK，其中 17 个没挂 .sha256 所以缺指纹」。
- 产物 435 321 B · sha256 `5a3fea13…f3010f`。

## 码仓 v6.10.0（原生 · 2026-12-30 · code 107）
- 发布清单「复制（贴到钥匙箱）」入口与指纹口径首次落地，随即暴露串行请求导致的无反馈问题，v6.10.1 收口。
- 产物 435 321 B · sha256 `840c11e8…7a0a2`。

## 码仓 v6.9.0（原生 · 2026-12-30 · code 106）
- `inventoryText()` 下线，改 `copyInventory() → fetchSha() → emitInventory()` 三步：先收 `.apk` 资产，再读同版本 `<apk>.sha256` 附件（每个 <100 B），最后拼「名称 | 字节数 | SHA-256 | 下载地址」进剪贴板。
- 复制完 toast 报数：全带指纹说「已复制 N 个 APK（带指纹）」，缺的明确说「其中 M 个没挂 .sha256 所以缺指纹」。
- `.github/workflows/apk.yml`：打 tag 时生成 `<apk>.sha256` 一起 `gh release upload`，此后每版都有指纹附件。
- 上传失败回滚（6.8.0 引入）保留。

## 码仓 v6.7.0（原生 · 2026-12-30 · code 104）
- 底栏补齐第五个 tab「发布」：「仓库 / 云端 / 热门 / 发布 / 我的」，一行一个仓库 → 点行进该仓库原生发布页。
- 发布 tab 为同级根页：无返回箭头，tab 之间只切页不叠层级，返回键不弹根页。
- 修顶栏副标题被裁：`TopBar.setTitle/setSub/setBack` 由只 `invalidate()` 改为 `requestLayout()` 重新量高。
- 产物 431 225 B · sha256 `e5881a2b…701fa468`。

## 码仓 v6.6.0（原生 · 2026-12-30 · code 103）
- 「刷新即清缓存」收敛到一处：`NativeActivity.dispatchAction` 收到 `refresh` 时统一 `store.clearCache()` 再交当前页，新增页面自动获得该能力。
- 新增原生「发布与安装包」页 `ReleasesHubPage`：「我的」页入口 → 我的 33 个仓库（含复刻，私有有标注）→ 点行进原生发布页。
- 「我的」页支持刷新（右上 ⟳ 重拉账号信息）。
- 产物 431 225 B · sha256 `f7a71d62…471245bf1`。

## 码仓 v6.5.0（原生 · 2026-12-30 · code 102）
- 发布页版本对比改语义化：逐段数字比大小，`6.5.0` 与 `6.50` 不再误判；状态文案「最新 · 可升级 / 比本机新 / 最新 · 正在用 / 正在用」。
- 点发布卡片标题行直接看更新说明（原生弹窗 + 复制说明），不用跳浏览器。
- 刷新即清缓存扩展到详情页（仓库详情、发布页刷新先清缓存再拉，首次进入仍缓存秒开）。
- 产物 431 225 B · sha256 `a1e26463…f310890`。

> 6.0.0–6.4.0 / 6.8.0 三个版本的本地无独立说明文档，内容以各自 GitHub Release 与 `dist/<ver>/` 产物为准，此处不臆补。

## v6.2.0 · 2026-12-30 · 稳定性版（code 99）

### 修（真机必现缺陷）
- **点底栏切 tab 必崩**：`IllegalStateException: The specified child already has a parent`（`showTop:136 ← open:123 ← switchTab:200`）。根因 `Page.build()` 返回字段 `scroll`，`build()` 尾部 `load()` 命中缓存时同步回调 → `host.rebuild()` → 再进 `build()` 改写字段并挂载，外层 `showTop` 又 addView 同一视图。
  - 三处一并改：① Home/Cloud/Trend/Org 的 `build()` 返回本地变量 `sv`；② `GhApi` 全部缓存早回调改 `Handler.post` 异步；③ `showTop`/`rebuild` addView 前若 `getParent()!=null` 先 `removeView`。
- **「热门」列表恒空**：搜索 API 返回 `{total_count,items}`，原走 `getList()`（顶层数组解析）→ 0 条。改 `trending()` 直接 `Http.get` + `srItems()`。
- **热门失败无限重试环**：`fail()` 未置 `loaded=true`，`rebuild→build→load→fail→rebuild` 死循环。已修。
- **首页首次点分组头偶发不生效**：随缓存回调异步化一并消失（冷启后第一次点即展开，真机复测通过）。

### 功能（随 6.1.0 一并交付）
- `LineIcon` 线稿图标库（20+ 几何键），全站 emoji 图标换线稿
- 云端：`CloudPage`/`OrgPage` 真实组织与协作仓库取数 + 空态说明
- 热门：`TrendPage` 真实趋势榜（50 条，按星标降序）
- 自更新：`Updater` 拉 version.json → 比 code → 下载 → sha256 → 交安装器
- 建仓：`NewRepoPage` 原生表单；上传发布：`NewReleasePage` 建 Release + 流式上传附件

### 真机验收（Redmi Note 12 Turbo / Android 15）
- 自更新全链路实测：App 内「检查更新」→ 发现 v6.2.0（code 99）→ 下载并安装 → 系统安装器显示「6.1.0 -> 6.2.0，安装来源：码仓」→ 安装成功，`versionCode=99 / 6.2.0`
- 冷启 → 首次点「我建立的（8）」立即展开（收起 ▲ + 8 行）
- 冷启 → 点「热门」不崩，50 条真实数据；云端/仓库/仓库/我的连续切换不崩，crash buffer 无 FATAL

## v5.40.11 (2026-12-30 · code 94)

- 删除 `jszip@3.10.1` 同步外链：全文件 12 189 行 `JSZip(` 命中 **0 次**，是纯死依赖，却每版跟着首屏加载，且外网不可达时会阻塞其后所有脚本解析
- 字体 CSS 改非阻塞：`<link … media="print" onload="this.media='all';this.onload=null">`，Noto Sans SC 照常加载，加载失败/超时不再挡住首屏渲染
- **纠错**：`assets/trdict.js`(114 254 B) / `trpage.js`(19 177 B) 并非死资源，由 `WebPageActivity` 第 199–221 行 `readAsset` 注入用于应用内网页中文化，本版保留，包体未因此缩小
- 净变化：`zh-github.html` 770 473 → 770 443 B；三端 md5 `f75ef2c6387f5a4c2ea78c83f61bdd86` 逐字节一致
- 回归 t89 32 / t90 23 / t91 25 / t92 15 / t93 23 = **118 条全绿**；版本一致性 APP_VER = Manifest = dist APK（5.40.11 / 94）通过
- 签名沿用同一密钥（SHA-256 `bc5dbb76…e7f7`），覆盖安装不与历史冲突
- 附带入库（不进安装包）：`项目工程/码仓/storage-schema.json`（48 固定键 + 22 前缀族，36 项 must 迁移）、`route-map.json`（46 路由，原生 29 / 留 H5 17）、`原生第1期-底座设计.md`、`原生安卓可行性分析.md`

## v5.40.10 (2026-12-29 · code 93)

- 深链真正的根因是竞态：首页 `renderHome` 还在 await 网络时 hash 已被注入成 `#/ghx/repo/...`，`paintHome` 回来后无条件写 `#app`，把已渲染的仓库页整页盖掉（标题是仓库名、内容是仓库列表）
- 新增 `homeHashOK()` 守卫：`paintHome` / `renderHome` 首行判断当前 hash 是否仍是首页，不是则直接返回，不写任何 DOM
- 深链注入同值 hash 时手动派发 `HashChangeEvent`（不支持降级 `Event`）；页面未就绪仍走 `pendingJs` 在 onPageFinished 补发
- **误触收口**：`归档全部复刻（N）` / `已归档（N）` 从排序条右侧整条移除，搬进首页「操作」组做整行热区；分组头右侧「展开/收起」独立 44px 热区（真机两入口垂直相距约 890 CSS px）
- 打开 WebView 远程调试（`setWebContentsDebuggingEnabled`），真机可 `adb forward` + CDP 直接读 DOM / `__JSE` / hash，坐标与手势不再靠猜
- 路由层异常写入 `__JSE`；诊断页「运行状态」新增深链一行
- 真机实测（Redmi Note 12 Turbo / Android 15）：深链冷启进 `A-9420/zh-github` 仓库页、`__JSE` 为空；分组展开/收起生效；归档入口 onclick 正常；排序条无危险按钮
- t93 扩到 23 条断言；t89 32 / t90 23 / t91 25 / t92 15 全绿；三端 html 逐字节一致

## v5.40.9 (2026-12-29 · code 92)

- 首页排序条不再挂「归档全部复刻（N）」与「🗄 已归档（N）」：真机上它贴在第一个分组头的「展开」旁边，点「展开」撞出批量归档确认框（已多次取消、未执行）
- 两个入口搬进首页「操作」组，做成整行 44px 热区，副标题注明「二次确认后才执行 · 把复刻仓库设为只读」；二次确认与 ghArchiveMany 调用链不变
- 分组头右侧「展开/收起」独立热区：`min-width:52px` / `min-height:44px` / 左侧留 16px，不再与标题和相邻按钮粘连
- 深链 `macang://repo/...` 修复：同值 hash 赋值不触发 `hashchange` 导致「标题变了、内容不动」，改为同值时手动派发 `HashChangeEvent`（失败降级 `Event`），页面未就绪仍走 `pendingJs` 在 onPageFinished 补发
- 路由层异常不再静默：`gxTry` 的 catch 写入 `window.__JSE`（`route: xxx`），记录 `window.__routeLast`
- 诊断页「运行状态」新增深链一行：本次收到的 hash / 注入次数 / 最近一次路由
- t93 新增 19 条断言；t89 32 / t90 23 / t91 25 / t92 15 全绿；三端 html 逐字节一致

## v5.40.8 (2026-12-29 · code 91)

- 新增 `window.__JSE` 全局 JS 错误收集：window error（捕获阶段）+ unhandledrejection，最多 30 条，记录 `文件:行:列`
- 诊断页新增「最近 JS 报错」区块：可一键复制全部、可清空后复现
- `failBar` 的「刷新失败」文案追加最近一条错误位置，界面直接看得到崩在哪一行
- `#gxRef` / `#gxSort` / `#gxPack` / `#gxFind` / `#gxIssueState` 裸绑定全部改为先取元素再绑，元素缺失不再中断整页渲染
- t92 新增 15 条断言；t90 23 / t89 32 / t91 25 全绿

## v5.40.7 (2026-12-29 · code 90)

- 附件行按钮 30px→40px 高、最小宽 34→52px；`.row.asset` 整行可点，轻点行身转给主按钮（APK=装 / 其他=下载），点按钮本身不被行身吞掉
- 行内 🗑 移除，改长按 0.55 秒出「复制链接 / 下载 / 删除」菜单；长按后的 click 被 `data-long` 抑制，删除仍需二次确认
- 分组头 `min-height:44px`，移动端 `.tab` 44px，卡片内 `.panel .btn-sm` 40px
- 「装」点击即 `disabled` + 文案「…」，6 秒防连点
- 发布页顶部新增一致性状态行：一致/不一致/清单缺失三种文案，不一致时直接指认该装哪一条
- t91 点按热区回归 25 条新增；t90 23 / t89 32 全绿；三端 html 逐字节一致

## v5.40.6 (2026-12-29 · code 89)

- 版本清单加 60 秒时效：`window.__mfT`，过期或为空即重取，取失败保留旧值继续渲染
- 下拉刷新（`refreshNow`）与上传成功都显式作废清单快照，刚发版立刻回来看也能识别新包
- 附件名不再和清单名硬相等：`normApk()` 去品牌前缀（码仓-/macang-）、去 v、去 .apk 后比对，另加清单 apk 短链末段兜底、版本号前缀兜底
- 命中官方最新包的附件优先用 Release 自身的 `browser_download_url`，取不到才回退清单 CDN 短链
- 发布行新增「最新」「正在用」角标，一眼分辨哪个是官方最新包
- 「装」按钮自带 `data-iver`（归属版本），同版本确认不再依赖全局清单是否新鲜
- 无下载地址的 APK 附件不再渲染「装」，只留 🔗，避免点了才报错
- 回归：t90 23 条 / t89 32 条全绿，guard 0 错误

## v5.40.5 (2026-12-29 · code 88)

- 发布页「装」按钮点了没反应：改为渲染时预取版本清单（Promise.race 3.5s），点击纯本地执行
- 下载地址/字节数/sha256 渲染时写入 `data-iurl` / `data-isize` / `data-ish`
- 点击第一步 `toast('开始下载安装包…')`，异常不再静默吞掉
- APK 行按钮由 4 个收敛为 3 个（🔗 装 🗑），文件名回到单行
- `.row.asset .t1.wrap2` 强制单行省略，不再在字母中间硬断
- t90 18 条断言（新增 3 条）、t89 32 条、guard 0 错误;三端 html 逐字节一致

# CHANGELOG

格式：一行一版，写「用户能感知的变化」。详情见 `docs/<版本>-说明.md`。

## 5.40.1 — 2026-12-29（刷新提示统一版，code 84）

- 修掉真机验收抓到的漏改：下拉刷新还在用旧文案「已清缓存并刷新」，与另两个入口不一致
- 刷新提示收敛成唯一文案源 `purgeToastText()`：下拉 / 命令面板「刷新当前页」/ Ctrl+R 三处同一句「已清 N 项 · X KB · 正在刷新」
- 下拉刷新改为等 `refreshNow` 返回后取真实条数与体积，不再先弹旧提示

## 5.40.0 — 2026-12-29（刷新清缓存补全版，code 83）

- 页面缓存名单收敛成唯一真源：刷新清的、存储页显示的、自动瘦身管的是同一张表（原来只有 5 个前缀，漏了 `readme:`、`macang-rc:`、`macang-seen:`、`macang-gists:`、`macang-gist:`）
- Android 侧新增 `AndroidBridge.clearWebCache()`：刷新时连 WebView 的图片/字体缓存一起清，清完图片是真重下，不再读本地
- 刷新提示给实数：`已清 N 项 · X KB · 正在刷新`，不再只说“已清 7 条”
- 刷新不清滚动位置：清完缓存重画后停在原处（原来会弹回顶部，容易被当成整页重载）
- 仓库分组「我建立的 / 私有 / 公开 / 已归档」默认收起；点开的展开态只活在本次运行，不落盘，重启一律回到收起
- 存储与缓存页归类同源：不再把刷新能清的键算成“界面偏好”

## 5.39.0 — 2026-12-25（发布安全版，code 82）

- 签名换成专属发布证书：`CN=MaCang, OU=Release, O=MaCang, L=Chongqing, C=CN`，RSA 4096，有效期至 2051
- 私钥只存仓库 Secrets（`KEYSTORE_B64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` / `KEY_PASSWORD`），写入后连仓库主人也无法读回明文
- 公开仓库里不再保留任何 keystore 文件（原 `tools/debug.keystore` 已移除）
- CI 签名熔断：产物指纹若仍是调试证书 `961ac9d9…`，构建直接失败，不允许把调试签名的包发出去
- ⚠️ 签名已变：本版安装前必须卸载旧版（v5.38.0 及以前），v5.39.0 起才能正常覆盖升级

## 5.38.0 — 2026-12-25（功能版，code 81）

- 新增「每次刷新先清缓存」：下拉刷新 / 命令面板「刷新当前页」/ 电脑端 ⌘R(Ctrl+R) 三个入口统一走 `refreshNow()`，先删本页浏览缓存再重画，不再出现「刷新了还是旧内容」
- 清的范围只有浏览缓存（仓库元信息、文件内容、列表、评论串、首页仓库列表），令牌、草稿、翻译方言库、本地仓库、偏好设置一律不动
- 「我的 → 每次刷新先清缓存」可一键开关，默认开启；关闭后刷新保留缓存、翻页更快
- 修复：命令面板「刷新当前页」和 ⌘R 以前只重画不失效缓存（等于假刷新），现在会真正清缓存
- 构建：GitHub Actions 自带签名（内置标准 debug 证书 `961ac9d9…`），产物与本地构建逐条目一致

## 5.37.0 — 2026-12-23（功能版，code 80）

- 被动句还原：`is/was/has been + 过去分词` → 「已X」「未X」，不再出现「文件是恢复」「请求左」
- 句尾状语前置：`for this repository` → 「此仓库的X」，`by a push event` → 「由推送事件，X」
- 复合词：`self-hosted` → 自托管、`read-write` → 读写
- 词库 3611 → 4627 词、短语 344 → 717 条；术语统一 owner/profile/scope/plan/usage/readme/issue/assignee
- 数字时间：2 days ago → 2 天前、30 days → 30 天
- 覆盖率：命中率 <0.25 时按 `,`/`;`/`and` 逐块降级照译；标点保护降到子句级
- 白名单：`@用户`、`owner/repo`、反引号、版本号原样保留
- 应用内网页：`trpage.js` 同步全部规则，新增 shadowRoot 与同源 iframe 遍历
- 联网翻译：8 秒硬超时、>500 字切片、空手 250ms 重试、整批 6 秒预算
- 修复：驼峰标识符（`getUserById`）不再逐词拆译；本地零汉字时返回空以回落联网
- 回归 72 → 76 例，全通过；电脑版使用说明同步为 v5.37 文案
- 工程门禁整改（G1）：新增 `AGENTS.md`、`CHANGELOG.md`、`tests/`、`backups/`、`dist/`、`archive/`、`docs/`、`package.json`
  - 门禁口径：阻塞 4 → 0，通过 12 → 13 · 告警 5 → 4
  - 归档：114 个 `.bak` → `backups/legacy/`；根目录 227 个历史产物 → `archive/`；本版四产物 → `dist/v5.37.0/`
  - 基线：`backups/v5.37.0-baseline/`（主程序 + trdict/trpage + Manifest + version/manifest/update + `baseline.json` 校验值）
  - 新脚本：`tools/check-version.sh`（五处版本 + 三处副本 cmp）、`tests/smoke.sh`、`tests/gate.sh`、`tools/guard.js` 备份检查改为认基线
  - 修复归档误伤：用例共用 harness `mk.py` 曾被误归档，已归位（技术债 T11）
  - 修复测试端口冲突：29 个用例写死 8899 且各自起服务，并发时互相抢端口、互相 kill，产生成批 `Page.goto Timeout` 假失败；统一改为「8899 有服务就复用、没有才静默自起」，`regress.sh` 每例前确保服务存活并默认串行（技术债 T13）；t39–t42 改用独立端口 8891–8894
  - 新增 `LICENSE`（专有软件声明，覆盖源码与产物分发口径）＋ `tools/check-baseline.sh`（基线恢复演练，4/4 文件 sha256 一致），接入 `tests/gate.sh`
  - 工程规范 v2 复跑（2026-12-23 晚）：新增 `docs/基准值表.md`（断点/字号/控件尺寸/双端配色，三端同源只认源端原值）、`tools/guard.js` 输出改走 stdout（发布态零 console 调用）、t56 假令牌改片段拼接（源码不再出现可被密钥扫描命中的整串）
  - 门禁复检：通过 18 · 告警 4 · 阻塞 0（余 4 项：单文件架构 4 个、测试夹具本地回环、两项人工）
  - 回归实测：全量 76 例串行一次跑通「76 通过 / 0 失败」，无重跑兜底、无假失败

## 5.36.0 — 2026-12-23（功能版，code 79）

- 中文全角标点：`,`→`，`、`?`→`？`、句末 `.`→`。`（代码/链接/路径/千分位不动）
- 叠字与连续标点清理：`已已`→`已`、`是已归档`→`已归档`、`，和`→`，且`
- 长句闸门：主句超 18 词不做状语前置，长句不再被搅乱
- 词义修正 `archived`→归档、`restored`→恢复；短语 323→344，词库 3611 词
- 回归 70 → 72 例全通过

## 5.35.0 — 2026-12-23（功能版，code 78）

- 中文语序：句尾 `after/before/during/until/without/since` 状语提到句首
- 句首从属连词从句单独成句（`After you've performed X, …` → 「在你已执行 X 之后，…」）
- 句尾 `because` / `so that` 译成因果、目的；翻不动回退直译顺序
- 抽出公共段 `trWordsCore` / `trOkPart`；短语 308→323，回归 70 例全通过

## 5.34.0 — 2026-12-23（功能版，code 77）

- 中英混排（「提示: 你在 sudo mode. After you've…」）只翻英文片段，中文原样保留
- 逐句判定，一句没命中不再拖垮整段；阈值 0.34 → 0.25 并加降级
- 应用内网页引擎接入同一套词库与规则；词库 3600 词 / 308 短语，回归 68 例

## 5.33.0 — 2026-12-23（功能版，code 76）

- 中文化扩到 32 个视图；`WebPageActivity` 注入 `trdict.js` / `trpage.js`，实现「在码仓内打开的 GitHub 网页」中文化
- 标题栏「中/原」切换

## 5.32.0 及更早

历史版本说明见 `docs/5.7.0-验证说明.md` … `docs/5.32.0-验证说明.md`，产物在 `archive/`。要点：仓库/文件/搜索/PR/Issue/Release/Gist、分屏与抽屉、深色配色、自更新、令牌加密、断点续传、缓存秒开。

## v6.0.2 · 2026-12-30 · 原生壳首发（code 97）

- 同一安装包内新增纯 Java、零第三方依赖、全 Canvas 自绘的原生壳 `NativeActivity`，作默认入口；H5 版 `MainActivity` 原样保留作兜底，深链单点接收、原生接不了转 H5
- 原生六页接管：仓库列表（头部信息行 / 排序条四键 / 双分组 / 操作组）、仓库详情、发布页（版本头 + 最新·当前安装角标 + 附件复制直链）、我的、外观与主题、登录；代码浏览 / 提交 / 问题 / 合并 / 富文本 / 网页预览永久留在 H5
- 修：分组头「展开」原本只有右侧 62×28dp 胶囊热区能点，落点稍偏即失效（"手都点软了"根因）→ 整行都是热区
- 修：设置页 6 套强调色色板全是白点 → 新增 `RowItem.emojiColor`，按 `Theme.accentColorOf(i)` 真实上色
- 修：底栏「热门」图标是月牙叶、与顶栏主题月亮撞脸 → 改为三根递增热度柱
- 修：两行副标题跳字（"仓库管…"接"理、本地文件…"）→ 按字宽二分求首行最长前缀，剩余整段进次行
- 修（沿自 6.0.0）：`Http` 回调统一切主线程；`CrashGuard` 未捕获异常落 `files/native-crash.log`
- 全量滚动容器关闭滚动条与过滚动阴影
- 真机实测 9 项全通过（首页 / 分组展开 / 详情 / 发布页 / 深色 / 我的 / 设置 / H5 兜底 / 深链冷启），`logcat -b crash` 空

## v6.10.1 · 2026-12-30 · 发布清单离线化（code 108）

- 修：点「复制发布清单（贴到钥匙箱）」没反应 —— 旧实现串行拉 20 多个 `.sha256`（单次 15s 超时），手机端几十秒无反馈；改为纯用 `release-index.json` 缓存拼装 + 按包名去重，点一下即出「已复制 20 个 APK」
- `emitInventory` 改为 4 段行（sha 在第 4 段），删死代码 `fetchSha`
- 钥匙箱 v3.6.1：`importReleasesPaste()` 弹窗打开即读系统剪贴板（此前框里的样例只是 hint，用户必须长按手粘）
- 钥匙箱「已发布的包」默认 6 条 + 「展开全部 N 个 ›」，新的在上，展开态不落盘
- 口令保险箱维持「纯别名行 → 点别名进子界面」形态，已发布包全部锁在私钥详情内

## v6.11.1 · 2026-12-30 · 指纹全覆盖 + CI 附件纠偏（code 110）

- 发布页头部显示指纹覆盖度（`指纹 23/23`），缺的包一眼看出
- 点 APK 附件行弹窗直接给完整 SHA-256 并多一个「复制指纹」
- `fillOwnSha()`：本机正在用的 APK 用 `sourceDir` 现算 SHA-256 补进缓存
- 6.11.0 的状态行过长被截断 → 6.11.1 改短为「最新 vX（装 vY）· 指纹 N/M」
- `release-index.json` 全量回填 23 个版本指纹（原仅 2 条）
- 钥匙箱 3.7.0：已发布包列表指纹改短码，无指纹行写「缺指纹 · 点开可补」
- 修 `apk.yml`：`dist/macang-v*.apk` 通配把遗留旧包挂到每个 Release → 只挂本次 tag 的包；清掉 10 个 Release 上的误挂附件并恢复 v5.40.11 自身附件

## v6.12.24 · 2026-12-31 · 真机 v6.12.23 五缺陷一次修完（code 135）

- 修（真机 D5，最严重）：`macang://ghx/repo/{owner}/{name}[/code|/issues|/releases|…]` 被解析成 `owner=repo / name={owner}` → 判 `WEB` 交回 H5 壳，真机 18 条 repo 深链全部白屏；`NativeRouter.parseHash()` 先把 `ghx|hash` 命名空间归一（12 个二级名），再给 `notifications/{id}`、`org/{org}/members|teams[/slug]` 补分支
- 修（真机 D2）：`RowItem` 是 Canvas 自绘、无 `contentDescription`，TalkBack 读不出、`uiautomator dump` 也取不到行；`set()` 后与绘制前统一拼「标题，副标题，右值」写进描述
- 修（真机 D3）：H5 兜底壳 `MainActivity` 补 `launchMode="singleTask"`；原来每条未命中深链新起一个 WebView 实例各抢固定端口，20 条就出「本机端口被占用」+ 白屏（云端那轮 259 实例 ANR 同源）
- 修（真机 D4）：`StatusPage` 把 `rateResetAt`（毫秒）按秒减 `currentTimeMillis()/1000`，差值 1.79e12 → 「29948641490 分钟后重置」；统一毫秒计算，`hhmm()` 入参改毫秒
- 修（真机 D1）：`/user/packages` 不带 `package_type` 被 GitHub 422 拒；改为 container/npm/maven/nuget/rubygems/docker 六类逐个拉 + 按 `html_url` 去重，单类型 404 视作空、六类全失败才报首个错误
- 真机复验：卸载清数据 → 全新装 6.12.24/135，冷启动 357 ms，登录成功；20/20 深链落原生、五页面 dump 有行、20 条兜底深链单实例无端口 toast、额度页「47 分钟后重置（20:11）」；包管理 422 已消失（当场遇真实限流 403，列表渲染待额度恢复补拍，记 T19）
- 文档：新增 `docs/真机验收报告-v6.12.23.md`、`docs/v6.12.24-说明.md`；台账排期回填、技术债 T15/T19 更新

## v6.12.25 · 2026-12-31 · 包列表死循环根因 + H5 壳兜底 + 无障碍第二轮（code 136）

- 修（真机 D6）：v6.12.24 修掉 422 后，包管理**永远停在「正在取包列表…」**——`build()` 把「还没取过」和「取过了是空的」当成同一状态，空结果 → rebuild → 再自动 load，六类请求无限重拉（真机 33 秒仍在转）。加 `loaded` 标记只在首进自动取一次，空态给文案 + 显式「重新取一次」
- 新：包列表按 package_type 分组（容器镜像 / npm / Maven / NuGet / RubyGems / Docker），单类型失败只在该组点名，不再「六类全挂才报错」
- 修（真机 H5 白屏）：`MainActivity` 加载完 3 秒量 `body.innerText`，低于 20 字盖原生兜底页（「进入原生界面」+「重试网页壳」）；`onReceivedError` 命中 `127.0.0.1` 同样兜底
- 修（版本号两套）：网页 `APP_VER` 改由 `AndroidBridge.versionName()` 注入原生版本，不再自报 5.40.11 去和 6.x 比；真机网页「我的」显示 6.12.25
- 无障碍第二轮：底部导航 / 顶栏（均为 Canvas 自绘单 View）拼 `contentDescription`，真机 dump 可读
- 新：`getList` 前置额度闸——`x-ratelimit-remaining` 为 0 且未到 reset 时直接给「额度已用尽，HH:MM 恢复」，不再空发注定 403 的请求
- 真机复验（`bce0ea8e`）：卸载清数据 → 6.12.25/136 冷启动 359 ms；空态不再转圈、导航描述可读、网页版本号 6.12.25、8/8 深链落原生、8 条未命中单实例无端口 toast；H5 守卫未误报（真触发分支未复现，如实标未验）
- T19 闭环：包列表补拍完成（`docs/v6.12.25-说明.md`）
