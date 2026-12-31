package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.MarkdownView;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.Map;

/**
 * README 全文（原生，v6.12.31）。
 *
 * 定位到的缺陷：RepoPage 只显示 README 前几行，读全文 openWeb。
 * 正解：`GET /repos/{full}/readme` 已经拿到 base64 全文，本页整篇渲染（MarkdownView 自绘），
 * 顶部给「大纲」跳链与「原始 Markdown」入口。
 */
public class ReadmePage extends Page {

    private final String full;
    private String md = "", fileName = "README";
    private boolean loaded = false, busy = false, raw = false;
    private String err = "";

    public ReadmePage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "说明文档"; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/readme"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); loaded = false; md = ""; err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (!loaded && !busy && autoLoad("main")) load();

        TextView tip = Ui.label(c, th, busy ? "正在取 README…" : (err.length() > 0 ? err
                : fileName + "　·　" + md.length() + " 字　·　" + (raw ? "原始 Markdown（不渲染）" : "已渲染")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        GroupCard ops = new GroupCard(c);
        ops.title("", -1, false, false);
        ops.head.setVisibility(View.GONE);
        RowItem t = new RowItem(c);
        t.set("", raw ? "切回渲染视图" : "看原始 Markdown", raw ? "按排版读" : "看源码，方便抄格式");
        t.setIcon("file");
        t.right = "切换";
        t.subLines(1);
        t.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { raw = !raw; host.rebuild(); }
        };
        ops.add(t);
        RowItem b = new RowItem(c);
        b.set("", "回到仓库首页", "文件树、提交、发布都在那儿");
        b.setIcon("repo");
        b.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new RepoPage(host, full), false); }
        };
        ops.add(b);
        col.addView(ops, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.round(th.card(), 8, th.line(), 0.5f, c));
        box.setPadding(Ui.dpi(c, 10), Ui.dpi(c, 10), Ui.dpi(c, 10), Ui.dpi(c, 10));
        if (md.length() > 0) {
            box.addView(raw ? mono(c, md) : MarkdownView.of(c, th, md, 60000),
                    new LinearLayout.LayoutParams(-1, -2));
        } else if (!busy) {
            TextView t2 = Ui.label(c, th, err.length() > 0 ? err : "这个仓库没有 README");
            t2.setTextColor(th.faint());
            box.addView(t2, new LinearLayout.LayoutParams(-1, -2));
        }
        col.addView(box, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private TextView mono(Context c, String s) {
        TextView t = Ui.label(c, th, s);
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setTextSize(Ui.sp(c, 12));
        t.setTextIsSelectable(true);
        return t;
    }

    private void load() {
        busy = true;
        err = "";
        GhApi.readme(full, new GhApi.ObjCb() {
            public void ok(Map<String, Object> m, boolean fromCache) {
                busy = false;
                loaded = true;
                fileName = Json.str(m, "name");
                String content = Json.str(m, "content");
                String enc = Json.str(m, "encoding");
                if ("base64".equals(enc) && content.length() > 0) {
                    try {
                        md = new String(android.util.Base64.decode(content.replace("\n", ""),
                                android.util.Base64.DEFAULT), "UTF-8");
                    } catch (Exception e) {
                        md = "";
                        err = "README 解码失败：" + e.getMessage();
                    }
                } else {
                    md = content;
                }
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                loaded = true;
                err = "取 README 失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
