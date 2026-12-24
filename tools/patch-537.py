# -*- coding: utf-8 -*-
"""v5.37.0 代码改造补丁：一次落地 A（被动/断句）、B5（连字符复合词）、
C（逐块降级、标点子句级保护、@白名单）、D（超时/重试/长文切片）。
每处替换都断言命中，避免静默失败。用法：python3 tools/patch-537.py
"""
import io
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HTML = os.path.join(ROOT, "zh-github.html")

src = io.open(HTML, encoding="utf-8").read()
n = 0


def rep(old, new, tag):
    global src, n
    if old not in src:
        raise SystemExit("✗ 未命中：%s" % tag)
    if src.count(old) != 1:
        raise SystemExit("✗ 命中 %d 次（要求唯一）：%s" % (src.count(old), tag))
    src = src.replace(old, new, 1)
    n += 1
    print("✓ %s" % tag)


# ---------------------------------------------------------------- B5 连字符复合词
rep(
    """  /* 数一段英文里有几个「不同的」词：判断中文模板里夹的是标识符还是真英文句子 */""",
    """  /* v5.37：连字符复合词（self-hosted / read-write / cloud-based）逐段查库 */
  function lexHyph(w) {
    if (w.indexOf('-') < 1) return null;
    const ps = w.split('-').filter(x => x);
    if (ps.length < 2 || ps.length > 4) return null;
    const out = [];
    for (let i = 0; i < ps.length; i++) {
      const t = lexHit(ps[i]);
      if (t == null) return null;
      out.push(t);
    }
    return out.join('');
  }
  /* 数一段英文里有几个「不同的」词：判断中文模板里夹的是标识符还是真英文句子 */""",
    "B5 lexHyph 复合词",
)

# ---------------------------------------------------------------- A1 被动结构
rep(
    """  /* 短语 + 逐词的公共段，供 trOneSent / trReorder 共用 */
  function trWordsCore(src) {""",
    """  /* v5.37 A1：be / have been + 过去分词 → 中文「已X」「未X」，不再冒出「是恢复」 */
  const TR_BE_PP = /(?:\\b(?:has|have|had)\\s+been|\\b(?:is|are|was|were|am|be|been|being))\\s+(not\\s+)?([a-z]{2,}(?:ed|en)|done|made|built|written|known|shown|given|taken|left|set|found|sent|held|kept|put|read|run|cut|hit|gone|seen|born|sold|told|paid|brought|thought|caught|broken|chosen|drawn|grown|lost|won|worn|torn|hidden|risen|fallen|forgotten|understood|met|led|fed|fought|sought|taught|rebuilt|made)\\b/gi;
  function trBePassive(s) {
    return s.replace(TR_BE_PP, function (m, not, pp) { return (not ? '\\u0006' : '\\u0005') + pp; });
  }
  /* 短语 + 逐词的公共段，供 trOneSent / trReorder 共用 */
  function trWordsCore(src) {""",
    "A1 trBePassive",
)

# trWordsCore 内部：@白名单 + 被动预处理 + 连字符
rep(
    """    const keep = [];
    let s = String(src).replace(/`[^`]*`/g, m => { keep.push(m); return '\\u0001' + (keep.length - 1) + '\\u0002'; });
    const pc = { n: 0 };
    s = trPhrase(s, pc);                 // 先整段短语直译，再逐词兜底""",
    """    const keep = [];
    /* v5.37 C3：代码片段与 @用户名 一律原文保留，LLM 式误译不再发生 */
    let s = String(src).replace(/`[^`]*`|@[A-Za-z0-9][A-Za-z0-9-]{0,38}/g, m => { keep.push(m); return '\\u0001' + (keep.length - 1) + '\\u0002'; });
    s = trBePassive(s);                  // A1：被动结构先归并，后面逐词才顺
    const pc = { n: 0 };
    s = trPhrase(s, pc);                 // 先整段短语直译，再逐词兜底""",
    "A1/C3 入管线",
)

rep(
    """      const t = lexHit(w);
      if (t != null) { hit++; return t; }
      miss++;
      return w;""",
    """      let t = lexHit(w);
      if (t == null) t = lexHyph(w);      // B5：复合词逐段查
      if (t != null) { hit++; return t; }
      miss++;
      return w;""",
    "B5 接入逐词",
)

