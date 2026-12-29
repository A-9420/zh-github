#!/usr/bin/env node
/* t91：点按热区与防误触（v5.40.8）—— 用户原话「我手都点软了」 */
const fs = require('fs'), path = require('path');
const root = path.resolve(__dirname, '..');
const html = fs.readFileSync(path.join(root, 'zh-github.html'), 'utf-8');
let pass = 0, fail = 0;
function ck(name, cond) { if (cond) { pass++; console.log('  ✓ ' + name); } else { fail++; console.log('  ✗ ' + name); } }

/* 1. 附件行按钮热区 */
const assetBtnCss = (html.match(/\.row\.asset \.rt \.btn \{[^}]*\}/) || [''])[0];
ck('附件行按钮 CSS 存在', !!assetBtnCss);
ck('附件行按钮高 ≥ 40px', /height:40px/.test(assetBtnCss));
ck('附件行按钮最小宽 ≥ 50px', /min-width:5[0-9]px/.test(assetBtnCss));
ck('附件行不再用 30px 旧高度', !/height:30px/.test(assetBtnCss));

/* 2. 整行可点 */
ck('附件行带整行数据（relid/aname/aurl/am）', /data-aname="\$\{esc\(a\.name\)\}"/.test(html) && /data-aurl="\$\{esc\(a\.browser_download_url\)\}"/.test(html));
ck('轻点行身转给主按钮', /row\.onclick = \(ev\) =>[\s\S]{0,260}primary\.click\(\)/.test(html));
ck('行内按钮点击不被行身吞掉', /if \(ev\.target\.closest\('button'\)\) return;/.test(html));
ck('附件行有 cursor:pointer', /\.row\.asset \{cursor:pointer/.test(html));

/* 3. 长按菜单（删除从行内小图标移到长按，避免误删） */
ck('长按 550ms 触发附件菜单', /pointerdown[\s\S]{0,200}setTimeout[\s\S]{0,120}550\)/.test(html));
ck('长按后抑制随之而来的 click', /row\.dataset\.long === '1'[\s\S]{0,80}return;/.test(html));
ck('长按菜单含复制/下载/删除三项', /data-ask="copy"/.test(html) && /data-ask="inst"/.test(html) && /data-ask="del"/.test(html));
ck('行内已不存在 🗑 单删按钮', !/data-rm="\$\{a\.id\}"/.test(html));

/* 4. 分组头与 tab 热区 */
ck('分组头最小高 44px', /\.sec-head \{[^}]*min-height:44px/.test(html));
ck('移动端 tab 最小高 44px', /\.tab\{padding:12px 12px;font-size:13\.5px;min-height:44px/.test(html));
ck('卡片内小按钮 40px', /\.panel \.btn-sm \{height:40px/.test(html));

/* 5. 「装」防重复点 */
ck('装按钮点击即锁定（busy）', /if \(b\.dataset\.busy === '1'\) return;/.test(html));
ck('装按钮点击后变…并 disabled', /b\.dataset\.busy = '1'; b\.disabled = true; b\.textContent = '…'/.test(html));
ck('锁定 6 秒后自动恢复', /setTimeout\(\(\) => \{ delete b\.dataset\.busy;[\s\S]{0,80}\}, 6000\)/.test(html));

/* 6. 诚实性：清单与最新发布一致性提示 */
ck('发布页顶部有一致性提示行', /const mfStat = !mf/.test(html));
ck('清单缺失时明说会退化', /清单没取到（弱网或离线）/.test(html));
ck('两边不一致时提示优先装最新', /两边不一致 —— 优先装/.test(html));
ck('一致时给出绿色结论行', /与最新发布一致 · APK 直链带 sha256 校验/.test(html));
ck('提示行已拼进发布页', /body\.innerHTML = upBtn \+ mfStat \+ list\.map/.test(html));

/* 7. 版本与三端 */
ck('APP_VER = 5.40.11', html.indexOf("const APP_VER = '5.40.11';") >= 0);
const a = fs.readFileSync(path.join(root, 'android-app/assets/index.html'), 'utf-8');
const p = fs.readFileSync(path.join(root, 'pc/码仓-电脑版.html'), 'utf-8');
ck('三端 html 逐字节一致（CI 闸门）', a === html && p === html);

console.log('\n结果：通过 ' + pass + ' · 失败 ' + fail);
process.exit(fail ? 1 : 0);
