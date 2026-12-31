package com.macang.app.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.macang.app.core.Theme;

/**
 * v6.12.31：逐行 diff 视图（零三方依赖）。
 *
 * 输入是 GitHub 的 unified patch 文本。规则：
 *  - `@@` 头用强调色，`+` 绿底、`-` 红底、其余灰底
 *  - 横向滚动而不是折行：diff 折行会毁掉对齐，必须能左右拖
 *  - 行号按 patch 里的 hunk 头推算，右侧给出新文件里的行号
 */
public final class DiffView extends LinearLayout {

    private final Context c;
    private final Theme th;

    public DiffView(Context ctx, Theme theme) {
        super(ctx);
        c = ctx;
        th = theme;
        setOrientation(VERTICAL);
    }

    public static DiffView of(Context c, Theme th, String patch) {
        DiffView v = new DiffView(c, th);
        v.render(patch);
        return v;
    }

    public void render(String patch) {
        removeAllViews();
        if (patch == null || patch.trim().length() == 0) {
            TextView none = new TextView(c);
            none.setText("（这个文件没有可显示的文本差异：二进制、重命名或只有模式变化）");
            none.setTextSize(12);
            none.setTextColor(th.faint());
            none.setPadding(Ui.dpi(c, 9), Ui.dpi(c, 8), Ui.dpi(c, 9), Ui.dpi(c, 8));
            addView(none, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        String[] lines = patch.replace("\r\n", "\n").split("\n", -1);
        int oldNo = 0, newNo = 0;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.startsWith("@@")) {
                int[] pair = hunkStart(line);
                oldNo = pair[0];
                newNo = pair[1];
                addRow(line, th.accent(), Ui.alpha(th.accent(), 26), "");
            } else if (line.startsWith("+++") || line.startsWith("---") || line.startsWith("diff ")
                    || line.startsWith("index ") || line.startsWith("new file")
                    || line.startsWith("deleted file") || line.startsWith("similarity")
                    || line.startsWith("rename ")) {
                addRow(line, th.faint(), th.bg(), "");
            } else if (line.startsWith("+")) {
                addRow(line, th.ok_(), Ui.alpha(th.ok_(), 26), String.valueOf(newNo));
                newNo++;
            } else if (line.startsWith("-")) {
                addRow(line, th.danger(), Ui.alpha(th.danger(), 26), String.valueOf(oldNo));
                oldNo++;
            } else if (line.startsWith("\\")) {
                addRow(line, th.faint(), 0, "");
            } else {
                addRow(line.length() == 0 ? " " : line, th.text(), 0, String.valueOf(newNo));
                oldNo++;
                newNo++;
            }
        }
    }

    private void addRow(String text, int color, int bg, String no) {
        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);

        TextView num = new TextView(c);
        num.setText(no);
        num.setTextSize(11);
        num.setTypeface(Typeface.MONOSPACE);
        num.setTextColor(th.faint());
        num.setPadding(Ui.dpi(c, 6), Ui.dpi(c, 3), Ui.dpi(c, 6), Ui.dpi(c, 3));
        row.addView(num, new LinearLayout.LayoutParams(Ui.dpi(c, 34), -2));

        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(12);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextColor(color);
        tv.setSingleLine(true);
        tv.setPadding(0, Ui.dpi(c, 3), Ui.dpi(c, 10), Ui.dpi(c, 3));
        row.addView(tv, new LinearLayout.LayoutParams(-2, -2));

        if (bg != 0) row.setBackgroundColor(bg);
        hs.addView(row, new LinearLayout.LayoutParams(-2, -2));
        addView(hs, new LinearLayout.LayoutParams(-1, -2));
    }

    /** `@@ -12,7 +12,9 @@` → {12, 12} */
    private static int[] hunkStart(String head) {
        int[] out = new int[]{0, 0};
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("@@ -(\\d+)(?:,\\d+)? \\+(\\d+)(?:,\\d+)? @@").matcher(head);
        if (m.find()) {
            try {
                out[0] = Integer.parseInt(m.group(1));
                out[1] = Integer.parseInt(m.group(2));
            } catch (Exception ignore) { }
        }
        return out;
    }
}
