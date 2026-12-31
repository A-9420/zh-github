package com.macang.app.page;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.CrashLog;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.Ui;

/**
 * 崩溃日志（原生，v6.12.27 D9/T25）。
 *
 * 以前设置页只给一行「crash.log N 字节，点行复制」，手机上根本看不出写了什么，
 * 于是"故意崩一次 → 重进看日志"这条验收只能靠猜。这里把全文摊开：头六要素
 * （时间 / 版本+code / 机型 / 系统 / 线程 / 路由·页面·最近请求）＋ 堆栈，可整段复制。
 */
public class CrashLogPage extends Page {

    private String note = "";

    public CrashLogPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "崩溃日志"; }

    public String subtitle() { return "写入 files/crash.log"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { note = ""; host.rebuild(); }
        if ("copy".equals(key)) { copy(true); }
    }

    private void copy(boolean toast) {
        String txt = CrashLog.read(host);
        if (txt.length() == 0) { host.toast("还没有崩溃记录"); return; }
        try {
            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("macang-crash", txt));
            if (toast) host.toast("已复制全文（" + txt.length() + " 字）");
            note = "已复制 " + txt.length() + " 字，可直接粘贴给排查方";
        } catch (Throwable e) {
            note = "复制失败：" + e.getMessage();
        }
        host.rebuild();
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        String txt = CrashLog.read(host);
        long size = CrashLog.size(host);

        TextView tip = Ui.label(c, th, note.length() > 0 ? note
                : (txt.length() == 0 ? "还没有崩溃记录（清数据或换包后为空属正常）"
                : size + " 字节 · 保存最近一次崩溃，超 200KB 自动重写"));
        tip.setTextColor(note.length() > 0 ? th.ok_() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (txt.length() > 0) {
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.topMargin = Ui.dpi(c, 8);

            TextView copyBtn = Ui.button(c, th, "复制全文");
            copyBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { copy(true); }
            });
            row.addView(copyBtn, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView clearBtn = Ui.button(c, th, "清空");
            clearBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    CrashLog.clear(host);
                    note = "已清空";
                    host.rebuild();
                }
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1f);
            clp.leftMargin = Ui.dpi(c, 6);
            row.addView(clearBtn, clp);
            col.addView(row, rlp);

            GroupCard card = new GroupCard(c);
            card.title("全文", txt.split("\n").length, false, true);
            card.head.setVisibility(View.GONE);
            TextView body = new TextView(c);
            body.setText(txt);
            body.setTextSize(Ui.sp(c, 11.5f));
            body.setTextColor(th.text());
            body.setTypeface(Typeface.MONOSPACE);
            body.setLineSpacing(Ui.dpi(c, 2), 1f);
            body.setTextIsSelectable(true);
            body.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 14));
            card.body.addView(body, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, -2);
            glp.topMargin = Ui.dpi(c, 10);
            col.addView(card, glp);
        }
        return sv;
    }
}
