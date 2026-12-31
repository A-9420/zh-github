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
 * 人员全量分页（原生，v6.12.31）。
 *
 * 定位到的缺陷：组织/仓库人员超过 100 人时，页面提示「去网页看全部」并 openWeb。
 * 正解：`?per_page=100&page=N` 本来就能翻，自己翻页即可；页脚给出「当前 N 人 · 下一页」。
 * 参数 kind = "repo"（协作者）或 "org"（组织成员）。
 */
public class PeopleAllPage extends Page {

    private final String kind, owner;
    private final List<Map<String, Object>> people = new ArrayList<Map<String, Object>>();
    private boolean loaded = false, busy = false, noMore = false;
    private String err = "";
    private int page = 1;

    public PeopleAllPage(NativeActivity h, String kind, String owner) {
        super(h);
        this.kind = kind == null ? "repo" : kind;
        this.owner = owner;
    }

    public String title() { return "org".equals(kind) ? "组织成员（全部）" : "协作者（全部）"; }

    public String subtitle() { return owner; }

    public String path() { return "#/ghx/" + ("org".equals(kind) ? "org/" + owner + "/members" : "repo/" + owner + "/collaborators"); }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); loaded = false; page = 1; noMore = false; people.clear(); err = ""; host.rebuild(); }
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

        TextView tip = Ui.label(c, th, busy ? "正在取第 " + page + " 页…" : (err.length() > 0 ? err
                : (people.size() + " 人（每页 100）" + (noMore ? " · 已到底" : " · 还有下一页"))));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        GroupCard g = new GroupCard(c);
        g.title("", -1, false, false);
        g.head.setVisibility(View.GONE);
        if (people.isEmpty()) {
            RowItem r = new RowItem(c);
            r.set("", busy ? "读取中…" : "没有可见成员", err.length() > 0 ? err : "权限不足或列表为空");
            r.setIcon("user");
            r.arrow = false;
            r.subLines(2);
            g.add(r);
        }
        for (Map<String, Object> m : people) {
            final String login = Json.str(m, "login");
            RowItem r = new RowItem(c);
            r.set("", login, "第 " + page + " 页" + ("admin".equals(Json.str(m, "role_name")) ? "　·　管理员" : ""));
            r.setIcon("user");
            r.right = "主页";
            r.subLines(2);
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.open(new UserPage(host, login), false); }
            };
            g.add(r);
        }
        col.addView(g, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard ops = new GroupCard(c);
        ops.title("", -1, false, false);
        ops.head.setVisibility(View.GONE);
        RowItem nx = new RowItem(c);
        nx.set("", noMore ? "已经到底了" : (busy ? "正在加载…" : "下一页"), noMore ? "共 " + people.size() + " 人"
                : "继续取第 " + (page + 1) + " 页（追加，不覆盖）");
        nx.setIcon("arrow");
        nx.right = noMore ? "" : "下一页";
        nx.subLines(2);
        nx.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { next(); }
        };
        ops.add(nx);
        RowItem back = new RowItem(c);
        back.set("", "回到原页面", "org".equals(kind) ? "组织面板" : "仓库协作设置");
        back.setIcon("back");
        back.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                if ("org".equals(kind)) host.open(new OrgPanelPage(host, owner), false);
                else host.open(new CollaboratorsPage(host, owner), false);
            }
        };
        ops.add(back);
        col.addView(ops, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void next() {
        if (busy || noMore) { host.toast(noMore ? "没有更多了" : "正在加载…"); return; }
        page++;
        loaded = false;
        host.rebuild();
    }

    private void load() {
        busy = true;
        err = "";
        GhApi.ListCb cb = new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> l, boolean fromCache) {
                busy = false;
                loaded = true;
                if (l == null || l.isEmpty()) {
                    noMore = true;
                    if (page > 1) page--;
                } else {
                    if (page == 1) people.clear();
                    people.addAll(l);
                    if (l.size() < 100) noMore = true;
                }
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                loaded = true;
                if (page > 1) page--;
                err = "取人员失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        };
        if ("org".equals(kind)) GhApi.orgMembersPaged(owner, page, cb);
        else GhApi.collaboratorsPaged(owner, page, cb);
    }
}
