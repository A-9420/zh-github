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
 * 团队成员（原生，v6.12.21）。
 *
 * 定位到的缺陷：组织页能列出团队，但点进团队只有「网页版」一条路 ——
 * 而 `GET /orgs/{org}/teams/{slug}/members` 就是个成员数组，原生列表完全够。
 */
public class TeamPage extends Page {

    private final String org, slug;
    private final List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";

    public TeamPage(NativeActivity h, String org, String slug) {
        super(h);
        this.org = org;
        this.slug = slug;
    }

    public String title() { return "团队 " + slug; }

    public String subtitle() { return org + (items.isEmpty() ? "" : "　·　" + items.size() + " 人"); }

    public String path() { return "#/ghx/org/" + org + "/teams/" + slug; }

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

        if (items.isEmpty() && !busy && err.length() == 0 && autoLoad("b1")) load();

        TextView tip = Ui.label(c, th, busy ? "正在取成员…" : (err.length() > 0 ? err
                : (items.isEmpty() ? "这个团队没有直接成员（成员可能都来自子团队）" : items.size() + " 人")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard g = new GroupCard(c);
            g.title("", -1, false, false);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : items) {
                String login = Json.str(m, "login");
                RowItem r = new RowItem(c);
                r.set("", login, "成员");
                r.setIcon("user");
                r.right = "看";
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { host.open(new UserPage(host, Json.str(m, "login")), false); }
                };
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        } else if (err.length() > 0) {
            GroupCard e = new GroupCard(c);
            e.title("", -1, false, false);
            e.head.setVisibility(View.GONE);
            RowItem r = new RowItem(c);
            r.set("", "成员列表需要组织权限", "只有组织成员且令牌带 read:org 才看得到；换令牌或去网页版");
            r.setIcon("info");
            r.arrow = false;
            r.subLines(2);
            e.add(r);
            col.addView(e, new LinearLayout.LayoutParams(-1, -2));
        }
        return sv;
    }

    private void load() {
        busy = true;
        err = "";
        GhApi.teamMembers(org, slug, 1, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items.clear();
                if (list != null) items.addAll(list);
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取成员失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