rep(
    """    s = s.replace(/\\u0001(\\d+)\\u0002/g, (m, i) => keep[Number(i)])""",
    """    s = s.replace(/\\u0005/g, '已').replace(/\\u0006/g, '未')
      .replace(/\\u0001(\\d+)\\u0002/g, (m, i) => keep[Number(i)])""",
    "A1 标记还原",
)

# ---------------------------------------------------------------- A5 断句阈值 45→28 + 逗号优先
rep(
    """  const TR_SPLIT_RE = /\\s+(?:,\\s*)?(?:which|that|who|whom|whose|where|while|whereas|so that|because|although|though|unless)\\s+/gi;
  function trSplitLong(core) {
    if (core.split(/\\s+/).length < 45) return [core];
    const idx = [];
    let m;""",
    """  const TR_SPLIT_RE = /\\s+(?:,\\s*)?(?:which|that|who|whom|whose|where|while|whereas|so that|because|although|though|unless)\\s+/gi;
  /* v5.37 A5：断句门槛 45→28 词；先用英文原逗号切，切不动再找从句引导词 */
  function trSplitLong(core) {
    const words = core.split(/\\s+/);
    if (words.length < 28) return [core];
    const byComma = core.split(/,\\s+/).filter(function (x) { return x.trim(); });
    if (byComma.length > 1 && byComma.every(function (x) { return x.trim().split(/\\s+/).length >= 5; })) return byComma;
    const idx = [];
    let m;""",
    "A5 断句阈值",
)

# ---------------------------------------------------------------- C1 逐块降级
rep(
    """  /* 一段：先试语序重排，再走逐词 */
  function trOnePiece(core) {
    const re = trReorder(core);
    if (re) return trTidy(re);
    const w = trWordsCore(core);
    if (!w.hit) return '';
    if (w.hit < 2 && w.miss > 0) return '';
    if (w.hit / (w.hit + w.miss) < 0.25) return '';   // 0.34 → 0.25：软译兜底
    return trTidy(w.zh);
  }""",
    """  /* v5.37 C1：整句翻不动就拆小块——能译的块译出来，别让半句英文拖垮整段 */
  function trChunked(core) {
    const segs = core.split(/([,;]\\s+|\\s+(?:and|or|but)\\s+)/i);
    if (segs.length < 3) return '';
    let out = '', zh = 0, en = 0;
    for (let i = 0; i < segs.length; i++) {
      if (i % 2 === 1) { out += segs[i]; continue; }
      const seg = segs[i].trim();
      if (!seg) continue;
      const one = trOnePiece(seg, true);
      if (one) { out += one; zh++; } else { out += seg; en++; }
    }
    if (!zh || en > zh * 2) return '';
    return out;
  }
  /* 一段：先试语序重排，再走逐词；noChunk 供 trChunked 回调避免自我递归 */
  function trOnePiece(core, noChunk) {
    const re = trReorder(core);
    if (re) return trTidy(re);
    const w = trWordsCore(core);
    if (!w.hit) return '';
    if (w.hit < 2 && w.miss > 0) return '';
    if (w.hit / (w.hit + w.miss) < 0.25) {            // 0.34 → 0.25：软译兜底
      return noChunk ? '' : trTidy(trChunked(core));
    }
    return trTidy(w.zh);
  }""",
    "C1 trChunked",
)

# ---------------------------------------------------------------- C2 标点子句级保护
rep(
    """  function trZhPunct(s) {
    let t = String(s);
    if (!hasCJK(t)) return t;
    if (/`[^`]*`|https?:\\/\\/|\\/[\\w.\\-]+\\//.test(t)) return t;   // 句子里有代码/链接就不动标点
    t = t.replace(/,(?!\\d)\\s*/g, '，')""",
    """  function trZhPunct(s) {
    let t = String(s);
    if (!hasCJK(t)) return t;
    /* v5.37 C2：只把代码/链接本体抽出来保护，句子其余部分照样中文化标点 */
    const keep = [];
    t = t.replace(/`[^`]*`|https?:\\/\\/[^\\s，。；：？！]+|\\/(?:[\\w.\\-]+\\/)+/g, function (m) {
      keep.push(m); return '\\u0007' + (keep.length - 1) + '\\u0008';
    });
    t = t.replace(/,(?!\\d)\\s*/g, '，')""",
    "C2 子句级保护(上)",
)

