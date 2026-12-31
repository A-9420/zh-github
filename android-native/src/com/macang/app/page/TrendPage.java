package com.macang.app.page;

import android.content.Context;
import android.view.Gravity;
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
 * 热门（原生 tab）：GitHub 搜索 API 的真实趋势榜。
 * 口径：stars:>200 且近 7 天有推送，按星标降序取前 50 —— 与网页版「热门」同一取数逻辑。
 * 每条显示星标数；点行进仓库详情（后续域仍是 H5，但入口是原生）。
 */
public class TrendPage extends Page {

    private final List<GhApi.Repo> list = new ArrayList<GhApi.Repo>();
    private boolean loaded = false, refreshing = false;
    private ScrollView scroll;

    public TrendPage(NativeActivity h) {
        super(h);
        tabRoot = true;
    }

    public String title() { return "热门"; }

    public String subtitle() { return "近 7 天有推送 · 星标降序"; }

    public String[] actions() { return new String[]{"refresh", "search", "theme"}; }   // v6.12.0：顶部可搜

    public void onAction(String key) {
        if ("refresh".equals(key)) load(true);
        else if ("search".equals(key)) host.open(new SearchPage(host, ""), false);   // v6.12.0：原生搜索
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        scroll = sv;
        scroll.setBackgroundColor(th.bg());
        scroll.setFillViewport(true);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 6), Ui.dpi(c, 12), Ui.dpi(c, 24));
        scroll.addView(col, new ScrollView.LayoutParams(-1, -2));

        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dpi(c, 4), Ui.dpi(c, 6), Ui.dpi(c, 4), Ui.dpi(c, 6));
        TextView info = new TextView(c);
        info.setTextColor(th.sub());
        info.setTextSize(th.fontSp() - 3);
        info.setText(list.isEmpty() ? (refreshing ? "正在拉取热门…" : "还没有数据")
                : "共 " + list.size() + " 个 · 按星标降序" + (refreshing ? " · 刷新中…" : ""));
        head.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView rf = new TextView(c);
        rf.setText("⟳ 刷新");
        rf.setTextColor(th.accent());
        rf.setTextSize(th.fontSp() - 3);
        rf.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 6), Ui.dpi(c, 6), Ui.dpi(c, 6));
        rf.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { load(true); }
        });
        head.addView(rf, new LinearLayout.LayoutParams(-2, -2));
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));
        col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));

        GroupCard card = new GroupCard(c);
        card.title("趋势", list.size(), false, true);
        card.head.setVisibility(View.GONE);
        if (list.isEmpty()) {
            RowItem e = new RowItem(c);
            e.set("", refreshing ? "加载中…" : "趋势榜为空", refreshing ? "正在向 GitHub 搜索 API 取数" : "点右上「刷新」重试");
            e.setIcon("trend");
            e.arrow = false;
            card.add(e);
        } else {
            for (int i = 0; i < list.size(); i++) {
                final GhApi.Repo rp = list.get(i);
                RowItem r = new RowItem(c);
                r.set("", rp.full, (rp.desc != null && rp.desc.length() > 0 ? rp.desc : "（无简介）")
                        + (rp.lang != null && rp.lang.length() > 0 ? "  ·  " + rp.lang : ""));
                r.setIcon("star");
                r.right = "#" + (i + 1) + "  ★" + Ui.num(rp.stars);
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { host.open(new RepoPage(host, rp.full), false); }
                };
                card.add(r);
            }
        }
        col.addView(card, new LinearLayout.LayoutParams(-1, -2));

        RowItem web = new RowItem(c);
        web.set("", "搜索仓库 / 用户 / 代码", "三档合一，全部原生取数");
        web.setIcon("search");
        web.right = "搜索";
        web.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new SearchAllPage(host, ""), false); }
        };
        GroupCard webCard = new GroupCard(c);
        webCard.title("", -1, false, false);
        webCard.head.setVisibility(View.GONE);
        webCard.add(web);
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(webCard, new LinearLayout.LayoutParams(-1, -2));

        if (!loaded && autoLoad("main")) load(false);
        return sv;
    }

    private void load(boolean force) {
        // 清快照已集中到 NativeActivity.dispatchAction（v6.6.0），这里只管拉
        if (refreshing) return;
        refreshing = true;
        GhApi.trending(7, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> items, boolean fromCache) {
                list.clear();
                for (Map<String, Object> m : items) {
                    GhApi.Repo r = GhApi.repoOf(m);
                    if (r.full.length() > 0) list.add(r);
                }
                loaded = true;
                refreshing = false;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                refreshing = false;
                loaded = true;                 // 失败也要落定，否则重建会再次触发拉取（无限重试）
                host.rebuild();
                host.toast("趋势加载失败：" + (msg.length() > 0 ? msg : ("HTTP " + code)));
            }
        });
    }
}
