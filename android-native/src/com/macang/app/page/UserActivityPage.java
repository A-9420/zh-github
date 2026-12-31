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
 * 用户动态时间线（原生，v6.12.31）。
 *
 * 定位到的缺陷：UserPage 只给贡献格与仓库列表，想看「TA 最近干了什么」只能 openWeb。
 * 正解：`GET /users/{login}/events/public` 的 type + repo + created_at 就够拼出时间线，
 * 行点进去直达该仓库（PushEvent 直达提交列表）。
 */
public class UserActivityPage extends Page {

    private final String login;
    private final List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean loaded = false, busy = false;
    private String err = "";

    public UserActivityPage(NativeActivity h, String login) {
        super(h);
        this.login = login;
    }

    public String title() { return "动态"; }

    public String subtitle() { return login; }

    public String path() { return "#/ghx/user/" + login + "/activity"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); loaded = false; items.clear(); err = ""; host.rebuild(); }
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

        TextView tip = Ui.label(c, th, busy ? "正在取动态…" : (err.length() > 0 ? err
                : (items.size() + " 条公开动态 · 按时间倒序")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        GroupCard g = new GroupCard(c);
        g.title("", -1, false, false);
        g.head.setVisibility(View.GONE);
        if (items.isEmpty()) {
            RowItem r = new RowItem(c);
            r.set("", busy ? "读取中…" : "没有公开动态", "公开事件只在 push / star / fork 等动作产生");
            r.setIcon("activity");
            r.arrow = false;
            r.subLines(2);
            g.add(r);
        }
        for (Map<String, Object> e : items) {
            final String type = Json.str(e, "type");
            final String repo = Json.str(Json.obj(e.get("repo")), "name");
            String created = Json.str(e, "created_at");
            String when = created.length() >= 16 ? created.substring(0, 16).replace('T', ' ') : "";
            int n = Json.arr(Json.obj(e.get("payload")).get("commits")).size();
            RowItem r = new RowItem(c);
            r.set("", zh(type) + (n > 0 ? "（" + n + " 个提交）" : ""), repo + (when.length() > 0 ? "　·　" + when : ""));
            r.setIcon(iconOf(type));
            r.right = "仓库";
            r.subLines(2);
            if (repo != null && repo.indexOf('/') > 0) {
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if ("PushEvent".equals(type)) host.open(new CommitsPage(host, repo), false);
                        else host.open(new RepoPage(host, repo), false);
                    }
                };
            }
            g.add(r);
        }
        col.addView(g, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard back = new GroupCard(c);
        back.title("", -1, false, false);
        back.head.setVisibility(View.GONE);
        RowItem b = new RowItem(c);
        b.set("", "回到个人主页", "仓库、星标、贡献格在那儿");
        b.setIcon("user");
        b.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new UserPage(host, login), false); }
        };
        back.add(b);
        col.addView(back, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private static String zh(String type) {
        if ("PushEvent".equals(type)) return "推送";
        if ("WatchEvent".equals(type)) return "星标";
        if ("ForkEvent".equals(type)) return "复刻";
        if ("CreateEvent".equals(type)) return "新建分支或标签";
        if ("DeleteEvent".equals(type)) return "删除分支或标签";
        if ("IssuesEvent".equals(type)) return "操作问题";
        if ("IssueCommentEvent".equals(type)) return "评论问题";
        if ("PullRequestEvent".equals(type)) return "操作合并请求";
        if ("PullRequestReviewEvent".equals(type)) return "评审合并请求";
        if ("ReleaseEvent".equals(type)) return "发布版本";
        if ("PublicEvent".equals(type)) return "仓库转公开";
        if ("MemberEvent".equals(type)) return "成员变动";
        if ("GollumEvent".equals(type)) return "改 wiki";
        return type == null || type.length() == 0 ? "动态" : type.replace("Event", "");
    }

    private static String iconOf(String type) {
        if ("PushEvent".equals(type)) return "commit";
        if ("WatchEvent".equals(type)) return "star";
        if ("ForkEvent".equals(type)) return "fork";
        if ("PullRequestEvent".equals(type) || "PullRequestReviewEvent".equals(type)) return "pull";
        if ("IssuesEvent".equals(type) || "IssueCommentEvent".equals(type)) return "issue";
        if ("ReleaseEvent".equals(type)) return "tag";
        return "activity";
    }

    private void load() {
        busy = true;
        err = "";
        GhApi.userEvents(login, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> l, boolean fromCache) {
                busy = false;
                loaded = true;
                items.clear();
                if (l != null) items.addAll(l);
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                loaded = true;
                err = "取动态失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
