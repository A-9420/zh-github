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

        // v6.12.7：成员 / 团队 原生化入口
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard people = new GroupCard(c);
        people.title("", -1, false, false);
        people.head.setVisibility(View.GONE);
        RowItem mem = new RowItem(c);
        mem.set("", "成员", "这个组织有哪些人（原生列表）");
        mem.setIcon("user");
        mem.right = "列出";
        mem.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new OrgPeoplePage(host, org, OrgPeoplePage.MODE_MEMBERS), false); }
        };
        people.add(mem);
        RowItem tm = new RowItem(c);
        tm.set("", "团队", "团队名 / 说明 / 权限（点进网页版团队页）");
        tm.setIcon("org");
        tm.right = "列出";
        tm.divider = false;
        tm.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new OrgPeoplePage(host, org, OrgPeoplePage.MODE_TEAMS), false); }
        };
        people.add(tm);
        col.addView(people, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        RowItem web = new RowItem(c);
        web.set("", "组织面板", "成员、团队、权限（原生只读）");
        web.setIcon("org");
        web.right = "面板";
        web.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new OrgPanelPage(host, org), false); }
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
