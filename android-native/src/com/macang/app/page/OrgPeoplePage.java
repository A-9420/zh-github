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
 * 组织成员 / 团队（原生，v6.12.7）。
 *
 * 定位到的缺陷：v6.12.x 的 OrgPage 只有仓库列表，「这个组织有哪些人、有哪些团队」
 * 一律交网页版 —— 而这两个接口只是成员数组与团队数组，原生列表完全够。
 * 成员点进原生 UserPage；团队没有独立原生页，点一条进网页版团队页（此处如实标注）。
 */
public class OrgPeoplePage extends Page {

    public static final String MODE_MEMBERS = "members";
    public static final String MODE_TEAMS = "teams";

    private final String org;
    private final String mode;
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";

    public OrgPeoplePage(NativeActivity h, String org, String mode) {
        super(h);
        this.org = org == null ? "" : org;
        this.mode = MODE_TEAMS.equals(mode) ? MODE_TEAMS : MODE_MEMBERS;
    }

    public String title() { return MODE_TEAMS.equals(mode) ? "团队" : "成员"; }

    public String subtitle() { return org; }

    public String path() { return "#/ghx/org/" + org + "/" + mode; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); items.clear(); err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, busy ? "正在取列表…" : (err.length() > 0 ? err
                : (items.size() == 0 ? (MODE_TEAMS.equals(mode) ? "看不到团队（或该组织没有团队）"
                : "看不到成员（需要组织成员权限）") : items.size() + " 项")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard g = new GroupCard(c);
            g.title(title(), items.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : items) {
                if (MODE_TEAMS.equals(mode)) {
                    final String slug = Json.str(m, "slug");
                    String name = Json.str(m, "name");
                    String desc = Json.str(m, "description");
                    String perm = Json.str(m, "permission");
                    RowItem r = new RowItem(c);
                    r.set("", name.length() > 0 ? name : slug,
                            (desc.length() > 0 ? desc : "（无说明）") + (perm.length() > 0 ? "　·　" + perm : ""));
                    r.setIcon("org");
                    r.right = "看";
                    r.subLines(2);
                    r.onRow = new RowItem.OnRow() {
                        // v6.12.21：团队成员原生化（/orgs/{org}/teams/{slug}/members）
                        public void onRow(RowItem it) {
                            host.open(new TeamPage(host, org, slug), false);
                        }
                    };
                    g.add(r);
                } else {
                    final String who = Json.str(m, "login");
                    RowItem r = new RowItem(c);
                    r.set("", who, "组织成员 · 点开看资料与公开仓库");
                    r.setIcon("user");
                    r.right = "主页";
                    r.subLines(1);
                    r.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            if (who.length() == 0) return;
                            host.open(new UserPage(host, who), false);
                        }
                    };
                    g.add(r);
                }
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        if (items.isEmpty() && !busy && autoLoad("b1")) load();
        return sv;
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.ListCb cb = new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取列表失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        };
        if (MODE_TEAMS.equals(mode)) GhApi.orgTeams(org, cb); else GhApi.orgMembers(org, cb);
    }
}
