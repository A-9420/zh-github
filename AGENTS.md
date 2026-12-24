# AGENTS.md — 项目上下文协议

> 新开任务先读本文件，再读 `docs/技术栈.md`，再读当前版本说明（`docs/<版本>-说明.md`），最后看源码。
> 中文、单文件、高频迭代：任何"顺手重构"都不在本项目范围内。

## 1. 项目

- **项目名**：码仓（`com.macang.app`）
- **一句话定义**：全中文的 GitHub 安卓客户端，并把「在码仓内打开的 GitHub 网页」实时中文化；同一份程序另有电脑版。
- **当前版本**：5.37.0（versionCode 80）
- **交付形态**：APK（签名后直链 + 蓝奏云）+ 电脑版 zip（解压双击 `启动码仓.bat`）+ 在线版网页 + 源码包 + 文档包

## 2. 技术栈与构建

| 项 | 取值 |
|---|---|
| 主程序 | 单文件 `zh-github.html`（约 748 KB / 11856 行，纯原生 JS + CSS，无框架、无构建工具） |
| 安卓壳 | 原生 Java（`android-app/src/com/macang/app/`），WebView 载入 `assets/index.html` |
| 网页中文化 | `android-app/assets/trpage.js`（注入 WebView）+ `trdict.js`（词库，由 `tools/make-trdict.py` 从主程序导出） |
| 构建 | `bash /home/user/.doubao/agent_mode/workspace/.user_skills/apk-build-script/scripts/build-apk.sh android-app -o <out.apk> --min-api 24 --target 34`（先 `source /home/user/.local/opt/apk-toolchain/env.sh`） |
| 外部依赖 | **无**。不引 npm/CDN 运行时依赖；词库与脚本全部内联或随包 |
| 运行基线 | Android 7.0+（minSdk 24）、targetSdk 34；电脑版为 Chromium/Edge 内核 |
| 签名 | 固定证书，SHA-256 `961ac9d934239f9f37e7d1e995287f35897bb2eec80c69db42d0ba382441262c` |

## 3. 目录地图

| 目录 | 放什么 | 禁止 |
|---|---|---|
| 根 `zh-github.html` | 唯一主程序源码 | 不得另存副本当源码 |
| `android-app/` | 安卓工程：`assets/`（index.html、trpage.js、trdict.js）、`src/`、`AndroidManifest.xml` | `assets/index.html` 必须是主程序的拷贝，不许单独改 |
| `pc/` | 电脑版：`码仓-电脑版.html`（主程序拷贝）、`启动码仓.bat`、`使用说明.txt` | 同上，不许单独改 html |
| `tools/` | 构建与校验脚本：`regress.sh`、`make-trdict.py`、`guard.js`、`check-version.sh`、`check-baseline.sh` | 不许放产物 |
| `.tmptest/` | 回归用例本体 `tNN.py`（76 例） | 不属于源码，不许被引入主程序 |
| `tests/` | 门禁与冒烟入口（`gate.sh`、`smoke.sh`、`README.md`） | 只做入口，不复制用例 |
| `tools/static-server.py` | 回归用多线程静态服务（替代单线程 `http.server`） | 不许当生产服务器用 |
| `docs/` | 每版说明与验证说明、技术栈、技术债、需求澄清 | 状态只写实测结果 |
| `dist/<版本>/` | 当前版四产物（apk / pc zip / src zip / docs zip） | 不放中间产物 |
| `archive/` | 历史版本产物（只读，供回溯） | 不再改动 |
| `backups/` | `legacy/`（历史 .bak）+ `<版本>-baseline/`（可恢复基线，含 `baseline.json`） | 基线目录内文件不得改动 |
| `screens/` | 截图证据 | 不参与打包 |

## 4. 当前状态

