package com.macang.app.page;

import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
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
    private Map<String, Object> data;
    private boolean busy = false;
    private String err = "";

    public FilePage(NativeActivity h, String full, String path) {
        super(h);
        this.full = full;
        this.path = path == null ? "" : path.replaceAll("^/+", "");
    }

    public String title() {
        int i = path.lastIndexOf('/');
        return i >= 0 ? path.substring(i + 1) : path;
    }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/code/" + path; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { data = null; err = ""; host.rebuild(); }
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
            if (!busy) load();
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
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            TextView body = new TextView(c);
            body.setText(withLineNumbers(text));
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
            col.addView(webRow(c), new LinearLayout.LayoutParams(-1, Ui.dpi(c, 52)));
        }
        return sv;
    }

    private RowItem webRow(Context c) {
        RowItem r = new RowItem(c);
        r.set("", "在网页版打开", "需要渲染 / 下载 / 看历史时走这条路");
        r.setIcon("link");
        r.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.openWeb("#/ghx/" + full + "/blob/" + path); }
        };
        return r;
    }

    /** v6.12.6：加行号（等宽 4 位右对齐 + 竖线），长文件也能对上位置 */
    private static String withLineNumbers(String text) {
        String[] ls = text.split("\n", -1);
        StringBuilder b = new StringBuilder(text.length() + ls.length * 7);
        for (int i = 0; i < ls.length; i++) {
            String n = String.valueOf(i + 1);
            for (int k = n.length(); k < 4; k++) b.append(' ');
            b.append(n).append(" | ").append(ls[i]);
            if (i < ls.length - 1) b.append('\n');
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
        GhApi.contentOf(full, path, new GhApi.ObjCb() {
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
