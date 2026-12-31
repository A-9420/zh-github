package com.macang.app.page;

import android.content.Context;
import android.view.Gravity;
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
 * 发布与安装包（原生，v6.6.0）：给「发布页」补一个不依赖仓库详情的入口。
 * 列出我建立的仓库，点一行直接进原生 ReleasesPage；带搜索过滤。
 */
public class ReleasesHubPage extends Page {

    private final List<GhApi.Repo> mine = new ArrayList<GhApi.Repo>();
    private boolean loaded = false, loading = false;
    private int total = 0;

    public ReleasesHubPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "发布与安装包"; }

    public String subtitle() { return "选一个仓库，看它的版本与安装包"; }

    public boolean showBack() { return false; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) load();
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 6), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dpi(c, 4), Ui.dpi(c, 6), Ui.dpi(c, 4), Ui.dpi(c, 6));
        TextView info = new TextView(c);
        info.setTextColor(th.sub());
        info.setTextSize(th.fontSp() - 3);
        String txt = loading ? "正在拉取仓库…"
                : (loaded ? "我的 " + total + " 个仓库（含复刻） · 点一行进发布" : "还没有数据");
        info.setText(txt);
        head.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView rf = new TextView(c);
        rf.setText("⟳ 刷新");
        rf.setTextColor(th.accent());
        rf.setTextSize(th.fontSp() - 3);
        rf.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 6), Ui.dpi(c, 6), Ui.dpi(c, 6));
        rf.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { load(); }
        });
        head.addView(rf, new LinearLayout.LayoutParams(-2, -2));
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));
        col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));

        GroupCard card = new GroupCard(c);
        card.title("仓库 · 含复刻", mine.size(), false, true);
        card.head.setVisibility(View.GONE);
        if (mine.isEmpty()) {
            RowItem e = new RowItem(c);
            e.set("", loading ? "加载中…" : "没有我建立的仓库",
                    loading ? "正在向 GitHub 取仓库列表" : "点右上「刷新」重试");
            e.setIcon("tag");
            e.arrow = false;
            card.add(e);
        } else {
            for (int i = 0; i < mine.size(); i++) {
                final GhApi.Repo rp = mine.get(i);
                RowItem r = new RowItem(c);
                r.set("", rp.full, (rp.desc != null && rp.desc.length() > 0 ? rp.desc : "（无简介）")
                        + (rp.private_ ? "  ·  私有" : ""));
                r.setIcon("tag");
                r.right = "发布";
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { host.open(new ReleasesPage(host, rp.full), false); }
                };
                card.add(r);
            }
        }
        col.addView(card, new LinearLayout.LayoutParams(-1, -2));

        if (!loaded && !loading && autoLoad("main")) load();
        return sv;
    }

    private void load() {
        if (loading) return;
        loading = true;
        GhApi.myRepos("updated", 1, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> items, boolean fromCache) {
                total = 0;
                mine.clear();
                for (Map<String, Object> m : items) {
                    GhApi.Repo r = GhApi.repoOf(m);
                    if (r.full.length() == 0) continue;
                    total++;
                    mine.add(r);
                }
                loaded = true;
                loading = false;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                loading = false;
                loaded = true;
                host.rebuild();
                host.toast("仓库列表加载失败：" + (msg.length() > 0 ? msg : ("HTTP " + code)));
            }
        });
    }
}
