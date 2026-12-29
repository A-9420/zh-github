#!/usr/bin/env node
/* t92：JS 报错可取证 + 关键绑定不再裸写（v5.40.8） */
const fs = require('fs'), path = require('path');
const root = path.resolve(__dirname, '..');
const html = fs.readFileSync(path.join(root, 'zh-github.html'), 'utf-8');
let pass = 0, fail = 0;
function ck(n, c) { if (c) { pass++; console.log('  ✓ ' + n); } else { fail++; console.log('  ✗ ' + n); } }

/* 1. 错误收集器 */
ck('body 里有 __JSE 收集器', /window\.__JSE = window\.__JSE \|\| \[\];/.test(html));
ck('监听 window error（捕获阶段）', /addEventListener\('error', function \(e\) \{/.test(html) && /\}, true\);/.test(html));
ck('监听 unhandledrejection', /addEventListener\('unhandledrejection'/.test(html));
ck('记录文件名与行列号', /f \+ ':' \+ \(\(e && e\.lineno\) \|\| 0\) \+ ':' \+ \(\(e && e\.colno\) \|\| 0\)/.test(html));
ck('最多留 30 条', /__JSE\.length > 30/.test(html));

/* 2. 失败条带位置 */
ck('failBar 追加最近一条错误位置', /function lastJseTail\(\)/.test(html) && /msg \+= lastJseTail\(\)/.test(html));

/* 3. 诊断页可看可复制 */
ck('诊断页有 JS 报错区块', /最近 JS 报错（本机内存里留最近 30 条）/.test(html));
ck('诊断页可复制全部报错', /id="dgJseCopy"/.test(html) && /const jc = \$\('#dgJseCopy'\);\s*\n\s*if \(jc\) jc\.onclick/.test(html));
ck('诊断页可清空报错', /id="dgJseClear"/.test(html));

/* 4. 裸绑定加保护 */
ck('gxRef 绑定前先判空', /const rfEl = \$\('#gxRef'\);\s*\n\s*if \(rfEl\) rfEl\.onchange/.test(html));
ck('gxSort 绑定前先判空', /const sortEl = \$\('#gxSort'\);\s*\n\s*if \(sortEl\) sortEl\.onchange/.test(html));
ck('不再有裸的 \$(#gxRef).onchange', !/\$\('#gxRef'\)\.onchange = /.test(html));
ck('不再有裸的 \$(#gxSort).onchange', !/\$\('#gxSort'\)\.onchange = /.test(html));

/* 5. 版本与三端 */
ck('APP_VER = 5.40.10', html.indexOf("const APP_VER = '5.40.10';") >= 0);
const a = fs.readFileSync(path.join(root, 'android-app/assets/index.html'), 'utf-8');
const p = fs.readFileSync(path.join(root, 'pc/码仓-电脑版.html'), 'utf-8');
ck('三端 html 逐字节一致', a === html && p === html);

console.log('\n结果：通过 ' + pass + ' · 失败 ' + fail);
process.exit(fail ? 1 : 0);
