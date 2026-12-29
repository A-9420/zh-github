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
ck('APK 附件渲染出 data-inst 按钮', /\\\.apk\$\/i\.test\(a\.name\) \? `<button[^`]*data-inst=/.test(html));
ck('装按钮走 dlApkWithCheck（带 sha256 校验）', /dataset\.inst[\s\S]{0,1200}dlApkWithCheck\(mf\.apk/.test(html));
ck('装按钮对同版本会先确认', /已是这个版本/.test(html));

/* 4. 其余下载入口都有兜底 */
ck('tag tar.gz 下载有外部浏览器兜底', /codeload\.github\.com[\s\S]{0,600}openUrl\(tz\)/.test(html));
ck('zipball 失败有外部浏览器兜底', /zipball[\s\S]{0,600}openUrl\(pub\)/.test(html));

/* 5. 版本 */
ck('APP_VER = 5.40.3', html.indexOf("const APP_VER = '5.40.3';") >= 0);

console.log('\n结果：通过 ' + pass + ' · 失败 ' + fail);
process.exit(fail ? 1 : 0);
