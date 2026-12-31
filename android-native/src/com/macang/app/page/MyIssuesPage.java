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
 * 我的问题 / 合并请求聚合页（原生，v6.12.4）。
 *
 * 定位到的缺陷：v6.12.0 的 IssuesPage 只能按「某个仓库」看问题，跨仓库的「分派给我的 / 我提的 / 提到我的」
 * 完全没有 —— 而这正是每天要处理的那一堆。GitHub 的 /issues?filter=assigned|created|mentioned 一次给全，
 * 返回里带 pull_request 字段的就是 PR，本页按此自动区分并都列出来（PR 点进原生 PullPage）。
 */
public class MyIssuesPage extends Page {

    private String filter = "assigned";
    private String state = "open";
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";

    public MyIssuesPage(NativeActivity h) {
        super(h);
    }

    /** v6.12.15：从通知页「指派给我的议题」进来时直接落到 assigned 档 */
    public MyIssuesPage(NativeActivity h, String filter) {
        super(h);
        if (filter != null && filter.length() > 0) this.filter = filter;
    }

    public String title() { return "我的问题"; }

    public String subtitle() {
        return ("assigned".equals(filter) ? "分派给我" : ("created".equals(filter) ? "我提的" : "提到我"))
                + " · " + ("open".equals(state) ? "未关闭" : ("closed".equals(state) ? "已关闭" : "全部"));
    }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public String path() { return "#/ghx/myissues"; }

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
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 8), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        LinearLayout bar1 = new LinearLayout(c);
        bar1.setOrientation(LinearLayout.HORIZONTAL);
        String[][] fs = {{"assigned", "分派我"}, {"created", "我提的"}, {"mentioned", "提到我"}};
        for (final String[] f : fs) {
            TextView b = Ui.button(c, th, filter.equals(f[0]) ? f[1] + " ✓" : f[1]);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { filter = f[0]; items.clear(); err = ""; host.rebuild(); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (bar1.getChildCount() > 0) lp.leftMargin = Ui.dpi(c, 8);
            bar1.addView(b, lp);
        }
        col.addView(bar1, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout bar2 = new LinearLayout(c);
        bar2.setOrientation(LinearLayout.HORIZONTAL);
        String[][] ss = {{"open", "未关闭"}, {"closed", "已关闭"}, {"all", "全部"}};
        for (final String[] f : ss) {
            TextView b = Ui.button(c, th, state.equals(f[0]) ? f[1] + " ✓" : f[1]);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { state = f[0]; items.clear(); err = ""; host.rebuild(); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (bar2.getChildCount() > 0) lp.leftMargin = Ui.dpi(c, 8);
            bar2.addView(b, lp);
        }
        LinearLayout.LayoutParams b2lp = new LinearLayout.LayoutParams(-1, -2);
        b2lp.topMargin = Ui.dpi(c, 8);
        col.addView(bar2, b2lp);

        TextView tip = Ui.label(c, th, busy ? "正在取…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "没有符合条件的问题" : items.size() + " 条 · 问题与合并请求都在这里")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        tip.setPadding(0, Ui.dpi(c, 10), 0, 0);
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard g = new GroupCard(c);
            g.title("清单", items.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : items) {
                final String full = Json.str(Json.obj(m.get("repository")), "full_name");
                final int num = Json.i(m, "number", 0);
                boolean pr = m.get("pull_request") != null;
                String title = Json.str(m, "title");
                String user = Json.str(Json.obj(m.get("user")), "login");
                String upd = Json.str(m, "updated_at");
                String st2 = Json.str(m, "state");
                RowItem r = new RowItem(c);
                r.set("", (pr ? "PR " : "") + "#" + num + "  " + title,
                        full + "　·　@" + user + (upd.length() >= 10 ? "　·　" + upd.substring(0, 10) : ""));
                r.setIcon(pr ? "pull" : "issue");
                r.right = "closed".equals(st2) ? "已关闭" : "进行中";
                r.subLines(2);
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (num <= 0 || full.length() == 0) return;
                        if (m.get("pull_request") != null) host.open(new PullPage(host, full, num), false);
                        else host.open(new IssuePage(host, full, num), false);
                    }
                };
                g.add(r);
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
        GhApi.myIssues(filter, state, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取清单失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
