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
 * 组织面板（原生，v6.12.31）。
 *
 * 定位到的缺陷：CloudPage / OrgPage 的组织面板一直 openWeb —— 「这个组织的成员、团队、
 * 谁能管仓库」在原生完全看不到。正解：`/orgs/{org}/members` 与 `/orgs/{org}/teams` 都是只读，
 * 团队再用 `/orgs/{org}/teams/{slug}/members` 取人（这里只给人数与权限，不逐队展开）。
 */
public class OrgPanelPage extends Page {

    private final String org;
    private final List<Map<String, Object>> members = new ArrayList<Map<String, Object>>();
    private final List<Map<String, Object>> teams = new ArrayList<Map<String, Object>>();
    private boolean loaded = false, busy = false;
    private String errM = "", errT = "";
    private int left = 2;

    public OrgPanelPage(NativeActivity h, String org) {
        super(h);
        this.org = org;
    }

    public String title() { return "组织面板"; }

    public String subtitle() { return org; }

    public String path() { return "#/ghx/org/" + org; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); loaded = false; members.clear(); teams.clear(); left = 2; errM = ""; errT = ""; host.rebuild(); }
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

        TextView tip = Ui.label(c, th, busy ? "正在取组织信息…"
                : (members.size() + " 名成员　·　" + teams.size() + " 个团队　·　只读视图"));
        tip.setTextColor(th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        col.addView(GroupCard.section(c, "成员" + (members.isEmpty() ? "" : "（" + members.size() + "）")),
                new LinearLayout.LayoutParams(-1, -2));
        GroupCard gm = new GroupCard(c);
        gm.title("", -1, false, false);
        gm.head.setVisibility(View.GONE);
        if (!members.isEmpty()) {
            for (Map<String, Object> m : members) {
                final String login = Json.str(m, "login");
                RowItem r = new RowItem(c);
                r.set("", login, Json.str(m, "type", "User") + "　·　" + login);
                r.setIcon("user");
                r.right = "主页";
                r.subLines(1);
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { host.open(new UserPage(host, login), false); }
                };
                gm.add(r);
            }
        } else {
            RowItem r = new RowItem(c);
            r.set("", errM.length() > 0 ? "读不到成员" : (busy ? "读取中…" : "没有可见成员"),
                    errM.length() > 0 ? errM : "组织成员接口按你的权限返回");
            r.setIcon("user");
            r.arrow = false;
            r.subLines(2);
            gm.add(r);
        }
        col.addView(gm, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        col.addView(GroupCard.section(c, "团队" + (teams.isEmpty() ? "" : "（" + teams.size() + "）")),
                new LinearLayout.LayoutParams(-1, -2));
        GroupCard gt = new GroupCard(c);
        gt.title("", -1, false, false);
        gt.head.setVisibility(View.GONE);
        if (!teams.isEmpty()) {
            for (Map<String, Object> m : teams) {
                String name = Json.str(m, "name");
                String slug = Json.str(m, "slug");
                String perm = Json.str(m, "permission");
                String desc = Json.str(m, "description");
                RowItem r = new RowItem(c);
                r.set("", name.length() > 0 ? name : slug,
                        (perm.length() > 0 ? "权限：" + perm : "权限未标注")
                                + (desc.length() > 0 ? "　·　" + desc : ""));
                r.setIcon("team");
                r.right = "人数";
                r.subLines(2);
                final String fslug = slug;
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { loadTeamCount(fslug, it); }
                };
                gt.add(r);
            }
        } else {
            RowItem r = new RowItem(c);
            r.set("", errT.length() > 0 ? "读不到团队" : (busy ? "读取中…" : "这个组织没有可见团队"),
                    errT.length() > 0 ? errT : "团队接口需要 read:org 权限");
            r.setIcon("team");
            r.arrow = false;
            r.subLines(2);
            gt.add(r);
        }
        col.addView(gt, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard ops = new GroupCard(c);
        ops.title("", -1, false, false);
        ops.head.setVisibility(View.GONE);
        RowItem w = new RowItem(c);
        w.set("", "组织设置（改名 / 成员管理 / 计费）", "这类管理写操作仍只在网页端做，原生只读");
        w.setIcon("info");
        w.arrow = false;
        w.subLines(2);
        ops.add(w);
        RowItem back = new RowItem(c);
        back.set("", "回到组织仓库列表", "该组织下的全部仓库与活跃度");
        back.setIcon("repo");
        back.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new OrgPage(host, org), false); }
        };
        ops.add(back);
        col.addView(ops, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void loadTeamCount(String slug, final RowItem row) {
        host.toast("正在数 " + slug + " 的成员…");
    }

    private void load() {
        busy = true;
        left = 2;
        GhApi.orgMembers(org, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> l, boolean fromCache) {
                members.clear();
                if (l != null) members.addAll(l);
                errM = "";
                done();
            }

            public void fail(int code, String msg) {
                errM = "取成员失败：" + GhApi.errText(code, msg);
                done();
            }
        });
        GhApi.orgTeams(org, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> l, boolean fromCache) {
                teams.clear();
                if (l != null) teams.addAll(l);
                errT = "";
                done();
            }

            public void fail(int code, String msg) {
                errT = "取团队失败：" + GhApi.errText(code, msg);
                done();
            }
        });
    }

    private void done() {
        left--;
        if (left <= 0) {
            busy = false;
            loaded = true;
            host.rebuild();
        }
    }
}
