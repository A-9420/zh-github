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
 * 全网搜索三档合一（原生，v6.12.31）。
 *
 * 定位到的缺陷：首页搜索只给仓库档，用户/代码两档要 openWeb。
 * 正解：`/search/repositories`、`/search/users`、`/search/code` 三档并排一次取完，
 * 三段各自带计数与空态；代码档没 token 或超限就明说，不偷偷跳网页。
 */
public class SearchAllPage extends Page {

    private final String kw;
    private final List<Map<String, Object>> repos = new ArrayList<Map<String, Object>>();
    private final List<Map<String, Object>> users = new ArrayList<Map<String, Object>>();
    private final List<Map<String, Object>> codes = new ArrayList<Map<String, Object>>();
    private int left = 3;
    private boolean loaded = false, busy = false;
    private String errR = "", errU = "", errC = "";

    public SearchAllPage(NativeActivity h, String kw) {
        super(h);
        this.kw = kw;
    }

    public String title() { return "全网搜索"; }

    public String subtitle() { return kw; }

    public String path() { return "#/ghx/search/" + android.net.Uri.encode(kw); }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset();
            loaded = false; left = 3; errR = ""; errU = ""; errC = "";
            repos.clear(); users.clear(); codes.clear();
            host.rebuild();
        }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (!loaded && !busy && left == 3 && autoLoad("left3")) load();

        int all = repos.size() + users.size() + codes.size();
        TextView tip = Ui.label(c, th, busy ? "正在搜三档…" : (all + " 条结果　·　仓库 "
                + repos.size() + "　用户 " + users.size() + "　代码 " + codes.size()));
        tip.setTextColor(th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        col.addView(GroupCard.section(c, "仓库（" + repos.size() + "）"), new LinearLayout.LayoutParams(-1, -2));
        GroupCard gr = new GroupCard(c);
        gr.title("", -1, false, false);
        gr.head.setVisibility(View.GONE);
        if (repos.isEmpty()) gr.add(plain(c, errR.length() > 0 ? "没搜到仓库" : (busy ? "搜索中…" : "没有匹配仓库"),
                errR.length() > 0 ? errR : "按星标降序"));
        for (final Map<String, Object> m : repos) {
            String full = Json.str(m, "full_name");
            RowItem r = new RowItem(c);
            r.set("", full, (Json.str(m, "description").length() > 0 ? Json.str(m, "description") : "无描述"));
            r.setIcon("repo");
            r.right = "★ " + Json.i(m, "stargazers_count", 0);
            r.subLines(2);
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.open(new RepoPage(host, Json.str(m, "full_name")), false); }
            };
            gr.add(r);
        }
        col.addView(gr, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        col.addView(GroupCard.section(c, "用户（" + users.size() + "）"), new LinearLayout.LayoutParams(-1, -2));
        GroupCard gu = new GroupCard(c);
        gu.title("", -1, false, false);
        gu.head.setVisibility(View.GONE);
        if (users.isEmpty()) gu.add(plain(c, errU.length() > 0 ? "没搜到用户" : (busy ? "搜索中…" : "没有匹配用户"),
                errU.length() > 0 ? errU : "按匹配度"));
        for (final Map<String, Object> m : users) {
            String login = Json.str(m, "login");
            RowItem r = new RowItem(c);
            r.set("", login, Json.str(m, "type", "User"));
            r.setIcon("user");
            r.right = "主页";
            r.subLines(1);
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.open(new UserPage(host, Json.str(m, "login")), false); }
            };
            gu.add(r);
        }
        col.addView(gu, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        col.addView(GroupCard.section(c, "代码（" + codes.size() + "）"), new LinearLayout.LayoutParams(-1, -2));
        GroupCard gcode = new GroupCard(c);
        gcode.title("", -1, false, false);
        gcode.head.setVisibility(View.GONE);
        if (codes.isEmpty()) gcode.add(plain(c, errC.length() > 0 ? "没搜到代码" : (busy ? "搜索中…" : "没有匹配代码"),
                errC.length() > 0 ? errC : "代码搜索需要 token 且有速率限制"));
        for (Map<String, Object> m : codes) {
            String name = Json.str(m, "name");
            String path = Json.str(m, "path");
            String repo = Json.str(Json.obj(m.get("repository")), "full_name");
            RowItem r = new RowItem(c);
            r.set("", path.length() > 0 ? path : name, repo);
            r.setIcon("file");
            r.right = "打开";
            r.subLines(2);
            final String frepo = repo, fpath = Json.str(m, "path");
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    if (frepo.length() > 0 && fpath.length() > 0) host.open(new FilePage(host, frepo, fpath), false);
                }
            };
            gcode.add(r);
        }
        col.addView(gcode, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private RowItem plain(Context c, String a, String b) {
        RowItem r = new RowItem(c);
        r.set("", a, b);
        r.setIcon("search");
        r.arrow = false;
        r.subLines(2);
        return r;
    }

    private void load() {
        busy = true;
        left = 3;
        GhApi.searchRepos(kw, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> l, boolean fromCache) {
                repos.clear();
                if (l != null) for (Map<String, Object> m : l) if (repos.size() < 15) repos.add(m);
                errR = "";
                done();
            }

            public void fail(int code, String msg) { errR = "仓库档失败：" + GhApi.errText(code, msg); done(); }
        });
        GhApi.searchUsers(kw, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> l, boolean fromCache) {
                users.clear();
                if (l != null) for (Map<String, Object> m : l) if (users.size() < 15) users.add(m);
                errU = "";
                done();
            }

            public void fail(int code, String msg) { errU = "用户档失败：" + GhApi.errText(code, msg); done(); }
        });
        GhApi.codeSearch(kw, null, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> l, boolean fromCache) {
                codes.clear();
                if (l != null) for (Map<String, Object> m : l) if (codes.size() < 15) codes.add(m);
                errC = "";
                done();
            }

            public void fail(int code, String msg) { errC = "代码档失败：" + GhApi.errText(code, msg); done(); }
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
