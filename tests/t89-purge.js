/* v5.40 刷新清缓存回归
   目标：刷新前清的、存储页显示的是同一张表；漏清键补全；刷新保持位置；
        分组默认收起且不落盘；Android WebView 资源缓存有清理桥。 */
const fs = require('fs');
const ROOT = '/home/user/Doubao/chats/38460760636777218';
const html = fs.readFileSync(ROOT + '/zh-github.html', 'utf8');
const java = fs.readFileSync(ROOT + '/android-app/src/com/macang/app/MainActivity.java', 'utf8');
function grab(re) { const m = html.match(re); if (!m) throw new Error('未找到 ' + re); return m[0]; }

const src = [
  grab(/const GH_CACHE_KEY = 'macang-gh-repos';/),
  grab(/const PAGE_CACHE_PREFIXES = \[[\s\S]*?\];/),
  grab(/const CACHE_PREFIXES = PAGE_CACHE_PREFIXES;/),
  grab(/function isPageCacheKey\(k\) \{[\s\S]*?\n\}/),
  grab(/const PURGE_KEY = 'macang-purge-on-refresh';[\s\S]*?window\.purgeOnRefreshOn = purgeOnRefreshOn;/)
].join('\n');

const data = {};
const localStorage = new Proxy({}, {
  get: (t, k) => k === 'getItem' ? (x) => (x in data ? data[x] : null)
    : k === 'setItem' ? (k2, v) => { data[k2] = String(v); }
      : k === 'removeItem' ? (k2) => { delete data[k2]; }
        : data[k],
  set: (t, k, v) => { data[k] = String(v); return true; },
  has: (t, k) => k in data,
  ownKeys: () => Reflect.ownKeys(data),
  getOwnPropertyDescriptor: (t, k) => ({ enumerable: true, configurable: true, value: data[k] })
});
const window = {};
const fn = new Function('localStorage', 'window', 'Object', src +
  '\nreturn {cachePurgeAll,purgeOnRefreshOn,purgeOnRefreshSet,isPageCacheKey,PAGE_CACHE_PREFIXES,GH_CACHE_KEY};');
const api = fn(localStorage, window, Object);

/* 10 类浏览缓存（v5.40 新增 5 类）+ 首页列表 */
const caches = [
  'macang-gh-meta:A/b', 'macang-code:A/b:README.md', 'macang-blob:A/b:x',
  'macang-list:issues:A/b', 'macang-thread:issue:A/b:1',
  'readme:A/b:main', 'macang-rc:A/b:1:2', 'macang-seen:A/b:abcdef',
  'macang-gists:list', 'macang-gist:abc123',
  'macang-gh-repos'
];
/* 用户资产：一律不许动 */
const keep = {
  'macang-sec-gh_token': '密文', 'macang-draft': '草稿', 'macang-fs': '15',
  'macang-zh-dict': '词库', 'macang-local-repo': '本地库', 'macang-ver-seen': '5.39.0',
  'macang-theme': 'dark', 'macang-fold': '{"mine":true}', 'macang-tree:A/b': '[]',
  'macang-tr': '翻译库', 'macang-purge-on-refresh': '1'
};
caches.forEach(k => localStorage.setItem(k, 'x'.repeat(100)));
Object.keys(keep).forEach(k => localStorage.setItem(k, keep[k]));

const r = api.cachePurgeAll();
const leftCaches = caches.filter(k => localStorage.getItem(k) !== null);
const lostKeep = Object.keys(keep).filter(k => localStorage.getItem(k) === null);

let pass = 0, fail = 0;
function ck(name, cond) { if (cond) { pass++; console.log('  ✓', name); } else { fail++; console.log('  ✗', name); } }

console.log('== 一、清缓存名单 ==');
ck('清掉条数 = 11（10 类浏览缓存 + 首页列表）', r.n === 11);
ck('释放字节数 ≥ 1100', r.size >= 1100);
ck('10 类浏览缓存 + 首页列表全部清空', leftCaches.length === 0);
ck('令牌/草稿/偏好/词库/本地库/主题/折叠记录/目录树/翻译库 一个不丢', lostKeep.length === 0);
ck('isPageCacheKey 认 readme: 为页面缓存', api.isPageCacheKey('readme:A/b:main') === true);
ck('isPageCacheKey 认 macang-gist: 为页面缓存', api.isPageCacheKey('macang-gist:abc') === true);
ck('isPageCacheKey 不认令牌', api.isPageCacheKey('macang-sec-gh_token') === false);
ck('isPageCacheKey 不认目录树展开态', api.isPageCacheKey('macang-tree:A/b') === false);
ck('名单前缀共 10 个', api.PAGE_CACHE_PREFIXES.length === 10);

