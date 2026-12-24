# 码仓 v5.24.0 说明

发布：2026-12-21 · versionCode 67 · versionName 5.24.0

## 本版改动
1. **预览里的页内查找**：分栏右栏与手机抽屉头部多了「🔍」，点开出现查找条——输入即高亮匹配行、显示「第 n / 共 m」，↑↓ 或回车/Shift+回车切换并滚动到该行，✕ 或 Esc 收起并清干净高亮。行号不参与匹配，避免搜数字全是命中。
2. **预览里的逐行归属**：头部多了「🧭」，直接进该文件的 blame 页；手机抽屉里点会先关掉抽屉，不留两层界面。
3. **预览头统一**：文件名、大小、🔍、🧭、「完整页 ›」由 `pvHeadHtml()` 一处生成，分栏与抽屉不会长成两套。
4. **目录树进左栏 + 状态记忆**：宽屏分栏时目录树渲染在左栏顶部，开关写进本机；重进仓库或进入子目录后自动展开。
5. 版本号 5.23.0 → 5.24.0，versionCode 66 → 67。

## 验证
- 全量回归 49 例全通过、0 失败（新增 t61，21 断言）；静态守卫 0 错误。
- APK 内嵌 assets/index.html 与主程序 cmp 一致；aapt2 dump badging 显示 versionCode 67 / versionName 5.24.0。

## 交付
- 码仓-v5.24.0.apk · 254977 B · a38a6e1388d878c330d642185b2d70d3c09c7d39b5620e99400e6d2c5ffb4601
- 码仓-电脑版-v5.24.0.zip · 192812 B · 75cb5f67b1523f72826d4a92bab4e834985b2252632c500aeb487ec02bea8323
- 码仓-v5.24.0-src.zip · 672733 B · dcaa5aac59530727b5af977ecda3dc127fca120f129e6a873841f3b1784c574c
- 码仓-v5.24.0-docs.zip · 4200 B · d0354e6fa62538bd6d39b04841c3a51919dd43085f3b51af28b5a45b3b2dfeb9

直链：APK https://aka.doubaocdn.com/s/7Z4l7aL8Og · 电脑版 https://aka.doubaocdn.com/s/Tnec20LmzQ · 源码 https://aka.doubaocdn.com/s/hIr49UVQbY · 文档 https://aka.doubaocdn.com/s/4boJuQbMOo
蓝奏云：https://wwbmq.lanzouv.com/b01bjync1i 密码 hkes
