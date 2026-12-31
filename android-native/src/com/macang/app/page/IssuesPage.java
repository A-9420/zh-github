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
 * 仓库问题列表（原生，v6.12.0）。
 * 仓库页原来「问题」一行直接跳网页版；现在先给原生列表（开/全部/已关三档 + 标签 + 时间），
 * 点某一条才交回 H5 看正文与评论（Markdown、@、附件那套仍留网页）。
 */
public class IssuesPage extends Page {

    private final String full;
    private String state = "open";
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";

    public IssuesPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "问题"; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/issues"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { items.clear(); load(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 8), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        String[][] sts = {{"open", "未关闭"}, {"all", "全部"}, {"closed", "已关闭"}};
        for (final String[] st2 : sts) {
            TextView b = Ui.button(c, th, state.equals(st2[0]) ? st2[1] + " ✓" : st2[1]);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    state = st2[0];
                    items.clear();
                    err = "";
                    host.rebuild();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (bar.getChildCount() > 0) lp.leftMargin = Ui.dpi(c, 8);
            bar.addView(b, lp);
        }
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, busy ? "正在取问题…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "没有符合条件的问题" : items.size() + " 条 · 点一条看正文与评论")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        tip.setPadding(0, Ui.dpi(c, 10), 0, 0);
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.5：新建问题入口（原生表单，不再回网页版）
        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        GroupCard nb = new GroupCard(c);
        nb.title("", -1, false, false);
        nb.head.setVisibility(View.GONE);
        RowItem ni = new RowItem(c);
        ni.set("", "新建问题", "标题 + 正文，提交后直接进详情");
        ni.setIcon("plus");
        ni.right = "写";
        ni.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new NewIssuePage(host, full), false); }
        };
        nb.add(ni);
        col.addView(nb, new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard g = new GroupCard(c);
            g.title(state.equals("open") ? "未关闭" : (state.equals("closed") ? "已关闭" : "全部"), items.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : items) {
                final int num = Json.i(m, "number", 0);
                String title = Json.str(m, "title");
                String user = Json.str(Json.obj(m.get("user")), "login");
                String labels = labelText(m);
                String upd = Json.str(m, "updated_at");
                int comments = Json.i(m, "comments", 0);
                RowItem r = new RowItem(c);
                r.set("", "#" + num + "  " + title,
                        (labels.length() > 0 ? labels + "\n" : "") + "@" + user + "　·　💬" + comments
                                + (upd.length() >= 10 ? "　·　" + upd.substring(0, 10) : ""));
                r.subLines(labels.length() > 0 ? 2 : 1);
                r.setIcon("issue");
                r.right = "看";
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        host.open(new IssuePage(host, full, num), false);   // v6.12.2：正文与评论原生
                    }
                };
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        if (items.isEmpty() && !busy) load();
        return sv;
    }

    private String labelText(Map<String, Object> m) {
        List<Object> ls = Json.arr(m.get("labels"));
        StringBuilder b = new StringBuilder();
        for (Object o : ls) {
            Map<String, Object> l = Json.obj(o);
            String n = Json.str(l, "name");
            if (n.length() == 0) continue;
            if (b.length() > 0) b.append(" · ");
            b.append(n);
        }
        return b.toString();
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.issues(full, state, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取问题失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
