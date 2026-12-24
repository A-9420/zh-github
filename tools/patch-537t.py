# -*- coding: utf-8 -*-
"""v5.37.0 应用内网页引擎（trpage.js）同步补丁：
B5 复合词 / A1 被动 / C1 逐块 / C2 子句级标点 / C4 shadow DOM 与 iframe / 撇号归一。
用法：python3 tools/patch-537t.py
"""
import io
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
P = os.path.join(ROOT, "android-app", "assets", "trpage.js")
src = io.open(P, encoding="utf-8").read()
n = 0


def rep(old, new, tag):
    global src, n
    if src.count(old) != 1:
        raise SystemExit("✗ 命中 %d 次：%s" % (src.count(old), tag))
    src = src.replace(old, new, 1)
    n += 1
    print("✓ %s" % tag)


# 1) 复合词
rep(
    """  /* 短语表编译成一条正则，长的优先匹配 */""",
    """  /* v5.37：连字符复合词（self-hosted / read-write）逐段查库 */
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

  /* 短语表编译成一条正则，长的优先匹配 */""",
    "复合词 lexHyph",
)

# 2) 被动结构 + @白名单 + 撇号归一
rep(
    """  /* v5.35：短语 + 逐词的公共段，供 trOnePure / trReorder 共用 */
  function trWordsCore(core) {
    var hit = 0, miss = 0;
    var work = String(core);""",
    """  /* v5.37 A1：be / have been + 过去分词 → 「已X」「未X」 */
  var BE_PP = /(?:\\b(?:has|have|had)\\s+been|\\b(?:is|are|was|were|am|be|been|being))\\s+(not\\s+)?([a-z]{2,}(?:ed|en)|done|made|built|written|known|shown|given|taken|left|set|found|sent|held|kept|put|read|run|cut|hit|gone|seen|born|sold|told|paid|brought|thought|caught|broken|chosen|drawn|grown|lost|won|worn|torn|hidden|risen|fallen|forgotten|understood|met|led|fed|fought|sought|taught|rebuilt)\\b/gi;
  function trBePassive(s) {
    return String(s).replace(BE_PP, function (m, not, pp) { return (not ? '\\u0006' : '\\u0005') + pp; });
  }
  /* v5.35：短语 + 逐词的公共段，供 trOnePure / trReorder 共用 */
  function trWordsCore(core) {
    var hit = 0, miss = 0;
    var keep = [];
    var work = String(core).replace(/`[^`]*`|@[A-Za-z0-9][A-Za-z0-9-]{0,38}/g, function (m) {
      keep.push(m); return '\\u0001' + (keep.length - 1) + '\\u0002';
    });
    work = work.replace(/[\\u2018\\u2019]/g, "'");""",
    "被动 + 白名单 + 撇号",
)

rep(
    """    work = work.replace(/\\b([A-Za-z][A-Za-z'-]*)\\b/g, function (w) {
      if (/^(the|a|an)$/i.test(w)) return '';
      if (w.length > 22 || /[0-9_]/.test(w) || /[A-Z]/.test(w.substring(1))) return w;
      var t = lexHit(w);
      if (t != null) { hit++; return t; }
      miss++;
      return w;
    });
    work = work.replace(/\\s+([,.!?;:])/g, '$1')""",
    """    work = trBePassive(work);
    work = work.replace(/\\b([A-Za-z][A-Za-z'-]*)\\b/g, function (w) {
      if (/^(the|a|an)$/i.test(w)) return '';
      if (w.length > 22 || /[0-9_]/.test(w) || /[A-Z]/.test(w.substring(1))) return w;
      var t = lexHit(w);
      if (t == null) t = lexHyph(w);
      if (t != null) { hit++; return t; }
      miss++;
      return w;
    });
    work = work.replace(/\\u0005/g, '已').replace(/\\u0006/g, '未')
      .replace(/\\u0001(\\d+)\\u0002/g, function (m, i) { return keep[Number(i)]; })
      .replace(/\\s+([,.!?;:])/g, '$1')""",
    "逐词接入被动/复合词",
)

