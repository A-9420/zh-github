package com.macang.app.page;

import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.Map;

/**
 * 单文件内容预览（原生，v6.12.5）。
 *
 * 定位到的缺陷：v6.12.5 之前看一个文件必须开网页版；而 .md/.txt/.json/.java 这类纯文本
 * 在手机上看，原生等宽文本比等 WebView 快一个数量级。约定：
 * - 文本（UTF-8 可解、无 NUL 字节）→ 原生等宽预览；
 * - 二进制 / 超过 1 MB（GitHub contents API 对大文件不返回内容）→ 明确提示并给网页版入口，不假装能看。
 */
public class FilePage extends Page {

    private static final int MAX_PREVIEW = 512 * 1024;   // 超过这个体积不整段塞进 TextView

    private final String full;
    private final String path;
    /** v6.12.16：看某个提交/分支时的文件（空 = 默认分支最新） */
    private final String ref;
    private Map<String, Object> data;
    private boolean busy = false;
    private String err = "";
    // v6.12.11：长行折叠（minified JSON / 压缩 CSS 一行几千字符，整屏被撑爆）
    private boolean foldLong = true;
    private static final int LONG_LINE = 180;
    // v6.12.12：只看某一段行（从第 N 行到第 M 行），并支持把这段复制走
    private int fromLine = 0, toLine = 0;
    private EditText fromE, toE;
    // v6.12.13：文件内查找（关键词高亮命中行 + 命中行号列表点一下跳到那一行）
    private String findKw = "";
    private EditText findE;
    private java.util.List<Integer> hits = new java.util.ArrayList<Integer>();

    public FilePage(NativeActivity h, String full, String path) {
        this(h, full, path, "");
    }

    /** v6.12.16：带 ref 的构造（提交详情里点文件，看那一刻的内容） */
    public FilePage(NativeActivity h, String full, String path, String ref) {
        super(h);
        this.full = full;
        this.path = path == null ? "" : path.replaceAll("^/+", "");
        this.ref = ref == null ? "" : ref.trim();
    }

    public String title() {
        int i = path.lastIndexOf('/');
        return i >= 0 ? path.substring(i + 1) : path;
    }

    public String subtitle() {
        // v6.12.17：标题栏直接标出看的是哪个版本，别让人误以为是默认分支最新
        String r = refShort();
        return r.length() == 0 ? full : full + " @ " + r;
    }

    public String path() {
        return "#/ghx/repo/" + full + "/code/" + path
                + (ref.length() == 0 ? "" : "?ref=" + ref);
    }

