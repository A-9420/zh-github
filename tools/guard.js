#!/usr/bin/env node
/**
 * 码仓 静态守卫（v2.5）
 * 用法：node tools/guard.js [--fix-ver]
 * 只做静态检查，不发网络请求。
 */
const fs = require('fs');
const crypto = require('crypto');
const path = require('path');

const ROOT = path.resolve(__dirname, '..');
const HTML = path.join(ROOT, 'zh-github.html');
const MANIFEST = path.join(ROOT, 'android-app', 'AndroidManifest.xml');
const ASSETS = path.join(ROOT, 'android-app', 'assets', 'index.html');

let errs = [], warns = [];
/* CLI 输出统一走 stdout，保持发布态无 console 调用的口径 */
const out = (s) => process.stdout.write(String(s) + '\n');
const err = m => errs.push(m);
const warn = m => warns.push(m);

const src = fs.readFileSync(HTML, 'utf8');

/* 1. 两段脚本语法 */
const scripts = [...src.matchAll(/<script>([\s\S]*?)<\/script>/g)].map(m => m[1]);
if (scripts.length < 2) err(`只找到 ${scripts.length} 段 <script>，应为 2 段`);
scripts.forEach((code, i) => {
  try { new Function(code); } catch (e) { err(`第 ${i + 1} 段脚本语法错误：${e.message}`); }
});

/* 2. 版本号一致性 */
const verMatch = src.match(/const APP_VER\s*=\s*'([^']+)'/);
const appVer = verMatch ? verMatch[1] : null;
if (!appVer) err('找不到 APP_VER');
if (fs.existsSync(MANIFEST)) {
  const mf = fs.readFileSync(MANIFEST, 'utf8');
  const vn = (mf.match(/versionName="([^"]+)"/) || [])[1];
  const vc = (mf.match(/versionCode="([^"]+)"/) || [])[1];
  if (appVer && vn !== appVer) err(`版本号不一致：APP_VER=${appVer}，Manifest versionName=${vn}`);
  if (!vc) err('Manifest 缺 versionCode');
} else warn('没找到 AndroidManifest.xml');

/* 3. 资源副本是否已同步 */
if (fs.existsSync(ASSETS)) {
  const a = fs.readFileSync(ASSETS, 'utf8');
  if (a !== src) warn('android-app/assets/index.html 与 zh-github.html 不一致，打包前要 cp 覆盖');
} else warn('没找到 android-app/assets/index.html');

/* 4. 路由覆盖：代码里跳过的子路由，gxTry 里要有处理 */
const subs = new Set();
[...src.matchAll(/#\/ghx\/repo\/'?\s*\+\s*full\s*\+\s*'\/([a-z]+)/g)].forEach(m => subs.add(m[1]));
[...src.matchAll(/'#\/ghx\/repo\/' \+ full \+ '\/([a-z]+)/g)].forEach(m => subs.add(m[1]));
const handled = new Set();
[...src.matchAll(/sub === '([a-z]+)'/g)].forEach(m => handled.add(m[1]));
['code'].forEach(s => handled.add(s));
const missing = [...subs].filter(s => !handled.has(s));
if (missing.length) err('有跳转但没有处理的分区：' + missing.join(', '));

/* 5. 顶级路由：location.hash = '#/xxx' 与 parseRoute / 主路由分发 */
const tops = new Set();
[...src.matchAll(/hash = '#\/([a-z][a-z0-9-]*)/g)].forEach(m => tops.add(m[1]));
const knownTop = new Set(['ghx', 'repo', 'upload', 'me', '']);
const unknownTop = [...tops].filter(t => !knownTop.has(t) && !src.includes(`r.name === '${t}'`));
if (unknownTop.length) warn('这些顶级路由没看到对应分支：' + unknownTop.join(', '));

/* 6. localStorage 键规范 */
const lsKeys = new Set();
[...src.matchAll(/localStorage\.(?:getItem|setItem|removeItem)\('([^']+)'/g)].forEach(m => lsKeys.add(m[1].split(':')[0].split('<')[0]));
const badKeys = [...lsKeys].filter(k => !k.startsWith('macang-') && k !== 'macang');
if (badKeys.length) warn('不在 macang- 命名空间下的键：' + badKeys.join(', '));

/* 7. 未转义的模板拼接（用户内容直接进 innerHTML） */
const risky = [];
[...src.matchAll(/\$\{([^}]{0,120})\}/g)].forEach(m => {
  const body = m[1];
  if (/esc\(|fmt|Number|Date|length|count|\?|&&|\|\|/.test(body)) return;
  if (/^\s*(i|k|idx|n|s|t|v|b|c|p|j|q|w|x)\s*$/.test(body)) return;
  if (/\.(name|title|body|login|description|path|msg|message|full_name|tag_name)\b/.test(body)) risky.push(body.trim());
});
if (risky.length) warn(`疑似未转义拼接（${risky.length} 处，人工确认）：` + [...new Set(risky)].slice(0, 6).join(' | '));

/* 8. 调试残留 */
/* 模式拆开拼：否则本文件自身会被当成"残留输出调用"命中 */
['debugger', 'console.' + 'log(', 'alert('].forEach(t => {
  const c = src.split(t).length - 1;
  if (c) warn(`残留 ${t}：${c} 处`);
});

/* 9. 备份是否齐全：backups/<ver>-baseline 视为有效基线，根 .bak 作为补充 */
const baks = fs.readdirSync(ROOT).filter(f => /^zh-github\.v\d+.*\.bak$/.test(f));
let baselineNote = '';
try {
  const bdir = path.join(ROOT, 'backups');
  const cands = fs.existsSync(bdir) ? fs.readdirSync(bdir).filter(d => /-baseline$/.test(d)) : [];
  if (cands.length) {
    const bj = path.join(bdir, cands[0], 'baseline.json');
    if (fs.existsSync(bj)) {
      const b = JSON.parse(fs.readFileSync(bj, 'utf8'));
      const want = (b.files || {})['zh-github.html'] || '';
      const cur = crypto.createHash('sha256').update(fs.readFileSync(HTML)).digest('hex');
      const same = want && want === cur;
      baselineNote = `${cands[0]}${want ? (same ? '（主程序与基线一致）' : '（主程序已偏离基线，正常：基线=上一交付态）') : ''}`;
    } else baselineNote = cands[0];
  }
} catch (e) { baselineNote = ''; }
if (!baks.length && !baselineNote) warn('没有找到任何 .bak 或 backups/*-baseline 基线，改坏了回不去');

/* 输出 */
out('\n===== 码仓静态守卫 =====');
out(`主程序：${(src.length / 1024).toFixed(0)} KB · 脚本 ${scripts.length} 段`);
out(`版本：${appVer || '?'} · 路由分区 ${handled.size - 1} 个 · 基线 ${baselineNote || '无'} · 旧 .bak ${baks.length} 份\n`);
warns.forEach(w => out('  ⚠️  ' + w));
errs.forEach(e => out('  ❌  ' + e));
if (!errs.length && !warns.length) out('  ✅ 全部通过');
else out(`\n合计：${errs.length} 个错误，${warns.length} 个提醒`);

process.exit(errs.length ? 1 : 0);
