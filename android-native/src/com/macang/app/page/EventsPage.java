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
 * 用户最近动态（原生，v6.12.2）。
 *
 * 定位到的缺陷：v6.12.1 的用户主页只有「资料 + 仓库列表」，看不到这个人最近在干什么；
 * 看动态必须开网页版个人页。GitHub 的 /users/{login}/events/public 是纯 JSON 事件流，
 * 原生按类型翻成人话（推送 / 点亮星标 / 建仓建分支 / 发版 / 提问题），点条目进对应原生页。
 */
public class EventsPage extends Page {

    private final String login;
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";

    public EventsPage(NativeActivity h, String login) {
        super(h);
        this.login = login;
    }

    public String title() { return "最近动态"; }

    public String subtitle() { return "@" + login; }

    public String path() { return "#/ghx/user/" + login + "/events"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); items.clear(); load(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, busy ? "正在取动态…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "这个人最近没有公开动态" : items.size() + " 条 · 点一条进对应页面")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard g = new GroupCard(c);
            g.title("动态", items.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : items) {
                String type = Json.str(m, "type");
                Map<String, Object> repo = Json.obj(m.get("repo"));
                final String full = Json.str(repo, "name");
                Map<String, Object> payload = Json.obj(m.get("payload"));
                String at = Json.str(m, "created_at");
                String day = at.length() >= 10 ? at.substring(0, 10) : "";

                RowItem r = new RowItem(c);
                r.set("", typeText(type, payload), full + (day.length() > 0 ? "　·　" + day : ""));
                r.setIcon(iconOf(type));
                r.arrow = full.length() > 0;
                r.subLines(2);
                if (full.length() > 0) {
                    r.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) { host.open(new RepoPage(host, full), false); }
                    };
                }
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        if (items.isEmpty() && !busy && autoLoad("b1")) load();
        return sv;
    }

    /** 事件类型 → 一句人话（不认识的类型原样给英文名，不编造含义） */
    private String typeText(String type, Map<String, Object> p) {
        if ("PushEvent".equals(type)) {
            int n = Json.i(p, "size", 0);
            String ref = Json.str(p, "ref").replace("refs/heads/", "");
            return "推送了 " + (n > 0 ? n + " 个提交" : "提交") + (ref.length() > 0 ? "到 " + ref : "");
        }
        if ("WatchEvent".equals(type)) return "点亮了星标";
        if ("CreateEvent".equals(type)) {
            String refType = Json.str(p, "ref_type");
            String ref = Json.str(p, "ref");
            if ("repository".equals(refType)) return "建了新仓库";
            if ("branch".equals(refType)) return "建了分支 " + ref;
            if ("tag".equals(refType)) return "建了标签 " + ref;
            return "新建了 " + refType;
        }
        if ("ReleaseEvent".equals(type)) {
            String tag = Json.str(Json.obj(p.get("release")), "tag_name");
            return "发了新版本" + (tag.length() > 0 ? " " + tag : "");
        }
        if ("IssuesEvent".equals(type)) {
            String act = Json.str(p, "action");
            Map<String, Object> is = Json.obj(p.get("issue"));
            int num = Json.i(is, "number", 0);
            String a = "opened".equals(act) ? "提了新问题" : ("closed".equals(act) ? "关闭了问题" : "更新了问题");
            return a + (num > 0 ? " #" + num : "");
        }
        if ("PullRequestEvent".equals(type)) {
            int num = Json.i(Json.obj(p.get("pull_request")), "number", 0);
            return "合并请求有变动" + (num > 0 ? " #" + num : "");
        }
        if ("ForkEvent".equals(type)) return "复刻了这个仓库";
        return type;
    }

    private String iconOf(String type) {
        if ("PushEvent".equals(type)) return "commit";
        if ("WatchEvent".equals(type)) return "star";
        if ("CreateEvent".equals(type)) return "plus";
        if ("ReleaseEvent".equals(type)) return "tag";
        if ("IssuesEvent".equals(type)) return "issue";
        if ("PullRequestEvent".equals(type)) return "pull";
        if ("ForkEvent".equals(type)) return "fork";
        return "bolt";
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.userEvents(login, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取动态失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
