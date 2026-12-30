package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.macang.app.NativeActivity;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 组织页（原生）：组织下的仓库列表。
 * 从「云端 → 我的组织 → 点组织」进入；行口径与首页一致（私有锁 / 复刻分支 / 普通文件夹）。
 */
public class OrgPage extends Page {

    private final String org;
    private final List<GhApi.Repo> list = new ArrayList<GhApi.Repo>();
    private boolean loaded = false, refreshing = false;
    private ScrollView scroll;

    public OrgPage(NativeActivity h, String org) {
        super(h);
        this.org = org;
    }

    public String title() { return org; }

    public String subtitle() { return "组织仓库"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) load(true);
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        scroll = sv;
        scroll.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 8), Ui.dpi(c, 12), Ui.dpi(c, 24));
        scroll.addView(col, new ScrollView.LayoutParams(-1, -2));

        GroupCard card = new GroupCard(c);
        card.title("仓库", list.size(), false, true);
        card.head.setVisibility(View.GONE);
        if (list.isEmpty()) {
            RowItem e = new RowItem(c);
            e.set("", refreshing ? "加载中…" : "该组织下没有可见仓库", refreshing ? "" : "点右上「刷新」重试");
            e.setIcon("org");
            e.arrow = false;
            card.add(e);
        } else {
            for (final GhApi.Repo rp : list) {
                RowItem r = new RowItem(c);
                r.set("", rp.name, (rp.desc != null && rp.desc.length() > 0 ? rp.desc : "（无简介）")
                        + "  ·  ★" + Ui.num(rp.stars) + "  ⑂" + Ui.num(rp.forks)
                        + (rp.lang != null && rp.lang.length() > 0 ? "  ·  " + rp.lang : ""));
                r.setIcon(rp.private_ ? "lock" : (rp.fork ? "fork" : "folder"));
                r.right = rp.rel();
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { host.open(new RepoPage(host, rp.full), false); }
                };
                card.add(r);
            }
        }
        col.addView(card, new LinearLayout.LayoutParams(-1, -2));

        RowItem web = new RowItem(c);
        web.set("", "组织网页版", "成员、团队、权限与设置");
        web.setIcon("globe");
        web.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.openWeb("#/cloud"); }
        };
        GroupCard webCard = new GroupCard(c);
        webCard.title("", -1, false, false);
        webCard.head.setVisibility(View.GONE);
        webCard.add(web);
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(webCard, new LinearLayout.LayoutParams(-1, -2));

        if (!loaded) load(false);
        return sv;
    }

    private void load(boolean force) {
        // v6.4.0：用户主动刷新先清掉本地快照，避免又拿旧缓存「秒开」一遍
        if (force) store.clearCache();
        if (refreshing) return;
        refreshing = true;
        GhApi.orgRepos(org, 1, new GhApi.ListCb() {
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
                host.toast("组织仓库加载失败：" + (msg.length() > 0 ? msg : ("HTTP " + code)));
            }
        });
    }
}