    /** ref 短显示：sha 取 7 位，分支/tag 原样 */
    private String refShort() {
        if (ref.length() == 0) return "";
        return ref.length() >= 40 ? ref.substring(0, 7) : ref;
    }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); data = null; err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (data == null) {
            if (!busy && autoLoad("b1")) load();
            TextView tip = Ui.label(c, th, err.length() > 0 ? err : "正在取文件…");
            tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
            col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
            if (err.length() > 0) col.addView(webRow(c), new LinearLayout.LayoutParams(-1, Ui.dpi(c, 52)));
            return sv;
        }

        long size = Json.l(data, "size", 0);
        String enc = Json.str(data, "encoding");
        String b64 = Json.str(data, "content");
        String text = "";
        String why = "";
        if (size > MAX_PREVIEW) {
            why = "文件 " + sizeText(size) + "，超出原生预览上限（512 KB），用网页版看";
        } else if (b64.length() == 0) {
            why = size > 0 ? "GitHub 对这个文件不返回内容（多为大文件），用网页版看" : "空文件";
        } else if ("base64".equals(enc)) {
            text = decode(b64);
            if (text == null) { text = ""; why = "二进制文件（含不可显示字节），用网页版看"; }
        } else {
            why = "内容编码不是 base64，用网页版看";
        }

        GroupCard meta = new GroupCard(c);
        meta.title("", -1, false, false);
        meta.head.setVisibility(View.GONE);
        // v6.12.17：ref 版本提示条 —— 明确「看的是那一刻」并给一键回最新
        if (ref.length() > 0) {
            RowItem rf = new RowItem(c);
            rf.set("", "正在看 " + refShort() + " 时的版本",
                    "这是那次提交的内容，不是默认分支最新版；点这里回到最新版");
            rf.setIcon("commit");
            rf.right = "回最新";
            rf.subLines(2);
            rf.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.open(new FilePage(host, full, path, ""), false); }
            };
            meta.add(rf);
        }
        RowItem p = new RowItem(c);
        p.set("", "路径", path);
        p.setIcon("code");
        p.arrow = false;
        p.subLines(2);
        meta.add(p);
        RowItem sz = new RowItem(c);
        sz.set("", "大小", sizeText(size) + (text.length() > 0 ? "　·　" + text.split("\n", -1).length + " 行" : ""));
        sz.setIcon("zip");
        sz.arrow = false;
        meta.add(sz);

        // v6.12.11：按扩展名判类型，给结构统计（不是假装语法高亮，就是给个数）
        final String kind = kindOf(path);
        if (text.length() > 0) {
            RowItem kd = new RowItem(c);
            kd.set("", "类型", kindDesc(kind, text));
            kd.setIcon("code");
            kd.arrow = false;
            kd.subLines(2);
            meta.add(kd);

            RowItem fold = new RowItem(c);
            int longs = countLongLines(text);
            fold.set("", foldLong ? "已折叠超长行（>" + LONG_LINE + " 字符）" : "长行完整展开",
                    longs == 0 ? "这个文件没有超长行" : ("有 " + longs + " 行超长" + (foldLong ? "，已截断显示" : "，已全部展开")));
            fold.setIcon("archive");
            fold.right = foldLong ? "展开" : "折叠";
            fold.subLines(2);
            fold.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { foldLong = !foldLong; host.rebuild(); }
            };
            meta.add(fold);
        }
        // v6.12.9：这个文件的提交历史（/commits?path=...）原来只能去网页版翻
        RowItem hist = new RowItem(c);
        hist.set("", "这个文件的提交历史", "谁在什么时候动过这个文件（原生列表）");
        hist.setIcon("commit");
        hist.right = "历史";
        hist.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                host.open(new CommitsPage(host, full, path), false);
            }
        };
        meta.add(hist);

        RowItem cp = new RowItem(c);
        cp.set("", "复制路径与链接", path);
        cp.setIcon("link");
        cp.right = "复制";
        cp.subLines(1);
        cp.divider = false;
        cp.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                copy(full + "/blob/HEAD/" + path);
                host.toast("已复制：" + path);
            }
        };
        meta.add(cp);
        col.addView(meta, new LinearLayout.LayoutParams(-1, -2));

        if (text.length() > 0) {
            // v6.12.12：跳行 / 区间复制（大文件里找一处改动，逐屏滚太慢）
            int total = text.split("\n", -1).length;
            final String FT = text;          // 内部类里要用：text 是局部可变量，必须提成 final
            // v6.12.13：文件内查找
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard fg = new GroupCard(c);
            fg.title("在文件里找", -1, false, false);
            fg.head.setVisibility(View.GONE);
            LinearLayout frow = new LinearLayout(c);
            frow.setOrientation(LinearLayout.HORIZONTAL);
            findE = Ui.edit(c, th, "关键词（大小写不敏感）");
            findE.setText(findKw);
            frow.addView(findE, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView fgo = Ui.button(c, th, "找");
            fgo.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    findKw = findE.getText().toString();
                    doFind(FT);
                    host.rebuild();
                }
            });
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(Ui.dpi(c, 60), -2);
            flp.leftMargin = Ui.dpi(c, 6);
            frow.addView(fgo, flp);
            fg.body.addView(frow, new LinearLayout.LayoutParams(-1, -2));

            if (findKw.length() > 0) {
                RowItem sum = new RowItem(c);
                sum.set("", hits.isEmpty() ? ("没找到「" + findKw + "」") : ("找到 " + hits.size() + " 行含「" + findKw + "」"),
                        hits.isEmpty() ? "换个关键词，或确认这文件是不是被折叠过" : "点下面的行号直接跳过去看");
                sum.setIcon("search");
                sum.arrow = false;
                sum.subLines(2);
                sum.divider = !hits.isEmpty();
                fg.add(sum);
                int shown2 = 0;
                for (final Integer ln : hits) {
                    if (shown2 >= 20) break;
                    shown2++;
                    String lineText = FT.split("\n", -1)[ln.intValue() - 1];
                    RowItem hr = new RowItem(c);
                    String snippet = lineText.length() > 90 ? lineText.substring(0, 90) + "…" : lineText;
                    hr.set("", "第 " + ln + " 行", snippet.trim().length() == 0 ? "（空行）" : snippet);
                    hr.setIcon("code");
                    hr.right = "跳";
                    hr.subLines(1);
                    hr.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            fromLine = ln.intValue();
                            toLine = ln.intValue();
                            host.rebuild();
                        }
                    };
                    fg.add(hr);
                }
                if (hits.size() > 20) {
                    RowItem more = new RowItem(c);
                    more.set("", "还有 " + (hits.size() - 20) + " 行命中没列出", "缩小关键词再看");
                    more.setIcon("info");
                    more.arrow = false;
                    more.divider = false;
                    fg.add(more);
                }
            }
            col.addView(fg, new LinearLayout.LayoutParams(-1, -2));

            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard jg = new GroupCard(c);
            jg.title("跳到某几行", -1, false, false);
            jg.head.setVisibility(View.GONE);
            LinearLayout jrow = new LinearLayout(c);
            jrow.setOrientation(LinearLayout.HORIZONTAL);
            fromE = Ui.edit(c, th, "从第几行");
            fromE.setText(fromLine > 0 ? String.valueOf(fromLine) : "");
            jrow.addView(fromE, new LinearLayout.LayoutParams(0, -2, 1f));
            toE = Ui.edit(c, th, "到第几行");
            toE.setText(toLine > 0 ? String.valueOf(toLine) : "");
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
            tlp.leftMargin = Ui.dpi(c, 6);
            jrow.addView(toE, tlp);
            TextView jgo = Ui.button(c, th, "看这段");
            jgo.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    int[] r2 = parseRange();
                    fromLine = r2[0]; toLine = r2[1];
                    if (fromLine == 0) host.toast("起止行不合法，按 1…" + total + " 填");
                    host.rebuild();
                }
            });
            LinearLayout.LayoutParams jlp = new LinearLayout.LayoutParams(Ui.dpi(c, 68), -2);
            jlp.leftMargin = Ui.dpi(c, 6);
            jrow.addView(jgo, jlp);
            jg.body.addView(jrow, new LinearLayout.LayoutParams(-1, -2));

            // v6.12.15：复制分两个入口 —— 整份 / 当前区间，避免「复制这一段」在没选区间时其实就是整份的歧义
            RowItem whole = new RowItem(c);
            whole.set("", "复制整份文件", total + " 行 · " + FT.length() + " 字符"
                    + (FT.length() > 512 * 1024 ? " · 偏大，复制后粘贴可能卡顿" : ""));
            whole.setIcon("link");
            whole.right = "复制全文";
            whole.subLines(2);
            whole.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    if (FT.length() == 0) { host.toast("文件是空的"); return; }
                    copy(FT);
                    host.toast("已复制整份（" + total + " 行）");
                }
            };
            jg.add(whole);

            if (fromLine > 0) {
                RowItem cpr = new RowItem(c);
                cpr.set("", "复制第 " + fromLine + "…" + toLine + " 行",
                        "共 " + (toLine - fromLine + 1) + " 行 · 行号不会带进剪贴板");
                cpr.setIcon("code");
                cpr.right = "复制区间";
                cpr.subLines(2);
                cpr.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        String seg = slice(FT, fromLine, toLine);
                        if (seg.length() == 0) { host.toast("这段是空的"); return; }
                        copy(seg);
                        host.toast("已复制 " + seg.split("\n", -1).length + " 行");
                    }
                };
                jg.add(cpr);
            }

            RowItem allR = new RowItem(c);
            allR.set("", fromLine > 0 ? "看全文" : "当前就是全文", fromLine > 0 ? "清掉区间，回到整份内容" : "共 " + total + " 行");
            allR.setIcon("book");
            allR.right = fromLine > 0 ? "全文" : "";
            allR.subLines(1);
            allR.divider = false;
            allR.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    fromLine = 0; toLine = 0;
                    host.rebuild();
                }
            };
            jg.add(allR);
            col.addView(jg, new LinearLayout.LayoutParams(-1, -2));

            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            TextView body = new TextView(c);
            body.setText(render(text, kind, foldLong, th.faint(), fromLine, toLine, findKw,
                    findKw.length() > 0 ? th.accent() : 0));
            body.setTextSize(th.fontSp() - 3);
            body.setTextColor(th.text());
            body.setTypeface(Typeface.MONOSPACE);
            body.setLineSpacing(Ui.dp(c, 2), 1f);
            body.setTextIsSelectable(true);
            body.setBackground(Ui.round(th.card(), 12, th.line(), 0.8f, c));
            body.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 12), Ui.dpi(c, 12), Ui.dpi(c, 12));
            col.addView(body, new LinearLayout.LayoutParams(-1, -2));
        }

        if (why.length() > 0) {
            TextView w = Ui.label(c, th, why);
            w.setTextColor(th.sub());
            col.addView(w, new LinearLayout.LayoutParams(-1, -2));
            col.addView(webRow(c), new LinearLayout.LayoutParams(-1, -2));
            col.addView(rawRow(c), new LinearLayout.LayoutParams(-1, -2));
        }
        return sv;
    }

    private RowItem webRow(Context c) {
        // v6.12.31：这里原来是「在网页版打开」。现在给两条原生路径：
        // 1) 看这个文件的提交历史（CommitsPage 支持 path 过滤）；2) 下载原始文件（系统浏览器）
        RowItem r = new RowItem(c);
        r.set("", "看这个文件的提交历史", "只看改过这个路径的提交");
        r.setIcon("commit");
        r.right = "历史";
        r.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new CommitsPage(host, full, path), false); }
        };
        return r;
    }

    private RowItem rawRow(Context c) {
        RowItem r = new RowItem(c);
        r.set("", "下载原始文件", "raw.githubusercontent.com/{owner}/{repo}/HEAD/{path}");
        r.setIcon("download");
        r.right = "下载";
        r.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                host.openExternal("https://raw.githubusercontent.com/" + full + "/HEAD/" + path);
            }
        };
        return r;
    }

    /** 扩展名 → 语言类别（决定注释前缀，不渲染语法树） */
    private static String kindOf(String p2) {
        String n = p2 == null ? "" : p2.toLowerCase();
        int i = n.lastIndexOf('.');
        String ext = i >= 0 ? n.substring(i + 1) : "";
        if ("java".equals(ext) || "kt".equals(ext) || "kt".equals(ext) || "scala".equals(ext)
                || "c".equals(ext) || "h".equals(ext) || "cpp".equals(ext) || "cs".equals(ext)
                || "js".equals(ext) || "ts".equals(ext) || "jsx".equals(ext) || "tsx".equals(ext)
                || "go".equals(ext) || "rs".equals(ext) || "swift".equals(ext)) return "c";
        if ("py".equals(ext) || "sh".equals(ext) || "bash".equals(ext) || "yaml".equals(ext)
                || "yml".equals(ext) || "rb".equals(ext) || "toml".equals(ext) || "conf".equals(ext)) return "hash";
        if ("xml".equals(ext) || "html".equals(ext) || "htm".equals(ext) || "svg".equals(ext)) return "html";
        if ("md".equals(ext) || "markdown".equals(ext)) return "md";
        if ("json".equals(ext) || "json5".equals(ext)) return "json";
        if ("sql".equals(ext)) return "sql";
        if ("css".equals(ext) || "scss".equals(ext) || "less".equals(ext)) return "c";
        return "plain";
    }

    private static String[] commentPrefixes(String kind) {
        if ("c".equals(kind)) return new String[]{"//", "/*", "*", "*/"};
        if ("json".equals(kind)) return new String[]{"//"};
        if ("sql".equals(kind)) return new String[]{"--"};
        if ("md".equals(kind)) return new String[]{">"};      // 引用块按注释色区分，标题不动
        return new String[]{"#", ";"};                          // hash 族 + plain 兜底
    }

    private static String kindDesc(String kind, String text) {
        String name = "c".equals(kind) ? "C 系源码（// 注释）"
                : ("hash".equals(kind) ? "脚本/配置（# 注释）"
                : ("html".equals(kind) ? "标记语言（<!-- --> 注释）"
                : ("md".equals(kind) ? "Markdown"
                : ("json".equals(kind) ? "JSON" : ("sql".equals(kind) ? "SQL" : "纯文本")))));
        String[] ls = text.split("\n", -1);
        int blank = 0, cmt = 0;
        String[] pf = commentPrefixes(kind);
        for (String l : ls) {
            String t = l.trim();
            if (t.length() == 0) { blank++; continue; }
            for (String p3 : pf) if (t.startsWith(p3)) { cmt++; break; }
        }
        return name + "　·　共 " + ls.length + " 行　·　空行 " + blank + "　·　注释行 " + cmt;
    }

    private static int countLongLines(String text) {
        int n = 0;
        for (String l : text.split("\n", -1)) if (l.length() > LONG_LINE) n++;
        return n;
    }

    /**
     * 渲染：行号 + 注释行降级着色 + 超长行折叠。
     * 用 SpannableStringBuilder 只给「整行」上色（不做词法着色），风险低且足够把注释与正文分开。
     */
    private static CharSequence render(String text, String kind, boolean fold, int faintColor,
                                       int from, int to, String hitKw, int hitColor) {
        String[] ls = text.split("\n", -1);
        int f0 = from > 0 ? Math.max(0, from - 1) : 0;
        int t0 = (from > 0 && to >= from) ? Math.min(ls.length - 1, to - 1) : ls.length - 1;
        String[] pf = commentPrefixes(kind);
        String hk = hitKw == null ? "" : hitKw.toLowerCase();
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        for (int i = f0; i <= t0; i++) {
            String line = ls[i];
            String shown = line;
            boolean folded = false;
            if (fold && line.length() > LONG_LINE) {
                shown = line.substring(0, LONG_LINE) + "　…（+" + (line.length() - LONG_LINE) + " 字符已折叠）";
                folded = true;
            }
            String n = String.valueOf(i + 1);
            StringBuilder pad = new StringBuilder();
            for (int k = n.length(); k < 4; k++) pad.append(' ');
            int start = sb.length();
            sb.append(pad).append(n).append(" | ").append(shown);
            String t = line.trim();
            boolean isComment = false;
            if (!folded) {
                for (String p3 : pf) if (t.startsWith(p3)) { isComment = true; break; }
            }
            // 命中行优先用强调色；非命中行里，注释行才降级着色（两者互斥，只改颜色不改文本）
            if (hk.length() > 0 && !folded && line.toLowerCase().indexOf(hk) >= 0) {
                if (hitColor != 0) {
                    sb.setSpan(new android.text.style.ForegroundColorSpan(hitColor), start, sb.length(),
                            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            } else if (isComment) {
                sb.setSpan(new android.text.style.ForegroundColorSpan(faintColor), start, sb.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (i < t0) sb.append('\n');
        }
        return sb;
    }

    /** v6.12.13：在当前文本里找关键词（大小写不敏感），给出命中行号（1 基） */
    private void doFind(String text) {
        hits = new java.util.ArrayList<Integer>();
        if (findKw == null || findKw.length() == 0) return;
        String hk = findKw.toLowerCase();
        String[] ls = text.split("\n", -1);
        for (int i = 0; i < ls.length; i++) {
            if (ls[i].toLowerCase().indexOf(hk) >= 0) hits.add(Integer.valueOf(i + 1));
        }
    }

    /** 解析起止行（非法值一律归零，调用方给提示；不做抛异常的输入校验） */
    private int[] parseRange() {
        int a = 0, b = 0;
        try { a = Integer.parseInt(fromE.getText().toString().trim()); } catch (Throwable ignored) { a = 0; }
        try { b = Integer.parseInt(toE.getText().toString().trim()); } catch (Throwable ignored) { b = 0; }
        if (a <= 0) return new int[]{0, 0};
        if (b <= 0 || b < a) b = a;               // 只填起始行就只看这一行
        return new int[]{a, b};
    }

    /** 取区间文本（from<=0 返回全文） */
    private static String slice(String text, int from, int to) {
        if (from <= 0) return text;
        String[] ls = text.split("\n", -1);
        int f0 = Math.max(0, from - 1);
        int t0 = Math.min(ls.length - 1, Math.max(f0, to - 1));
        StringBuilder b = new StringBuilder();
        for (int i = f0; i <= t0; i++) {
            if (b.length() > 0) b.append('\n');
            b.append(ls[i]);
        }
        return b.toString();
    }

    private void copy(String s) {
        try {
            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("macang", s));
        } catch (Throwable e) { host.toast("复制失败"); }
    }

    /** base64 → UTF-8；含 NUL 或不可解时返回 null（判为二进制，不硬塞乱码） */
    private static String decode(String b64) {
        try {
            byte[] raw = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
            for (byte b : raw) if (b == 0) return null;
            return new String(raw, "UTF-8");
        } catch (Throwable e) {
            return null;
        }
    }

    private static String sizeText(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format("%.1f KB", b / 1024.0);
        return String.format("%.1f MB", b / 1024.0 / 1024.0);
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.contentOf(full, path, ref, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                busy = false;
                data = item;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取文件失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
