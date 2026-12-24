/* 码仓 应用内网页中文化引擎（v5.34）
   由 WebPageActivity 在 onPageFinished 时注入，配合 trdict.js（词库，自动生成）使用。
   设计原则：只改文本节点的值，不动 DOM 结构、不动表单、不动脚本、不动代码块；
   翻不出来就保留英文，绝不硬塞半成品译文。
   v5.34：中英混排只翻英文片段、按句切分、命中率阈值降到 0.25（软译兜底）。
   依赖：window.MCTR = {lex, irr, phrase} */
(function () {
  if (!window.MCTR || window.__mcTrReady) return;
  var D = window.MCTR;
  var LEX = D.lex || {};
  var IRR = D.irr || {};
  var PH = D.phrase || [];
  window.__mcTrReady = 1;

  var KEY = 'macang-web-zh';
  var ON = true;
  try { ON = localStorage.getItem(KEY) !== '0'; } catch (e) {}

  var SKIP = 'pre,code,script,style,noscript,textarea,input,select,option,kbd,samp,svg,math,'
    + 'canvas,video,audio,iframe,[contenteditable="true"],[data-mctr-skip]';

  function hasCJK(t) { return /[\u4e00-\u9fa5]/.test(t); }

  /* 该保留英文的东西：网址、邮箱、路径、包名式标识符、全大写短词、版本号 */
  function looksCode(t) {
    if (/:\/\/|@/.test(t)) return true;
    if (/^[\/~.]/.test(t)) return true;
    if (!/\s/.test(t) && /[-_.]/.test(t) && /[A-Za-z]/.test(t) && t.length > 6) return true;
    if (/^[A-Z0-9_\-\/.]{2,12}$/.test(t)) return true;
    if (/^v?\d+(\.\d+){1,3}([-+][\w.]+)?$/.test(t)) return true;
    /* 出现 word/word 形态（仓库名、分支、路径、TCP/IP）：整段保留原文，译了反而认不出 */
    if (/[A-Za-z0-9._-]{2,}\/[A-Za-z0-9._-]{2,}/.test(t)) return true;
    return false;
  }

  function lexHit(w) {
    var lw = String(w).toLowerCase();
    if (LEX[lw] != null) return LEX[lw];
    if (IRR[lw] != null && LEX[IRR[lw]] != null) return LEX[IRR[lw]];
    var c = [];
    function dd(x) { if (x.length > 2 && x.charAt(x.length - 1) === x.charAt(x.length - 2)) c.push(x.substring(0, x.length - 1)); }
    if (/ies$/.test(lw)) c.push(lw.substring(0, lw.length - 3) + 'y');
    if (/(ches|shes|sses|xes|zes)$/.test(lw)) c.push(lw.substring(0, lw.length - 2));
    if (/es$/.test(lw)) { c.push(lw.substring(0, lw.length - 2), lw.substring(0, lw.length - 1)); }
    if (/s$/.test(lw)) { c.push(lw.substring(0, lw.length - 1)); dd(lw.substring(0, lw.length - 1)); }
    if (/ing$/.test(lw)) { var b1 = lw.substring(0, lw.length - 3); c.push(b1, b1 + 'e'); dd(b1); }
    if (/ed$/.test(lw)) { var b2 = lw.substring(0, lw.length - 2); c.push(b2, b2 + 'e', lw.substring(0, lw.length - 1)); dd(b2); }
    if (/ly$/.test(lw)) { var b3 = lw.substring(0, lw.length - 2); c.push(b3, b3 + 'e'); if (/ily$/.test(lw)) c.push(lw.substring(0, lw.length - 3) + 'y'); }
    if (/est$/.test(lw)) { var b4 = lw.substring(0, lw.length - 3); c.push(b4, b4 + 'e'); dd(b4); if (/iest$/.test(lw)) c.push(lw.substring(0, lw.length - 4) + 'y'); }
    if (/er$/.test(lw)) { var b5 = lw.substring(0, lw.length - 2); c.push(b5, b5 + 'e'); dd(b5); if (/ier$/.test(lw)) c.push(lw.substring(0, lw.length - 3) + 'y'); }
    if (/ness$/.test(lw)) c.push(lw.substring(0, lw.length - 4), lw.substring(0, lw.length - 4) + 'e');
    if (/ment$/.test(lw)) c.push(lw.substring(0, lw.length - 4));
    if (/ation$/.test(lw)) c.push(lw.substring(0, lw.length - 5) + 'e');
    if (/able$/.test(lw)) c.push(lw.substring(0, lw.length - 4), lw.substring(0, lw.length - 4) + 'e');
    if (/ible$/.test(lw)) c.push(lw.substring(0, lw.length - 4) + 'e');
    for (var i = 0; i < c.length; i++) if (LEX[c[i]] != null) return LEX[c[i]];
    return null;
  }

  /* v5.37：连字符复合词（self-hosted / read-write）逐段查库 */
  function lexHyph(w) {
    if (String(w).indexOf('-') < 1) return null;
    var ps = String(w).split('-').filter(function (x) { return x; });
    if (ps.length < 2 || ps.length > 4) return null;
    var out = [];
    for (var i = 0; i < ps.length; i++) {
      var t = lexHit(ps[i]);
      if (t == null) return null;
      out.push(t);
    }
    return out.join('');
  }

  /* 短语表编译成一条正则，长的优先匹配 */
  var PH_MAP = {}, PH_RE = null;
  (function buildPhrase() {
    if (!PH.length) return;
    var arr = PH.slice().sort(function (a, b) { return b[0].length - a[0].length; });
    var keys = [];
    for (var i = 0; i < arr.length; i++) {
      var k = String(arr[i][0]).toLowerCase().replace(/\s+/g, ' ').trim();
      if (!k || PH_MAP[k] != null) continue;
      PH_MAP[k] = arr[i][1];
      keys.push(k.replace(/[.*+?^${}()|[\]\\]/g, '\\$&').replace(/ /g, '\\s+'));
    }
    if (!keys.length) return;
    try { PH_RE = new RegExp('\\b(?:' + keys.join('|') + ')\\b', 'gi'); } catch (e) { PH_RE = null; }
  })();

  /* v5.37 A1：be / have been + 过去分词 → 「已X」「未X」 */
  var BE_PP = /(?:\b(?:has|have|had)\s+been|\b(?:is|are|was|were|am|be|been|being))\s+(not\s+)?([a-z]{2,}(?:ed|en)|done|made|built|written|known|shown|given|taken|left|set|found|sent|held|kept|put|read|run|cut|hit|gone|seen|born|sold|told|paid|brought|thought|caught|broken|chosen|drawn|grown|lost|won|worn|torn|hidden|risen|fallen|forgotten|understood|met|led|fed|fought|sought|taught|rebuilt)\b/gi;
  function trBePassive(s) {
    return String(s).replace(BE_PP, function (m, not, pp) { return (not ? '\u0006' : '\u0005') + pp; });
  }
  /* v5.35：短语 + 逐词的公共段，供 trOnePure / trReorder 共用 */
  function trWordsCore(core) {
    var hit = 0, miss = 0;
    var keep = [];
    var work = String(core).replace(/`[^`]*`|@[A-Za-z0-9][A-Za-z0-9-]{0,38}/g, function (m) {
      keep.push(m); return '\u0001' + (keep.length - 1) + '\u0002';
    });
    work = work.replace(/[\u2018\u2019]/g, "'");
    if (PH_RE) {
      work = work.replace(PH_RE, function (m) {
        var v = PH_MAP[String(m).toLowerCase().replace(/\s+/g, ' ').trim()];
        if (v != null) { hit += 2; return v; }
        return m;
      });
    }
    work = trBePassive(work);
    work = work.replace(/\b([A-Za-z][A-Za-z'-]*)\b/g, function (w) {
      if (/^(the|a|an)$/i.test(w)) return '';
      if (w.length > 22 || /[0-9_]/.test(w) || /[A-Z]/.test(w.substring(1))) return w;
      var t = lexHit(w);
      if (t == null) t = lexHyph(w);
      if (t != null) { hit++; return t; }
      miss++;
      return w;
    });
    work = work.replace(/\u0005/g, '已').replace(/\u0006/g, '未')
      .replace(/\u0001(\d+)\u0002/g, function (m, i) { return keep[Number(i)]; })
      .replace(/\s+([,.!?;:])/g, '$1')
      .replace(/([\u4e00-\u9fa5])\s+(?=[\u4e00-\u9fa5])/g, '$1')
      .replace(/[ \t]{2,}/g, ' ')
      .replace(/^\s+|\s+$/g, '');
    return { zh: work, hit: hit, miss: miss };
  }
  function trOkPart(x) {
    if (!x.hit) return false;
    if (x.hit < 2 && x.miss > 0) return false;
    if (x.miss > x.hit) return false;
    if (/[A-Za-z]{4,}/.test(x.zh)) return false;
    return true;
  }
  /* v5.35：语序重排——中文把时间/条件/原因状语放句首 */
  var ADV_ZH = { after: ['在', '之后'], before: ['在', '之前'], during: ['在', '期间'],
                 until: ['直到', ''], without: ['没有', ''], since: ['自从', '以来'] };
  var SUB_ZH = { after: ['在', '之后'], before: ['在', '之前'], when: ['当', '时'], whenever: ['每当', '时'],
                 while: ['当', '时'], although: ['虽然', ''], though: ['虽然', ''], because: ['因为', ''],
                 since: ['由于', ''], if: ['如果', ''], unless: ['除非', ''], once: ['一旦', ''] };
  function trReorder(core) {
    var p = (String(core).match(/[.!?;:]+$/) || [''])[0];
    var body = p ? String(core).slice(0, String(core).length - p.length).replace(/^\s+|\s+$/g, '') : core;
    var r = trReorderBody(body);
    return r ? r + p : '';
  }
  function trReorderBody(core) {
    var m;
    /* A. 句首从属连词从句 */
    m = core.match(/^(after|before|when|whenever|while|although|though|because|since|if|unless|once)\s+([^,]{6,}?),\s+([\s\S]{10,})$/i);
    if (m) {
      var key = m[1].toLowerCase(), g = SUB_ZH[key], cl = trWordsCore(m[2].replace(/^\s+|\s+$/g, ''));
      if (g && trOkPart(cl)) {
        var inner = trReorder(m[3].replace(/^\s+|\s+$/g, ''));
        var w = trWordsCore(m[3].replace(/^\s+|\s+$/g, ''));
        var main = inner || (trOkPart(w) ? w.zh : '');
        if (main) return g[0] + cl.zh + g[1] + '，' + main;
      }
    }
    /* B. 句尾介词状语前置 */
    m = core.match(/^([\s\S]{10,}?)[,\s]+(after|before|during|until|without|since)\s+([A-Za-z0-9'\u2019\-]+(?:\s+[A-Za-z0-9'\u2019\-]+){0,8})$/i);
    if (m && m[1].replace(/^\s+|\s+$/g, '').split(/\s+/).length <= 18) {  /* v5.36：主句过长不前置 */
      var gg = ADV_ZH[m[2].toLowerCase()] || ['在', '之后'];
      var mm = trWordsCore(m[1].replace(/^\s+|\s+$/g, '')), tt = trWordsCore(m[3].replace(/^\s+|\s+$/g, ''));
      if (trOkPart(mm) && trOkPart(tt)) return gg[0] + tt.zh + gg[1] + '，' + mm.zh;
    }
    /* B2. 句尾 for / by 短语：for 做定语（此仓库的X），by 做状语（由X，…） */
    m = core.match(/^([\s\S]{6,}?)[,\s]+(for|by)\s+([A-Za-z0-9'\u2019\-]+(?:\s+[A-Za-z0-9'\u2019\-]+){0,3})$/i);
    if (m) {
      var pz = m[2].toLowerCase();
      var mw = m[1].replace(/^\s+|\s+$/g, '').split(/\s+/);
      var okMain = mw.length >= 3 && mw.length <= 14
        && !/\b(that|which|who|whom|whose)\b/i.test(m[1])
        && !/\b(is|are|was|were|am|be|been|being|do|does|did|don't|doesn't|didn't)$/i.test(m[1].replace(/^\s+|\s+$/g, ''));
      if (okMain) {
        var b2m = trWordsCore(m[1].replace(/^\s+|\s+$/g, '')), b2t = trWordsCore(m[3].replace(/^\s+|\s+$/g, ''));
        if (trOkPart(b2m) && trOkPart(b2t)) {
          if (pz === 'for') return b2t.zh + '的' + b2m.zh;
          return '由' + b2t.zh + '，' + b2m.zh;
        }
      }
    }
    /* C. 句尾原因/目的从句 */
    m = core.match(/^([\s\S]{10,}?)[,\s]+(so that|because)\s+([A-Za-z0-9'\u2019\-,\s]{4,80})$/i);
    if (m) {
      var m2 = trWordsCore(m[1].replace(/^\s+|\s+$/g, '')), t2 = trWordsCore(m[3].replace(/^\s+|\s+$/g, ''));
      if (trOkPart(m2) && trOkPart(t2)) return m2.zh + '，' + (m[2].toLowerCase() === 'because' ? '因为' : '以便') + t2.zh;
    }
    return '';
  }
  /* v5.36：中文全角标点 + 收尾清理 */
  function trZhPunct(s) {
    var t = String(s);
    if (!hasCJK(t)) return t;
    /* v5.37 C2：只抽代码/链接本体保护，其余照常全角化 */
    var keep = [];
    t = t.replace(/`[^`]*`|https?:\/\/[^\s，。；：？！]+|\/(?:[\w.\-]+\/)+/g, function (m) {
      keep.push(m); return '\u0007' + (keep.length - 1) + '\u0008';
    });
    t = t.replace(/,(?!\d)\s*/g, '，').replace(/;(?!\d)\s*/g, '；')
         .replace(/\?(?=\s|$)/g, '？').replace(/!(?=\s|$)/g, '！')
         .replace(/:(?=\s|$)/g, '：').replace(/\.(?=\s|$)/g, '。');
    return t.replace(/\u0007(\d+)\u0008/g, function (m, i) { return keep[Number(i)]; });
  }
  function trTidy(s) {
    return String(s).replace(/的的+/g, '的').replace(/([已未不])\1+/g, '$1')
      .replace(/(?<![不])是已/g, '已')
      .replace(/是(归档|恢复|移除|禁用|启用|弃用|保存|完成|批准|合并|关闭|删除|更新|创建|拒绝|允许)/g, '已$1')
      .replace(/，和/g, '，且')
      .replace(/将([\u4e00-\u9fa5]{1,6})在\s*(\d+\s*(?:天|小时|分钟|周|个月|年))/g, '将在$2后$1')
      .replace(/([，。；：？！])\s*\1+/g, '$1').replace(/\s+([，。；：？！])/g, '$1')
      .replace(/[ \t]{2,}/g, ' ').replace(/^\s+|\s+$/g, '');
  }
  /* v5.37 C1：整句翻不动就拆小块，能译的块译出来 */
  function trChunked(core) {
    var segs = String(core).split(/([,;]\s+|\s+(?:and|or|but)\s+)/i);
    if (segs.length < 3) return '';
    var out = '', zh = 0, en = 0;
    for (var i = 0; i < segs.length; i++) {
      if (i % 2 === 1) { out += segs[i]; continue; }
      var seg = segs[i].replace(/^\s+|\s+$/g, '');
      if (!seg) continue;
      var one = trOnePure(seg, true);
      if (one) { out += one; zh++; } else { out += seg; en++; }
    }
    if (!zh || en > zh * 2) return '';
    return out;
  }
  /* 单句（纯英文）直译；命中率低于 0.25 视为翻不动 */
  function trOnePure(core, noChunk) {
    if (!core || hasCJK(core)) return '';
    if (looksCode(core)) return '';
    if (!/[A-Za-z]{3,}/.test(core)) return '';
    var re = trReorder(core);                 /* v5.35：先试语序重排 */
    if (re) return trTidy(trZhPunct(re));
    var w = trWordsCore(core);
    if (!w.hit) return '';
    if (w.hit < 2 && w.miss > 0) return '';
    if (w.hit / (w.hit + w.miss) < 0.25) {
      return noChunk ? '' : trChunked(core);
    }
    return trTidy(trZhPunct(trTidy(w.zh)));
  }

  function trEnBlock(src) {
    var sents = String(src).split(/([.!?;]\s+)/);
    var any = false, buf = '';
    for (var i = 0; i < sents.length; i++) {
      var seg = sents[i];
      if (!seg) continue;
      if (i % 2 === 1) { buf += seg; continue; }      /* 句末标点 */
      var one = trOnePure(seg);
      if (one) { buf += one; any = true; } else buf += seg;
    }
    return any ? buf.replace(/[ \t]{2,}/g, ' ').replace(/^\s+|\s+$/g, '') : '';
  }

  /* 数一段英文里有几个不同的词 */
  function uniqEn(t) {
    var w = String(t).toLowerCase().match(/[a-z]{2,}/g) || [], seen = {}, n = 0;
    for (var i = 0; i < w.length; i++) { if (!seen[w[i]]) { seen[w[i]] = 1; n++; } }
    return n;
  }

  /* 中英混排：只翻英文片段，中文原样保留 */
  function trMixed(s) {
    var parts = String(s).split(/([\u4e00-\u9fa5\u3000-\u303f\uff01-\uff60]+)/);
    var out = '', changed = false;
    for (var i = 0; i < parts.length; i++) {
      var seg = parts[i];
      if (!seg) continue;
      if (i % 2 === 1) { out += seg; continue; }      /* 中文片段 */
      var en = seg.replace(/^\s+|\s+$/g, '');
      if (!en || !/[A-Za-z]{3,}/.test(en) || looksCode(en)) { out += seg; continue; }
      /* 中文里夹的标识符/自造中文标签不译：不同英文词不到 3 个就放过 */
      if (uniqEn(en) < 3) { out += seg; continue; }
      var zh = trEnBlock(en);
      if (zh) { out += seg.replace(en, zh); changed = true; } else out += seg;
    }
    return changed ? out.replace(/[ \t]{2,}/g, ' ').replace(/^\s+|\s+$/g, '') : '';
  }

  function trOne(text) {
    var s = String(text == null ? '' : text);
    var lead = (s.match(/^\s*/) || [''])[0];
    var tail = (s.match(/\s*$/) || [''])[0];
    var core = s.substring(lead.length, s.length - tail.length);
    if (!core || core.length < 3) return '';
    if (!/[A-Za-z]{3,}/.test(core)) return '';
    if (hasCJK(core)) {
      var m = trMixed(core);
      return m ? lead + m + tail : '';
    }
    if (looksCode(core)) return '';
    var zh = trEnBlock(core);
    return zh ? lead + zh + tail : '';
  }

  var LOG = [];
  var COUNT = 0;

  /* v5.37 C4：阴影根与同源 iframe 里的英文一样要翻，否则动态组件永远漏 */
  function walkShadow(root, limit) {
    var made = 0;
    if (!root || !root.querySelectorAll) return 0;
    var hosts = root.querySelectorAll('*');
    for (var i = 0; i < hosts.length; i++) {
      var h = hosts[i];
      if (h.shadowRoot) { try { made += walkRoot(h.shadowRoot, limit - made); } catch (e) {} }
      if (made >= limit) break;
    }
    return made;
  }
  function walkFrames(limit) {
    var made = 0;
    var fs = document.querySelectorAll('iframe');
    for (var i = 0; i < fs.length; i++) {
      try {
        var d = fs[i].contentDocument;
        if (d && d.body) made += walkRoot(d.body, limit - made);
      } catch (e) {}
      if (made >= limit) break;
    }
    return made;
  }
  function walkPass(limit) {
    var made = 0;
    try { made += walkRoot(document.body, limit); } catch (e) {}
    try { made += walkShadow(document, limit - made); } catch (e) {}
    try { made += walkFrames(limit - made); } catch (e) {}
    COUNT += made;
    window.__mcTrN = COUNT;
    return made;
  }
  function walkRoot(body, limit) {
    if (!body) return 0;
    if (!document.createTreeWalker) return 0;
    var walker = document.createTreeWalker(body, NodeFilter.SHOW_TEXT, {
      acceptNode: function (n) {
        var p = n.parentElement;
        if (!p) return NodeFilter.FILTER_REJECT;
        if (p.closest && p.closest(SKIP)) return NodeFilter.FILTER_REJECT;
        var t = (n.nodeValue || '').replace(/^\s+|\s+$/g, '');
        if (t.length < 3) return NodeFilter.FILTER_REJECT;
        if (!/[A-Za-z]{3,}/.test(t)) return NodeFilter.FILTER_REJECT;
        if (hasCJK(t)) {
          /* v5.34：混排也收——剥掉中文后英文够长才进来，否则放过 */
          var en = t.replace(/[\u4e00-\u9fa5\u3000-\u303f\uff01-\uff60]+/g, ' ').replace(/^\s+|\s+$/g, '');
          if (en.length < 6 || !/[A-Za-z]{3,}/.test(en)) return NodeFilter.FILTER_REJECT;
          if (looksCode(en)) return NodeFilter.FILTER_REJECT;
          return NodeFilter.FILTER_ACCEPT;
        }
        if (looksCode(t)) return NodeFilter.FILTER_REJECT;
        return NodeFilter.FILTER_ACCEPT;
      }
    }, false);
    var n, made = 0;
    while ((n = walker.nextNode())) {
      if (made >= limit) break;
      var zh = trOne(n.nodeValue);
      if (!zh) continue;
      if (n.__mctrOrig == null) n.__mctrOrig = n.nodeValue;
      n.nodeValue = zh;
      LOG.push(n);
      made++;
    }
    /* 标签页标题也顺手中文化（站点名留着，便于认出这是 GitHub） */
    try {
      if (document.title) {
        var tzh = trOne(document.title);
        if (tzh && tzh !== document.title) {
          if (window.__mctrTitle == null) window.__mctrTitle = document.title;
          document.title = tzh;
        }
      }
    } catch (e) {}
    return made;
  }

  var timer = 0;
  function schedule() {
    if (!ON) return;
    if (timer) return;
    timer = setTimeout(function () { timer = 0; try { walkPass(1500); } catch (e) {} }, 600);
  }

  function run() {
    try { walkPass(1500); } catch (e) {}
    if (!window.MutationObserver || !document.body) return;
    if (window.__mcTrMo) return;
    var mo = new MutationObserver(function () {
      /* 只关心节点增删；改文本本身不触发，避免自激 */
      schedule();
    });
    mo.observe(document.body, { childList: true, subtree: true });
    window.__mcTrMo = mo;
  }

  function restore() {
    for (var i = 0; i < LOG.length; i++) {
      var n = LOG[i];
      try { if (n && n.__mctrOrig != null) n.nodeValue = n.__mctrOrig; } catch (e) {}
    }
    LOG = [];
    try { if (window.__mctrTitle != null) { document.title = window.__mctrTitle; window.__mctrTitle = null; } } catch (e) {}
  }

  window.__mcTrSet = function (on) {
    ON = !!on;
    try { localStorage.setItem(KEY, ON ? '1' : '0'); } catch (e) {}
    if (ON) { run(); } else { if (window.__mcTrMo) { try { window.__mcTrMo.disconnect(); } catch (e) {} window.__mcTrMo = null; } restore(); }
    return ON;
  };
  window.__mcTrState = function () { return { on: ON, n: COUNT }; };
  window.__mcTrRun = run;

  if (ON) {
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', run);
    else run();
  }
})();
