# 码仓 v5.22.0 说明

发布：2026-12-21 · versionCode 65 · versionName 5.22.0

## 本版改动
1. **电脑端文件左右分栏**（屏宽 ≥1200 的仓库代码页）：左栏 320px 列目录与文件，点文件右栏就地预览（文本高亮 / 图片 / 二进制提示），不换页、不增长返回栈；被点行有选中态；右栏顶部固定文件名、大小与「完整页 ›」。点目录仍进子目录；<1200px 不渲染分栏，手机行为与 v5.21.0 完全一致。
2. **令牌管理新增「把 GitHub 网页切成中文」**：直开 `https://github.com/settings/appearance`，说明 Preferred language 选「中文（简体）」。GitHub 自身页面语言由 GitHub 账号决定，客户端无法代翻，只能一键送到设置页。
3. **命令面板补 6 条命令**：刷新当前页 / 查重复工程 / 已归档的仓库 / 新建云端仓库 / 令牌管理·吊销 / 把 GitHub 网页切成中文。
4. 版本号 5.21.0 → 5.22.0，versionCode 64 → 65。

## 验证
- 全量回归 47 例全通过、0 失败（新增 t59，17 断言）；静态守卫 0 错误。
- APK 内嵌 assets/index.html 与主程序 `cmp` 一致；`aapt2 dump badging` 显示 versionCode 65 / versionName 5.22.0。

## 交付
| 文件 | 大小 | SHA-256 |
|---|---|---|
| 码仓-v5.22.0.apk | 250881 B | c1093baec60ed16970982108602acb3591c04136ecc5dbc6c7669bd7a25f14cf |
| 码仓-电脑版-v5.22.0.zip | 190060 B | 10b977856274b35b53bb19b98776399a4f970e7228a5f058117fdddc67184464 |
| 码仓-v5.22.0-src.zip | 657834 B | 5a9d7eeb9d0651cd2a816a2c0286bcbda850b937cae96ba71c693ee496ec1a7c |
| 码仓-v5.22.0-docs.zip | 4168 B | 2c4c504d7c5b0d3c0f1a8545ecc150929f8fcb0f27e7bc5d7a3dda1726515675 |

蓝奏云：https://wwbmq.lanzouv.com/b01bjyn3cf 密码 6d1a
