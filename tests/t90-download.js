#!/usr/bin/env node
/* t90：下载链路真落地 —— 发布页附件 / blob 保存 / 安装按钮 */
const fs = require('fs'), path = require('path');
const root = path.resolve(__dirname, '..');
const html = fs.readFileSync(path.join(root, 'zh-github.html'), 'utf-8');
let pass = 0, fail = 0;
function ck(name, cond) { if (cond) { pass++; console.log('  ✓ ' + name); } else { fail++; console.log('  ✗ ' + name); } }

/* 1. blob 保存必须优先走安卓原生（WebView 里 <a download> 对 blob 无效） */
ck('download() 优先走 AndroidBridge.beginSave', /async function download\(blob, name\)[\s\S]{0,400}beginSave/.test(html));
ck('download() 分块 writeChunk 后 finishSave 并回显路径', /beginSave[\s\S]{0,900}writeChunk[\s\S]{0,400}finishSave[\s\S]{0,200}已保存到/.test(html));
ck('download() 保留 <a download> 作为浏览器兜底', /function download\(blob, name\)[\s\S]{0,1800}a\.download = name/.test(html));

/* 2. 发布页附件下载：系统下载器优先，且不再 fetch+blob 硬闯 CORS */
const dlBlock = html.slice(html.indexOf("document.querySelectorAll('[data-dl]')"), html.indexOf("document.querySelectorAll('[data-inst]')"));
ck('附件 ⬇️ 先走 saveUrl（系统下载器，跟 302）', /saveUrl\(url, nm\)/.test(dlBlock));
ck('附件 ⬇️ 失败回退外部浏览器 openUrl', /openUrl\(url\)/.test(dlBlock));
ck('附件 ⬇️ 不再 fetch(url)+download(blob)', !/fetch\(url\)/.test(dlBlock));

/* 3. APK 附件有「装」按钮，走自更新同一条校验+安装链 */
ck('APK 附件渲染出 data-inst 按钮', /\\\.apk\$\/i\.test\(a\.name\)[\s\S]{0,60}\?[\s\S]{0,700}data-inst="\$\{esc\(a\.name\)\}"/.test(html));
ck('装按钮走 dlApkWithCheck（带 sha256 校验）', /dataset\.inst[\s\S]{0,900}dlApkWithCheck\(url, \{ size: size, sha: sha \}/.test(html));
ck('装的下载地址与校验值在渲染时写进按钮（点击不等网络）', /data-iurl="\$\{esc\(iu\)\}"[\s\S]{0,200}data-ish="\$\{esc\(ish\)\}"/.test(html));
ck('进发布页时预取版本清单（3.5 秒兜底）', /Promise\.race\(\[fetchManifest\(\)/.test(html));
ck('装按钮点击第一步就给反馈', /toast\('开始下载安装包…'/.test(html));
ck('装按钮对同版本会先确认', /已是这个版本/.test(html));

/* 4. 其余下载入口都有兜底 */
ck('tag tar.gz 下载有外部浏览器兜底', /codeload\.github\.com[\s\S]{0,600}openUrl\(tz\)/.test(html));
ck('zipball 失败有外部浏览器兜底', /zipball[\s\S]{0,600}openUrl\(pub\)/.test(html));

/* 5. 三端同源 + 附件行不必靠 break-all 硬断 */
const fs2 = require('fs');
const a1 = fs2.readFileSync(path.join(root, 'zh-github.html'));
const a2 = fs2.readFileSync(path.join(root, 'android-app/assets/index.html'));
const a3 = fs2.readFileSync(path.join(root, 'pc/码仓-电脑版.html'));
ck('三端 html 逐字节一致（CI 闸门）', a1.equals(a2) && a1.equals(a3));
ck('wrap2 不再 break-all（长英文文件名不被硬切）', !/\.row \.t1\.wrap2 \{[^}]*word-break:break-all/.test(html));
ck('附件行按钮区已收紧（.row.asset .rt .btn）', /\.row\.asset \.rt \.btn/.test(html));

/* 5.5 v5.40.6：清单时效 / 名比对 / 快照作废 / 角标 / 归属版本 */
ck('版本清单带 60 秒时效，过期重取', /mfStale[\s\S]{0,120}> 60000/.test(html));
ck('附件名去品牌前缀与 v 后比对清单名', /const normApk = s =>/.test(html) && /aKey === mfNameKey/.test(html));
ck('上传成功与下拉刷新都作废清单快照', (html.match(/window\.__mf = null; window\.__mfT = 0;/g) || []).length >= 2);
ck('发布行带「最新」「正在用」角标', html.indexOf('>最新</span>') >= 0 && html.indexOf('>正在用</span>') >= 0);
ck('装按钮自带归属版本 data-iver', /data-iver="\$\{esc\(iver\)\}"/.test(html));

/* 6. 版本 */
ck('APP_VER = 5.40.11', html.indexOf("const APP_VER = '5.40.11';") >= 0);

console.log('\n结果：通过 ' + pass + ' · 失败 ' + fail);
process.exit(fail ? 1 : 0);
