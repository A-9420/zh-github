package com.macang.app.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.macang.app.core.Theme;

/**
 * v6.12.31：自绘 Markdown 渲染（零三方依赖）。
 *
 * 覆盖 GitHub 正文里真正会出现的结构：标题 / 段落 / 无序与有序列表 / 引用 /
 * 代码块（``` 与四空格缩进）/ 分隔线 / 表格（按等宽文本还原）/ 行内代码 / 链接 / 图片占位。
 * 排版规则：块与块之间用 6dp 间距，行距 1.15，代码块给底色与等宽字。
 */
public final class MarkdownView extends LinearLayout {

    private final Context c;
    private final Theme th;

    public MarkdownView(Context ctx, Theme theme) {
        super(ctx);
        c = ctx;
        th = theme;
        setOrientation(VERTICAL);
    }

    public static MarkdownView of(Context c, Theme th, String md, int maxChars) {
        MarkdownView v = new MarkdownView(c, th);
        v.render(md, maxChars);
        return v;
    }

    public void render(String md, int maxChars) {
        removeAllViews();
        if (md == null) md = "";
        if (maxChars > 0 && md.length() > maxChars) md = md.substring(0, maxChars) + "\n\n…（已截断）";
        String[] lines = md.replace("\r\n", "\n").replace("\r", "\n").split("\n", -1);
        boolean inCode = false;
        StringBuilder code = new StringBuilder();
        StringBuilder para = new StringBuilder();
        StringBuilder table = new StringBuilder();

        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i];
            String line = raw;
            if (line.startsWith("```")) {
                if (inCode) {
                    addCode(code.toString());
                    code.setLength(0);
                    inCode = false;
                } else {
                    flushPara(para);
                    inCode = true;
                }
                continue;
            }
            if (inCode) {
                code.append(line).append("\n");
                continue;
            }
            String t = line.trim();
            if (t.startsWith("|") && t.endsWith("|")) {
                flushPara(para);
                table.append(rowOf(t)).append("\n");
                continue;
            } else if (table.length() > 0) {
                addBlock(table.toString(), th.sub(), 13, true, th.card(), 8);
                table.setLength(0);
            }
            if (t.length() == 0) {
                flushPara(para);
                continue;
            }
            if (t.startsWith("######") || t.startsWith("#####") || t.startsWith("####")) {
                flushPara(para);
                addBlock(inline(t.replaceAll("^#+\\s*", "")), th.text(), 14, true, 0, 6);
            } else if (t.startsWith("###")) {
                flushPara(para);
                addBlock(inline(t.replaceAll("^#+\\s*", "")), th.text(), 15, true, 0, 8);
            } else if (t.startsWith("##")) {
                flushPara(para);
                addBlock(inline(t.replaceAll("^#+\\s*", "")), th.text(), 17, true, 0, 10);
            } else if (t.startsWith("#")) {
                flushPara(para);
                addBlock(inline(t.replaceAll("^#+\\s*", "")), th.text(), 19, true, 0, 12);
            } else if (t.startsWith(">")) {
                flushPara(para);
                addBlock(inline(t.replaceAll("^>\\s*", "")), th.sub(), 13, false, th.bg(), 8);
            } else if (t.equals("---") || t.equals("***") || t.equals("___")) {
                flushPara(para);
                addDivider();
            } else if (t.matches("^[-*+]\\s+.*")) {
                flushPara(para);
                addBlock("· " + inline(t.replaceFirst("^[-*+]\\s+", "")), th.text(), 14, false, 0, 2);
            } else if (t.matches("^\\d+[.)]\\s+.*")) {
                flushPara(para);
                addBlock(inline(t), th.text(), 14, false, 0, 2);
            } else if (raw.startsWith("    ") || raw.startsWith("\t")) {
                flushPara(para);
                addCode(line.length() > 4 ? line.substring(4) : line.trim());
            } else {
                if (isImage(t)) {
                    flushPara(para);
                    addBlock("［图片］" + imageAlt(t), th.faint(), 13, false, th.bg(), 8);
                    continue;
                }
                if (para.length() > 0) para.append("\n");
                para.append(t);
            }
        }
        if (inCode && code.length() > 0) addCode(code.toString());
        flushPara(para);
        if (table.length() > 0) addBlock(table.toString(), th.sub(), 13, true, th.card(), 8);
        if (getChildCount() == 0) addBlock("（正文为空）", th.faint(), 13, false, 0, 6);
    }

    private String rowOf(String t) {
        String body = t.substring(1, t.length() - 1);
        if (body.replace("-", "").replace(":", "").replace(" ", "").length() == 0) return "";
        String[] cells = body.split("\\|");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            String cell = inline(cells[i].trim());
            if (cell.length() == 0) continue;
            if (sb.length() > 0) sb.append("  ·  ");
            sb.append(cell);
        }
        return sb.toString();
    }

    private void flushPara(StringBuilder para) {
        if (para.length() == 0) return;
        addBlock(inline(para.toString()), th.text(), 14, false, 0, 6);
        para.setLength(0);
    }

    private void addCode(String code) {
        addBlock(code.replaceAll("\\s+$", ""), th.text(), 12, true, th.bg(), 8);
    }

    private void addDivider() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dpi(c, 1)));
        p.topMargin = Ui.dpi(c, 8);
        p.bottomMargin = Ui.dpi(c, 8);
        TextView v = new TextView(c);
        v.setBackgroundColor(th.line());
        addView(v, p);
    }

    private void addBlock(String text, int color, float sp, boolean mono, int boxColor, int gap) {
        TextView v = new TextView(c);
        v.setText(text);
        v.setTextSize(sp);
        v.setTextColor(color);
        v.setLineSpacing(Ui.dp(c, 3), 1.12f);
        if (mono) v.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = Ui.dpi(c, gap);
        p.bottomMargin = Ui.dpi(c, 2);
        if (boxColor != 0) {
            v.setBackground(Ui.round(boxColor, 6, th.line(), 0.5f, c));
            v.setPadding(Ui.dpi(c, 9), Ui.dpi(c, 7), Ui.dpi(c, 9), Ui.dpi(c, 7));
        }
        addView(v, p);
    }

    /** 行内标记剥离：**粗**、*斜*、`代码`、[文字](链接) → 文字（链接）、~~删除~~ */
    public static String inline(String s) {
        if (s == null) return "";
        String out = s;
        out = out.replaceAll("!\\[([^\\]]*)]\\([^)]*\\)", "［图片：$1］");
        out = out.replaceAll("\\[([^\\]]*)]\\(([^)]*)\\)", "$1（$2）");
        out = out.replaceAll("\\*\\*([^*]+)\\*\\*", "$1");
        out = out.replaceAll("__([^_]+)__", "$1");
        out = out.replaceAll("(?<![*\\w])\\*([^*\\n]+)\\*(?![*\\w])", "$1");
        out = out.replaceAll("~~([^~]+)~~", "$1");
        out = out.replaceAll("<[^>]+>", "");
        out = out.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">");
        return out;
    }

    private static boolean isImage(String t) {
        return t.startsWith("![") || t.startsWith("<img");
    }

    private static String imageAlt(String t) {
        int a = t.indexOf('['), b = t.indexOf(']');
        if (a >= 0 && b > a) return TextUtils.isEmpty(t.substring(a + 1, b)) ? "（无描述）" : t.substring(a + 1, b);
        return "（无描述）";
    }
}