- **已完成**：v5.37.0 —— 被动句还原、句尾状语前置、复合词、词库 4627 词 / 717 短语、逐块降级、子句级全角标点、白名单、联网 8 秒超时与切片、应用内网页 shadowRoot/iframe 遍历；**G1 门禁整改收口：通过 13 · 告警 4 · 阻塞 0；全量 76 例串行一次跑通（76 通过 / 0 失败）；基线恢复演练 4/4 文件 sha256 一致**。
- **进行中**：无。
- **待办**：词库继续扩到 6000 词；长句断句误切抽检；`trdict.js` 体积闸门（>120 KB 告警）；用例接 `MACANG_PORT` 以恢复并发。
- **已知问题**（见 `docs/技术债.md`）：词对词直译生硬；等宽区域英文命令行可能被轻译；纯日期保持原文；单文件 11856 行不拆。

## 5. 硬规则（本项目不可动）

1. **先定标准再动手**：方向、范围、验收没定不写代码。
2. **动代码前先备份干净版本**：`cp zh-github.html backups/<版本>-baseline/` 之后再改；改错用基线重建，成功后再备份，循环保持源码干净。
3. **一次定位到底**：定位/审计/修 bug 必须把整条链路扫完，先把清单列全再动手，禁止逐点推进。
4. **三处副本必须同源**：改完 `zh-github.html` 必须同步 `android-app/assets/index.html` 与 `pc/码仓-电脑版.html`（`cmp` 通过才算完成）。
5. **词库只能生成，不能手改**：`android-app/assets/trdict.js` 由 `python3 tools/make-trdict.py` 从主程序导出，`--check` 必须一致。
6. **装包验证先卸载旧版清数据**，再全新安装。
7. **不擅自扩大范围**：顺手发现的问题记 `docs/技术债.md` 并上报，不偷偷改。
8. **只报实测结论**：没跑通不说完成，没验证不说修复。
9. **交付闭环**：APK + 电脑版 zip + 验证说明三件套；产物进 `dist/<版本>/`，命名含版本号。
10. **不引外部浏览器打开产物**，不内置他人 OAuth `client_id`，不降级成「只出本地 html 不发布」。
11. **回归串行跑**：`bash tests/smoke.sh` 默认 `JOBS=1`；用例端口不许再新写死 8899（新用例必须用 `MACANG_PORT` 或自选空闲端口）。

## 6. 每轮任务收尾（逐项打勾，缺一项不算完）

- [ ] `bash tests/gate.sh` 无阻塞
- [ ] `bash tests/smoke.sh` 全量通过（或本次改动的子集通过 + 说明未跑原因）
- [ ] `bash tools/check-version.sh` 四处版本一致、三处副本同源
- [ ] `bash tools/check-baseline.sh` 基线恢复演练通过（4/4 文件 sha256 一致）
- [ ] 源码清洁：无新增 .bak/.tmp、无调试输出进主程序、无硬编码本地路径
- [ ] 版本号已递增，`CHANGELOG.md` 已写一行
- [ ] `docs/<版本>-说明.md` 与 `docs/<版本>-验证说明.md` 已写
- [ ] 产物进 `dist/<版本>/`，sha256 已记入 `manifest.json`
- [ ] `backups/<新版本>-baseline/` 已建立
- [ ] 本文件「当前状态」已更新

## 7. 交付闭环

| 环节 | 本项目做法 |
|---|---|
| 构建 | 固定脚本 `build-apk.sh`，不手工改包 |
| 版本号 | 版本位：修复→第三位，功能→第二位；versionCode 逐版 +1 |
| 签名校验 | `apksigner` + 固定证书 SHA-256 比对 |
| 包内一致性 | `unzip -p apk assets/index.html`、`assets/trdict.js` 与源码 md5 比对 |
| 安装验证 | 卸载旧版 → `pm clear com.macang.app` → 全新安装 → 登录/仓库/文件/中文化四条路径 |
| 托管 | APK/zip 走 `FileBatchUpload` 取直链（回读 sha 校验）→ 蓝奏云按版本建目录 → 在线版 `lark-cli apps +deploy` 轮询到 `finished` |
| 记录 | `update.json`（App 自更新读取）、`manifest.json`（全量事实）、GitHub `A-9420/zh-github` 根两文件同步 |
