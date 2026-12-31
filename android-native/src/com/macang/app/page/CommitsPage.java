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
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 仓库提交列表（原生，v6.12.1）：GET /repos/{full}/commits，最近 30 条。
 * 每条给短 sha、首行 message、作者、日期；点一条交回网页版看 diff（diff 渲染永久留 H5）。
 */
public class CommitsPage extends Page {

    private final String full;
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";

    public CommitsPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "提交"; }

    public String subtitle() { return full; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { items.clear(); load(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, busy ? "正在取提交…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "这个仓库还没有提交" : items.size() + " 条 · 点一条看改了什么")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard g = new GroupCard(c);
            g.title("最近提交", items.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : items) {
                String sha = Json.str(m, "sha");
                Map<String, Object> cm = Json.obj(m.get("commit"));
                Map<String, Object> au = Json.obj(cm.get("author"));
                Map<String, Object> gh = Json.obj(m.get("author"));
                String msg = Json.str(cm, "message");
                int nl = msg.indexOf('\n');
                String first = nl >= 0 ? msg.substring(0, nl) : msg;
                String who = Json.str(gh, "login");
                if (who.length() == 0) who = Json.str(au, "name");
                String date = Json.str(au, "date");
                RowItem r = new RowItem(c);
                r.set("", (first.length() > 0 ? first : "（无提交信息）"),
                        (sha.length() >= 7 ? sha.substring(0, 7) : sha) + "　·　" + who
                                + (date.length() >= 10 ? "　·　" + date.substring(0, 10) : ""));
                r.subLines(2);
                r.setIcon("commit");
                r.right = "看";
                final String shaFull = sha;
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (shaFull.length() == 0) return;
                        host.open(new CommitPage(host, full, shaFull), false);   // v6.12.2：改动统计原生
                    }
                };
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        if (items.isEmpty() && !busy) load();
        return sv;
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.commits(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取提交失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
