# 码仓 v5.23.0 说明

发布：2026-12-21 · versionCode 66 · versionName 5.23.0

## 本版改动
1. **手机端点文件就地预览**：不再整页跳转，从底部弹预览抽屉（文本高亮前 1200 行 / 图片 / 二进制提示），顶栏有文件名、大小、「完整页 ›」和 ✕；点遮罩、点 ✕、向下滑都能关；目录仍是原来的跳转。
2. **预览渲染抽成公用** `previewInner()`：桌面分栏与手机抽屉共用同一套取数与渲染，不会两套走偏。
3. **分栏开关 + 偏好记忆**：屏宽 ≥1200 时工具条出现「⫞ 分栏开/关」，关掉立刻回到整页跳转，选择写进本机、刷新后仍记住；窄屏不显示该按钮也不受该偏好影响。
4. **宽屏右栏首屏摆 README**：按实际 README 文件名取（.md/.rst/.txt 等），此时不再重复渲染页面底部 README 面板。
5. **跨断点自动换形态**：旋屏或拖动窗口跨过 1200 断点自动重绘（弹窗/抽屉打开时不打扰）。
6. **长按菜单与抽屉不打架**：长按弹过菜单后 0.9 秒内的这次点击不再叠一层抽屉。
7. 版本号 5.22.0 → 5.23.0，versionCode 65 → 66。

## 验证
- 全量回归 48 例全通过、0 失败（新增 t60，21 断言）；静态守卫 0 错误。
- APK 内嵌 assets/index.html 与主程序 cmp 一致；aapt2 dump badging 显示 versionCode 66 / versionName 5.23.0。

## 交付
- 码仓-v5.23.0.apk · 250881 B · 52937c01b8457164cd188674ac40f09910af2bcd9b315646a9ddd6e8f15ccbbe
- 码仓-电脑版-v5.23.0.zip · 191554 B · 255bc37dfdbc6ecd61ea10674864d3e1f1a3bc48de407ffcbfd6f82cd73b252a
- 码仓-v5.23.0-src.zip · 665765 B · 27933e29272cdf87383477a78faf1665e1873f2cc1e8555264f316c654afc194
- 码仓-v5.23.0-docs.zip · 4481 B · e7a4a21d62556e71e4542d0760901d3b9c5314b21cb9e9ef16ccba5c5e86db01

直链：APK https://aka.doubaocdn.com/s/PxYL2BqCoi · 电脑版 https://aka.doubaocdn.com/s/dqfhQjUusN · 源码 https://aka.doubaocdn.com/s/2VuAymt4zk · 文档 https://aka.doubaocdn.com/s/2rsqx57Msh
蓝奏云：https://wwbmq.lanzouv.com/b01bjyn75c 密码 9oqu
