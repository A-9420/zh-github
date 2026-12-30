## 钥匙箱 v3.8.2 · 2026-12-30 · （code 39）签名完成的包可直接安装

- **3.8.0 启动即崩（已修）**：`OutProvider` 原本在业务 dex 里，系统实例化 ContentProvider 的时机拿不到内存加载的业务 dex → `ClassNotFoundException` 秒退。改为放进壳 `classes.dex`（`shellsrc/com/macang/keyvault/OutProvider.java`），业务侧只用 URI 字符串。
- **点「直接安装」只回「没有权限安装」（已修）**：补 `REQUEST_INSTALL_PACKAGES`；未授权时前置检查并跳「安装未知应用」授权页，回来再点即拉起系统安装器（真机实测安装器显示「3.8.2 -> 3.7.0，安装来源：码仓钥匙箱」）。
- 待签 APK 显示名改真实文件名（不再 `document:84296`），文件名清洗非法字符；「另存为」默认落 `下载 / Download`。
- 产物 119 339 B，sha256 `7b70dc80…c843`，直链 https://aka.doubaocdn.com/s/LVWaUmQ34X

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