console.log('== 二、开关 ==');
ck('默认开启（未设置过也是 true）', api.purgeOnRefreshOn() === true);
api.purgeOnRefreshSet(false);
ck('关掉后读回 false', api.purgeOnRefreshOn() === false);
api.purgeOnRefreshSet(true);
ck('再开读回 true', api.purgeOnRefreshOn() === true);

console.log('== 三、名单同源（刷新清的 = 存储页显示的）==');
ck('存储页 catOf 用 isPageCacheKey 判定页面缓存',
  html.indexOf("if (isPageCacheKey(k)) return '页面缓存';") >= 0);
ck('存储页不再自写一套页面缓存正则',
  html.indexOf("macang-thread:|macang-list:|macang-code:|readme:") < 0);
ck('四处（sweep / stats / purge / 存储页归类）全部走 isPageCacheKey', (html.match(/isPageCacheKey\(k\)/g) || []).length >= 4);
ck('「清理浏览缓存」按钮走 cachePurgeAll（与刷新同路径）', /onOk: \(\) => \{\s*\/\/ v5\.40\.2[\s\S]{0,200}cachePurgeAll\(\)/.test(html));
ck('自动瘦身 sweep 与刷新共用一张表',
  html.indexOf('const CACHE_PREFIXES = PAGE_CACHE_PREFIXES;') >= 0);

console.log('== 四、刷新行为 ==');
ck('refreshNow 是 async 且 await render', /async function refreshNow\(opts\) \{[\s\S]*?await render\(\);/.test(html));
ck('refreshNow 记录并恢复滚动位置', /const y0 = \(window\.scrollY[\s\S]*?window\.scrollTo\(\{ top: y0/.test(html));
ck('提示带条数与 KB', /' 项' \+ \(kb \? ' · ' \+ kb \+ ' KB' : ''\)/.test(html));
ck('三处刷新入口共用 purgeToastText 文案源', (html.match(/purgeToastText\(/g) || []).length >= 3);
ck('下拉刷新不再硬编码旧文案「已清缓存并刷新」', html.indexOf("'已清缓存并刷新'") < 0);
ck('下拉刷新等 refreshNow 取返回值', /r = await refreshNow\(\{ toast: false \}\)/.test(html));
ck('清缓存会调 Android 桥 clearWebCache', /window\.AndroidBridge\.clearWebCache/.test(html));

console.log('== 五、Android 桥 ==');
ck('MainActivity 有 clearWebCache 且 @JavascriptInterface',
  /@JavascriptInterface[\s\S]{0,120}public void clearWebCache\(\)/.test(java));
ck('clearWebCache 走 UI 线程 + clearCache(true)', /runOnUiThread[\s\S]{0,220}web\.clearCache\(true\)/.test(java));

console.log('== 六、分组默认收起、不落盘 ==');
ck('三组默认值都取 foldNow（未点过 = false）',
  /const openM = foldNow\('mine'\), openP = foldNow\('priv'\), openU = foldNow\('pub'\);/.test(html));
ck('已归档组也取 foldNow', /sec\('arch', '已归档仓库', hit, foldNow\('arch'\)\)/.test(html));
ck('渲染不再读 localStorage 的展开态', html.indexOf('fold.mine !== false') < 0);
ck('展开态写 sessionStorage 而非 localStorage',
  /function foldNowSet[\s\S]*?sessionStorage\.setItem\(FOLD_SESSION_KEY/.test(html));
ck('点击折叠不再 foldSet 落盘',
  !/\['mine', 'priv', 'pub', 'arch'\]\.forEach[\s\S]{0,320}foldSet\(k, next\)/.test(html));

console.log('== 七、版本 ==');
ck('APP_VER = 5.40.10', html.indexOf("const APP_VER = '5.40.10';") >= 0);

console.log(`\n结果：通过 ${pass} · 失败 ${fail}`);
process.exit(fail ? 1 : 0);
