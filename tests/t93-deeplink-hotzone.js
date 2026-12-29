#!/usr/bin/env node
/* t93：危险按钮搬离分组头 + 展开热区独立 + 深链同值派发（v5.40.9） */
const fs = require('fs'), path = require('path');
const root = path.resolve(__dirname, '..');
const html = fs.readFileSync(path.join(root, 'zh-github.html'), 'utf-8');
const java = fs.readFileSync(path.join(root, 'android-app/src/com/macang/app/MainActivity.java'), 'utf-8');
let pass = 0, fail = 0;
function ck(n, c) { if (c) { pass++; console.log('  ✓ ' + n); } else { fail++; console.log('  ✗ ' + n); } }

/* 1. 排序条里不再有归档类危险按钮 */
const sortBlock = (html.match(/const sortBar = `([\s\S]*?)`;/) || [, ''])[1];
ck('排序条内不再出现「归档全部复刻」', sortBlock.length > 0 && sortBlock.indexOf('归档全部复刻') < 0);
ck('排序条内不再出现「已归档」入口', sortBlock.indexOf('已归档') < 0);
ck('排序条仍保留四个排序项', ['data-hs="updated"', 'data-hs="name"', 'data-hs="stars"', 'data-hs="recent"'].every(k => sortBlock.includes(k)));

/* 2. 归档入口搬进「操作」组，做成整行热区 */
const opsIdx = html.indexOf('<div class="group-title">操作</div>');
const opsEnd = html.indexOf('</div>`;', opsIdx);
const opsBlock = html.slice(opsIdx, opsEnd > 0 ? opsEnd : opsIdx + 3000);
ck('操作组里有「已归档」整行入口', opsBlock.includes('id="hfArchLink"') && opsBlock.includes('data-hf="arch"'));
ck('操作组里有「归档全部复刻」整行入口', opsBlock.includes('id="hfForkArc"'));
ck('归档全部复刻仍保留二次确认', /askConfirm\('归档全部复刻'/.test(html));

/* 3. 分组头右侧热区独立 */
ck('sec-head 右侧热区最小 44px 且左侧留白', /\.sec-head \.hint\{flex:none;min-width:52px;min-height:44px/.test(html));

/* 4. 深链：同值 hash 也派发 hashchange */
ck('注入脚本检测同值 hash', /if\(location\.hash===h\)/.test(java));
ck('同值分支派发 HashChangeEvent', /dispatchEvent\(new HashChangeEvent\('hashchange'\)\)/.test(java));
ck('派发失败降级为 Event', /dispatchEvent\(new Event\('hashchange'\)\)/.test(java));
ck('记录深链 hash 与注入次数', /window\.__dlHash=h/.test(java) && /window\.__dlN=/.test(java));
ck('页面未就绪时仍走 pendingJs', /runJs\(js\);/.test(java) && /pendingJs = js;/.test(java));
ck('不再用裸 location.hash= 注入深链', !/runJs\("location\.hash=" \+ jsStr\(hash\)\);/.test(java));

/* 5. 路由异常可取证 + 诊断页可见深链 */
ck('gxTry 记录最近路由', /window\.__routeLast = h;/.test(html));
ck('路由 catch 写入 __JSE', /m: 'route: ' \+ \(e && e\.message \|\| e\)/.test(html));
ck('诊断页显示深链状态行', /<span class="t1">深链<\/span>/.test(html));
ck('诊断页深链行显示最近路由', /最近路由 ' \+ esc\(window\.__routeLast\)/.test(html));

/* 6. 三端一致 */
const A = fs.readFileSync(path.join(root, 'zh-github.html'));
const B = fs.readFileSync(path.join(root, 'android-app/assets/index.html'));
const C = fs.readFileSync(path.join(root, 'pc/码仓-电脑版.html'));
ck('三端 html 逐字节一致（CI 闸门）', A.equals(B) && A.equals(C));

/* 7. 版本号 */
const ver = (A.toString().match(/APP_VER\s*=\s*'([\d.]+)'/) || [])[1];
ck('APP_VER = 5.40.11', ver === '5.40.11');


/* 8. v5.40.10：首页渲染守卫（深链时首页不许抢渲染） */
ck('定义 homeHashOK 守卫', /function homeHashOK\(\)/.test(html));
ck('paintHome 首行守卫', /function paintHome\(cached, errMsg\) \{\s*if \(!homeHashOK\(\)\) return;/.test(html));
ck('renderHome 首行守卫', /async function renderHome\(\) \{\s*if \(!homeHashOK\(\)\) return;/.test(html));
ck('WebView 远程调试已开启（真机取证）', /setWebContentsDebuggingEnabled\(true\)/.test(java));

console.log('\n结果：通过 ' + pass + ' · 失败 ' + fail);
process.exit(fail ? 1 : 0);
