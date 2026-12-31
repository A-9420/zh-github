package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 我的星标（原生，v6.12.1）。
 * v6.12.0 让星标能点了，但「星标到哪去了」还得去网页版看。这一页把 GET /user/starred 拉出来，
 * 一行一个仓库，点行进原生仓库页（可在里面直接取消星标，回来列表自动少一条）。
 */
public class StarredPage extends Page {

    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";

    public StarredPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "我的星标"; }

    public String subtitle() { return items.size() > 0 ? items.size() + " 个仓库" : ""; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { items.clear(); load(); }
    }

    public void onShown() {
        // 从仓库页取消星标回来，列表要跟着变：每次展示都重拉一次（有缓存先秒开）
        if (!busy && items.size() > 0) load();
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, busy ? "正在取星标列表…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "还没有星标的仓库（去仓库页点「星标这个仓库」）" : "点一行进仓库页，可在里面取消星标")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard g = new GroupCard(c);
            g.title("星标仓库", items.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : items) {
                final GhApi.Repo rp = GhApi.repoOf(m);
                RowItem r = new RowItem(c);
                String desc = rp.desc == null || rp.desc.length() == 0 ? "（无简介）" : rp.desc;
                r.set("", rp.full, desc + "\n★" + Ui.num(rp.stars) + "　⑂" + Ui.num(rp.forks)
                        + (rp.lang.length() > 0 ? "　·　" + rp.lang : "")
                        + (rp.private_ ? "　·　私有" : "")
                        + (rp.archived ? "　·　已归档" : ""));
                r.subLines(2);
                r.setIcon(rp.archived ? "archive" : (rp.fork ? "fork" : "star"));
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (rp.full.length() == 0) return;
                        host.open(new RepoPage(host, rp.full), false);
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
        GhApi.starredRepos(1, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取星标失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