# 3) B2（for / by 前置）
rep(
    """    /* C. 句尾原因/目的从句 */""",
    """    /* B2. 句尾 for / by 短语：for 做定语（此仓库的X），by 做状语（由X，…） */
    m = core.match(/^([\\s\\S]{6,}?)[,\\s]+(for|by)\\s+([A-Za-z0-9'\\u2019\\-]+(?:\\s+[A-Za-z0-9'\\u2019\\-]+){0,3})$/i);
    if (m) {
      var pz = m[2].toLowerCase();
      var mw = m[1].replace(/^\\s+|\\s+$/g, '').split(/\\s+/);
      var okMain = mw.length >= 3 && mw.length <= 14
        && !/\\b(that|which|who|whom|whose)\\b/i.test(m[1])
        && !/\\b(is|are|was|were|am|be|been|being|do|does|did|don't|doesn't|didn't)$/i.test(m[1].replace(/^\\s+|\\s+$/g, ''));
      if (okMain) {
        var b2m = trWordsCore(m[1].replace(/^\\s+|\\s+$/g, '')), b2t = trWordsCore(m[3].replace(/^\\s+|\\s+$/g, ''));
        if (trOkPart(b2m) && trOkPart(b2t)) {
          if (pz === 'for') return b2t.zh + '的' + b2m.zh;
          return '由' + b2t.zh + '，' + b2m.zh;
        }
      }
    }
    /* C. 句尾原因/目的从句 */""",
    "B2 for/by",
)

# 4) 标点子句级保护
rep(
    """  var ZH_PUNCT_SKIP = /`[^`]*`|https?:\\/\\/|\\/[\\w.\\-]+\\//;
  function trZhPunct(s) {
    var t = String(s);
    if (!hasCJK(t)) return t;
    if (ZH_PUNCT_SKIP.test(t)) return t;
    return t.replace(/,(?!\\d)\\s*/g, '，').replace(/;(?!\\d)\\s*/g, '；')
            .replace(/\\?(?=\\s|$)/g, '？').replace(/!(?=\\s|$)/g, '！')
            .replace(/:(?=\\s|$)/g, '：').replace(/\\.(?=\\s|$)/g, '。');
  }""",
    """  function trZhPunct(s) {
    var t = String(s);
    if (!hasCJK(t)) return t;
    /* v5.37 C2：只抽代码/链接本体保护，其余照常全角化 */
    var keep = [];
    t = t.replace(/`[^`]*`|https?:\\/\\/[^\\s，。；：？！]+|\\/(?:[\\w.\\-]+\\/)+/g, function (m) {
      keep.push(m); return '\\u0007' + (keep.length - 1) + '\\u0008';
    });
    t = t.replace(/,(?!\\d)\\s*/g, '，').replace(/;(?!\\d)\\s*/g, '；')
         .replace(/\\?(?=\\s|$)/g, '？').replace(/!(?=\\s|$)/g, '！')
         .replace(/:(?=\\s|$)/g, '：').replace(/\\.(?=\\s|$)/g, '。');
    return t.replace(/\\u0007(\\d+)\\u0008/g, function (m, i) { return keep[Number(i)]; });
  }""",
    "子句级标点保护",
)

# 5) 逐块降级 + 清理顺序
rep(
    """  /* 单句（纯英文）直译；命中率低于 0.25 视为翻不动 */
  function trOnePure(core) {
    if (!core || hasCJK(core)) return '';
    if (looksCode(core)) return '';
    if (!/[A-Za-z]{3,}/.test(core)) return '';
    var re = trReorder(core);                 /* v5.35：先试语序重排 */
    if (re) return trTidy(trZhPunct(re));
    var w = trWordsCore(core);
    if (!w.hit) return '';
    if (w.hit < 2 && w.miss > 0) return '';
    if (w.hit / (w.hit + w.miss) < 0.25) return '';
    return trTidy(trZhPunct(w.zh));
  }""",
    """  /* v5.37 C1：整句翻不动就拆小块，能译的块译出来 */
  function trChunked(core) {
    var segs = String(core).split(/([,;]\\s+|\\s+(?:and|or|but)\\s+)/i);
    if (segs.length < 3) return '';
    var out = '', zh = 0, en = 0;
    for (var i = 0; i < segs.length; i++) {
      if (i % 2 === 1) { out += segs[i]; continue; }
      var seg = segs[i].replace(/^\\s+|\\s+$/g, '');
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
  }""",
    "逐块降级 + 清理顺序",
)

# 6) C4：shadow DOM + 同源 iframe 也扫
rep(
    """  function walkPass(limit) {
    var body = document.body;
    if (!body) return 0;
    if (!document.createTreeWalker) return 0;
    var walker = document.createTreeWalker(body, NodeFilter.SHOW_TEXT, {""",
    """  /* v5.37 C4：阴影根与同源 iframe 里的英文一样要翻，否则动态组件永远漏 */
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
    var walker = document.createTreeWalker(body, NodeFilter.SHOW_TEXT, {""",
    "shadow/iframe 扫描入口",
)

rep(
    """    COUNT += made;
    window.__mcTrN = COUNT;
    return made;
  }

  var timer = 0;""",
    """    return made;
  }

  var timer = 0;""",
    "walkRoot 收尾",
)

io.open(P, "w", encoding="utf-8").write(src)
print("\n共 %d 处，已写回（%d 字节）" % (n, len(src.encode("utf-8"))))
