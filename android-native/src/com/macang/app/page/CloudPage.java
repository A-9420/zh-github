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
 * 云端（原生 tab）：我的组织 + 协作仓库，真实取数。
 * v6.1.0 起不再是「尚未原生化」的骨架页：
 *  - 我的组织：GET /user/orgs，点组织进 OrgPage 看该组织下的仓库
 *  - 协作仓库：GET /user/repos?affiliation=collaborator（owner 不是本人的私有/团队仓库）
 * 组织与协作仓库都是云端协作的真实入口，口径与网页版「云端」一致。
 */
public class CloudPage extends Page {

    private final List<Map<String, Object>> orgs = new ArrayList<Map<String, Object>>();
    private final List<GhApi.Repo> collab = new ArrayList<GhApi.Repo>();
    private boolean loaded = false, refreshing = false;
    private boolean openOrg = false, openCollab = false;   // 默认收起，只写内存

    private ScrollView scroll;
    private LinearLayout col;
    private GroupCard gOrg, gCollab;

    public CloudPage(NativeActivity h) {
        super(h);
        tabRoot = true;
    }

    public String title() { return "云端"; }

    public String subtitle() { return store.user().length() > 0 ? "@" + store.user() : ""; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) load(true);
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        scroll = sv;
        scroll.setBackgroundColor(th.bg());
        scroll.setFillViewport(true);
        col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 6), Ui.dpi(c, 12), Ui.dpi(c, 24));
        scroll.addView(col, new ScrollView.LayoutParams(-1, -2));
        render();
        if (!loaded && autoLoad("main")) load(false);
        return sv;
    }

    public void refreshNow() { load(true); }

    private void render() {
        Context c = host;
        col.removeAllViews();

        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dpi(c, 4), Ui.dpi(c, 6), Ui.dpi(c, 4), Ui.dpi(c, 6));
        TextView info = new TextView(c);
        info.setTextColor(th.sub());
        info.setTextSize(th.fontSp() - 3);
        info.setText(orgs.size() + " 个组织 · " + collab.size() + " 个协作仓库"
                + (refreshing ? " · 刷新中…" : ""));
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

        // 我的组织
        gOrg = new GroupCard(c);
        gOrg.title("我的组织", orgs.size(), true, openOrg);
        gOrg.head.onHead = new GroupCard.OnHead() {
            public void onHead(int a) {
                openOrg = !openOrg;
                gOrg.collapsed(!openOrg);
            }
        };
        fillOrg();
        gOrg.collapsed(!openOrg);
        col.addView(gOrg, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));

        // 协作仓库
        gCollab = new GroupCard(c);
        gCollab.title("协作仓库", collab.size(), true, openCollab);
        gCollab.head.onHead = new GroupCard.OnHead() {
            public void onHead(int a) {
                openCollab = !openCollab;
                gCollab.collapsed(!openCollab);
            }
        };
        fillCollab();
        gCollab.collapsed(!openCollab);
        col.addView(gCollab, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.31：组织成员 / 团队 / 权限改成原生组织面板（不再是网页版入口）
        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        GroupCard web = new GroupCard(c);
        web.title("", -1, false, false);
        web.head.setVisibility(View.GONE);
        RowItem w = new RowItem(c);
        w.set("", "组织面板", "成员 / 团队 / 权限一目了然（原生只读）");
        w.setIcon("org");
        final String org0 = orgs.isEmpty() ? "" : Json.str(orgs.get(0), "login");
        w.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                if (org0.length() == 0) { host.toast("你还没有加入任何组织"); return; }
                host.open(new OrgPanelPage(host, org0), false);
            }
        };
        web.add(w);
        col.addView(web, new LinearLayout.LayoutParams(-1, -2));
    }

    private void fillOrg() {
        if (gOrg == null) return;
        gOrg.clearRows();
        if (orgs.isEmpty()) {
            RowItem r = new RowItem(host);
            r.set("", refreshing ? "加载中…" : "还没有加入任何组织", refreshing ? "正在向 GitHub 拉取" : "点右上「刷新」重试");
            r.arrow = false;
            r.divider = false;
            gOrg.add(r);
            return;
        }
        for (Map<String, Object> o : orgs) {
            final String login = Json.str(o, "login");
            if (login.length() == 0) continue;
            RowItem r = new RowItem(host);
            r.set("", login, Json.i(o, "public_repos", 0) + " 个公开仓库"
                    + (Json.str(o, "description").length() > 0 ? " · " + Json.str(o, "description") : ""));
            r.setIcon("org");
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.open(new OrgPage(host, login), false); }
            };
            gOrg.add(r);
        }
    }

    private void fillCollab() {
        if (gCollab == null) return;
        gCollab.clearRows();
        if (collab.isEmpty()) {
            RowItem r = new RowItem(host);
            r.set("", refreshing ? "加载中…" : "没有协作仓库", refreshing ? "正在向 GitHub 拉取" : "别人邀请你协作的仓库会出现在这里");
            r.arrow = false;
            r.divider = false;
            gCollab.add(r);
            return;
        }
        for (final GhApi.Repo rp : collab) {
            RowItem r = new RowItem(host);
            r.set("", rp.name, (rp.desc != null && rp.desc.length() > 0 ? rp.desc : "（无简介）")
                    + "  ·  " + rp.owner + "  ·  ★" + Ui.num(rp.stars));
            r.setIcon(rp.private_ ? "lock" : (rp.fork ? "fork" : "folder"));
            r.right = rp.rel();
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.open(new RepoPage(host, rp.full), false); }
            };
            gCollab.add(r);
        }
    }

    private void load(boolean force) {
        // 清快照已集中到 NativeActivity.dispatchAction（v6.6.0），这里只管拉
        if (refreshing) return;
        refreshing = true;
        render();
        GhApi.orgs(1, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> items, boolean fromCache) {
                orgs.clear();
                orgs.addAll(items);
                if (fromCache) { refreshing = false; render(); return; }
                loaded = true;
                refreshing = false;
                render();
                host.refreshChrome();
            }

            public void fail(int code, String msg) {
                refreshing = false;
                render();
                host.toast(code == 401 ? "令牌失效，请重新登录" : "组织拉取失败：" + (msg.length() > 0 ? msg : ("HTTP " + code)));
            }
        });
        GhApi.collaboratorRepos(1, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> items, boolean fromCache) {
                collab.clear();
                for (Map<String, Object> m : items) {
                    GhApi.Repo r = GhApi.repoOf(m);
                    if (r.full.length() == 0) continue;
                    if (r.owner.length() > 0 && r.owner.equalsIgnoreCase(store.user())) continue;  // 自己的仓库归首页
                    collab.add(r);
                }
                if (fromCache) { render(); return; }
                render();
            }

            public void fail(int code, String msg) { }
        });
    }

    public void onShown() {
        if (loaded) render();
    }
}
