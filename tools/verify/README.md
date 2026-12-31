# 真机验收矩阵（Windows / adb）

一条命令把「装包 → 冷启动 → 逐页截图 → 深链矩阵 → 焦点判定」跑完，结论以退出码给出。

## 前置

- Android SDK（`adb.exe` 在 `platform-tools` 下），默认读环境变量 `ANDROID_SDK`，没有则用 `D:\KotlinDev\android-sdk`
- 手机已连上并授权：`adb devices` 能看到设备
- 装机前先清数据（硬规则）：脚本默认 `adb uninstall` 再 `install -r -g`

## 用法

```powershell
# 最小用法：用当前唯一在线设备
pwsh -File tools\verify\matrix.ps1 -Apk C:\path\macang-v6.12.26-native.apk -Out C:\tmp\evidence

# 多设备时指定序列号
pwsh -File tools\verify\matrix.ps1 -Apk ... -Out ... -Serial bce0ea8e

# 只跑深链，不装包（包已装好）
pwsh -File tools\verify\matrix.ps1 -Apk ... -Out ... -SkipInstall
```

## 产出

- `NN-<route>.png`：每条路由一张图，序号即执行顺序
- `focus.txt`：每行「路由 → 焦点 Activity」，`H5` 表示没落原生（深链接不住）
- `summary.txt`：落原生 / 落 H5 / 失败 的计数
- 退出码：`0` 全部落原生；`2` 有路由落到 H5 或失败；`1` 前置条件不满足（无设备/无 APK）

## 注意

- 脚本里**不写死**设备序列号与令牌，序列号走 `-Serial`，令牌不参与
- 深链矩阵会打 GitHub API（每条路由至少一次请求），跑之前先看额度；矩阵建议放在验收最后
- 每跑完一条路由等 `-WaitMs`（默认 1200）再判焦点，太快会读到上一页
- 截图坐标与 `Read` 回看的缩放比例不同（设备 1080×2400，回看 920×2048），点按前以 `uiautomator dump` 的 bounds 为准
- **别的 App 抢前台会让整轮全判 FAIL**：2026-12-31 首次真机跑，`com.vmb.auto`（验机工具包）挂着前台，
  `mCurrentFocus` 一直报它，28 条全 FAIL 但截图里页面其实是正常渲染的。脚本现在开跑前先验一次焦点，
  被占用就 force-stop 占用者再重试，仍不回来直接退出码 1，不再拿一堆假 FAIL 糊人
- **`dumpsys window` 的焦点写法是 `com.macang.app/com.macang.app.NativeActivity`**，不是 `com.macang.app/.NativeActivity`；
  判定必须按「包名 + 类名后缀」，否则一条都认不出来
