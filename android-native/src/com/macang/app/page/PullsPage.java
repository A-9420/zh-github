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
 * 合并请求列表（原生，v6.12.1）：GET /repos/{full}/pulls，开 / 关 / 全部三档。
 * 列表给编号、标题、作者、草稿标记、更新时间；点一条交回网页版看 diff 与评论。
 */
public class PullsPage extends Page {

    private final String full;
    private String state = "open";
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";

    public PullsPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "合并请求"; }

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
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 8), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        String[][] sts = {{"open", "进行中"}, {"closed", "已关闭"}, {"all", "全部"}};
        for (final String[] st2 : sts) {
            TextView b = Ui.button(c, th, state.equals(st2[0]) ? st2[1] + " ✓" : st2[1]);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    state = st2[0];
                    items.clear();
                    err = "";
                    host.rebuild();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (bar.getChildCount() > 0) lp.leftMargin = Ui.dpi(c, 8);
            bar.addView(b, lp);
        }
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, busy ? "正在取合并请求…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "没有符合条件的分支合并" : items.size() + " 条 · 点一条看改了哪些文件")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        tip.setPadding(0, Ui.dpi(c, 10), 0, 0);
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard g = new GroupCard(c);
            g.title(state.equals("open") ? "进行中" : (state.equals("closed") ? "已关闭" : "全部"), items.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : items) {
                final int num = Json.i(m, "number", 0);
                String title = Json.str(m, "title");
                String user = Json.str(Json.obj(m.get("user")), "login");
                boolean draft = Json.bool(m, "draft", false);
                boolean merged = Json.str(m, "merged_at").length() > 0;
                String stt = Json.str(m, "state");
                String upd = Json.str(m, "updated_at");
                String stateText = merged ? "已合并" : ("open".equals(stt) ? "进行中" : "已关闭");
                RowItem r = new RowItem(c);
                r.set("", "#" + num + "  " + title + (draft ? "（草稿）" : ""),
                        "@" + user + "　·　" + stateText
                                + (upd.length() >= 10 ? "　·　" + upd.substring(0, 10) : ""));
                r.subLines(2);
                r.setIcon("pull");
                r.right = merged ? "已合并" : stateText;
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        host.open(new PullPage(host, full, num), false);    // v6.12.2：文件与评论原生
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
        GhApi.pulls(full, state, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取合并请求失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
