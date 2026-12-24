const fs=require('fs');
const html=fs.readFileSync('/home/user/Doubao/chats/38460760636777218/zh-github.html','utf8');
function grab(re){const m=html.match(re); if(!m) throw new Error('未找到 '+re); return m[0];}
const src=[
  grab(/const GH_CACHE_KEY = 'macang-gh-repos';/),
  grab(/const CACHE_PREFIXES = \[[^\]]*\];/),
  grab(/const PURGE_KEY = 'macang-purge-on-refresh';[\s\S]*?window\.purgeOnRefreshOn = purgeOnRefreshOn;/)
].join('\n');
const data={};
const localStorage=new Proxy({},{
  get:(t,k)=> k==='getItem'?(x)=> (x in data?data[x]:null)
              :k==='setItem'?(k2,v)=>{data[k2]=String(v);}
              :k==='removeItem'?(k2)=>{delete data[k2];}
              :data[k],
  set:(t,k,v)=>{data[k]=String(v);return true;},
  has:(t,k)=>k in data,
  ownKeys:()=>Reflect.ownKeys(data),
  getOwnPropertyDescriptor:(t,k)=>({enumerable:true,configurable:true,value:data[k]})
});
const window={};
const sandbox={localStorage,window,Object};
const fn=new Function('localStorage','window','Object', src+'\nreturn {cachePurgeAll,cachePurgeAllFn:cachePurgeAll,purgeOnRefreshOn,purgeOnRefreshSet,CACHE_PREFIXES,GH_CACHE_KEY};');
const api=fn(localStorage,window,Object);

// 铺数据：5 类浏览缓存 + 首页列表 + 令牌/偏好/草稿/翻译库
const caches=['macang-gh-meta:A/b','macang-code:A/b:README.md','macang-blob:A/b:x','macang-list:issues:A/b','macang-thread:issue:A/b:1','macang-gh-repos'];
const keep={'macang-sec-gh_token':'密文','macang-draft':'草稿','macang-pref-fs':'15','macang-zh-dict':'词库','macang-local-repo':'本地库','macang-ver-seen':'5.38.0'};
caches.forEach(k=>localStorage.setItem(k,'x'.repeat(100)));
Object.keys(keep).forEach(k=>localStorage.setItem(k,keep[k]));

const r=window.cachePurgeAll?window.cachePurgeAll():api.cachePurgeAll();
const leftCaches=caches.filter(k=>localStorage.getItem(k)!==null);
const lostKeep=Object.keys(keep).filter(k=>localStorage.getItem(k)===null);

let pass=0,fail=0;
function ck(name,cond){ if(cond){pass++;console.log('  ✓',name);} else {fail++;console.log('  ✗',name);} }
console.log('== 清缓存回归 ==');
ck('清掉条数 = 6（5 类 + 首页列表）', r.n===6);
ck('释放字节数 > 0', r.size>=600);
ck('5 类浏览缓存 + 首页列表全部清空', leftCaches.length===0);
ck('令牌/草稿/偏好/词库/本地仓库/版本记录 一个不丢', lostKeep.length===0);
ck('默认开启（未设置过也是 true）', api.purgeOnRefreshOn()===true);
api.purgeOnRefreshSet(false);
ck('关掉后读回 false', api.purgeOnRefreshOn()===false);
api.purgeOnRefreshSet(true);
ck('再开读回 true', api.purgeOnRefreshOn()===true);
console.log(`\n结果：通过 ${pass} · 失败 ${fail}`);
process.exit(fail?1:0);