rep(
    """      .replace(/:(?=\\s|$)/g, '：')
      .replace(/\\.(?=\\s|$)/g, '。');
    return t;
  }""",
    """      .replace(/:(?=\\s|$)/g, '：')
      .replace(/\\.(?=\\s|$)/g, '。');
    return t.replace(/\\u0007(\\d+)\\u0008/g, function (m, i) { return keep[Number(i)]; });
  }""",
    "C2 子句级保护(下)",
)

# ---------------------------------------------------------------- D3 fetch 超时
rep(
    """    try {
      const r = await fetch(url, { method: method || 'GET', headers: headers || {}, body: body || undefined });
      return { code: r.status, body: await r.text() };
    } catch (e) { return { code: 0, body: '' }; }""",
    """    try {
      /* v5.37 D3：单请求 8 秒硬超时，卡住的通道立刻让位给下一个 */
      const ac = (typeof AbortController !== 'undefined') ? new AbortController() : null;
      const tm = ac ? setTimeout(function () { ac.abort(); }, 8000) : 0;
      const r = await fetch(url, { method: method || 'GET', headers: headers || {}, body: body || undefined, signal: ac ? ac.signal : undefined });
      if (tm) clearTimeout(tm);
      return { code: r.status, body: await r.text() };
    } catch (e) { return { code: 0, body: '' }; }""",
    "D3 fetch 超时",
)

# ---------------------------------------------------------------- D4 长文切片 + D1 重试
rep(
    """  async function trRun(texts) {
    if (!trNetAlive()) return null;    // 熔断窗口内直接走本地，不再让用户干等
    const ch = trChan();""",
    """  /* v5.37 D4：超过 500 字符的段落按句切成小片再提交，避免整条被服务端拒收 */
  function trNetSplit(t) {
    const s = String(t || '');
    if (s.length <= 500) return [s];
    const parts = s.split(/(?<=[.!?;])\\s+/);
    const out = [];
    let buf = '';
    for (let i = 0; i < parts.length; i++) {
      const p = parts[i];
      if (buf && (buf.length + p.length) > 500) { out.push(buf); buf = p; }
      else buf = buf ? buf + ' ' + p : p;
      while (buf.length > 900) { out.push(buf.slice(0, 900)); buf = buf.slice(900); }
    }
    if (buf) out.push(buf);
    return out.length ? out : [s];
  }
  async function trRun(texts) {
    if (!trNetAlive()) return null;    // 熔断窗口内直接走本地，不再让用户干等
    /* 切片：packed 是真正发出去的文本，back 记录它属于第几条 */
    const packed = [], back = [];
    for (let i = 0; i < texts.length; i++) {
      const ps = trNetSplit(texts[i]);
      for (let j = 0; j < ps.length; j++) { packed.push(ps[j]); back.push(i); }
    }
    const rebuild = function (rp) {
      if (!rp || !rp.length) return null;
      const acc = new Array(texts.length).fill('');
      for (let k = 0; k < rp.length && k < back.length; k++) {
        const v = String(rp[k] == null ? '' : rp[k]).trim();
        if (v) acc[back[k]] += v;
      }
      return acc;
    };
    const ch = trChan();""",
    "D4 长文切片",
)

rep(
    """    const __deadline = Date.now() + 4000;   // 整页翻译的总预算，超了就保留原文
    for (const name of order) {
      if (!impl[name]) continue;
      if (Date.now() > __deadline) break;
      const t0 = Date.now();
      try {
        const r = await impl[name](texts);
        const ok = r && r.length === texts.length && r.some(x => x && String(x).trim());""",
    """    const __deadline = Date.now() + 6000;   // v5.37 D1：预算 4s→6s，给一次重试留空间
    for (const name of order) {
      if (!impl[name]) continue;
      if (Date.now() > __deadline) break;
      const t0 = Date.now();
      try {
        let r = await impl[name](packed);
        /* D1：通道给了空手，隔 250ms 再试一次（弱网下第一次常常握手失败） */
        if (!(r && r.length && r.some(x => x && String(x).trim())) && Date.now() < __deadline) {
          await new Promise(function (z) { setTimeout(z, 250); });
          r = await impl[name](packed);
        }
        r = rebuild(r);
        const ok = r && r.length === texts.length && r.some(x => x && String(x).trim());""",
    "D1 重试",
)

io.open(HTML, "w", encoding="utf-8").write(src)
print("\n共 %d 处替换，已写回（%d 字节）" % (n, len(src.encode("utf-8"))))
