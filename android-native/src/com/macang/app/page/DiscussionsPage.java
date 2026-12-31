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
 * 讨论区列表（原生，v6.12.21）。
 *
 * 定位到的缺陷：Discussions 在原生侧完全没有入口，只能进网页版。
 * REST 没有 discussions，只有 GraphQL `repository.discussions`；
 * 本页按「最近更新」取 30 条，支持「只未回答」与按分类筛。
 *
 * 诚实边界：GraphQL 没有「只未回答」的服务端过滤参数，所以未答是**本地筛**，
 * 只作用于已经取回的那几页 —— 页面上明写这一点，不假装是全量。
 */
public class DiscussionsPage extends Page {

    private final String full;
    private final List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private final List<Map<String, Object>> cats = new ArrayList<Map<String, Object>>();
    private String cursor = "";
    private boolean hasNext = false, busy = false, catBusy = false;
    private String err = "";
    private boolean onlyUnanswered = false;
    private String cat = "";                 // 空 = 全部分类

    public DiscussionsPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "讨论"; }

    public String subtitle() { return full + (items.isEmpty() ? "" : "　·　" + items.size() + " 条"); }

    public String path() { return "#/ghx/repo/" + full + "/discussions"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); items.clear(); cursor = ""; err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (cats.isEmpty() && !catBusy && autoLoad("cats")) loadCats();

        int shown = 0, un = 0;
        for (Map<String, Object> m : items) {
            if (cat.length() > 0 && !cat.equals(Json.str(Json.obj(m.get("category")), "name"))) continue;
            shown++;
            if (!"true".equals(String.valueOf(m.get("isAnswered")))) un++;
        }
        String head = busy ? "正在取讨论…" : (err.length() > 0 ? err
                : "已取 " + items.size() + " 条 · 显示 " + shown + " 条 · 其中未回答 " + un + " 条"
                + (hasNext ? " · 还有更多" : " · 到底了"));
        TextView tip = Ui.label(c, th, head);
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        // 筛选
        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        GroupCard filt = new GroupCard(c);
        filt.title("", -1, false, false);
        filt.head.setVisibility(View.GONE);
        RowItem f1 = new RowItem(c);
        f1.set("", "只未回答", onlyUnanswered ? "开 · 本机筛已取回的这几页（GraphQL 没有服务端未答过滤）"
                : "关 · 回答过与未回答的都显示");
        f1.setIcon("issue");
        f1.right = onlyUnanswered ? "开" : "关";
        f1.subLines(2);
        f1.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { onlyUnanswered = !onlyUnanswered; host.rebuild(); }
        };
        filt.add(f1);
        if (!cats.isEmpty()) {
            StringBuilder names = new StringBuilder("全部");
            for (Map<String, Object> m : cats) names.append(" / ").append(Json.str(m, "name"));
            RowItem f2 = new RowItem(c);
            f2.set("", "按分类", "当前：" + (cat.length() == 0 ? "全部" : cat) + "　·　可选 " + names);
            f2.setIcon("tag");
            f2.right = "切换";
            f2.subLines(2);
            f2.divider = false;
            f2.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { cycleCat(); }
            };
            filt.add(f2);
        }
        col.addView(filt, new LinearLayout.LayoutParams(-1, -2));

        // 列表
        if (items.isEmpty() && !busy && err.length() == 0) load(false && autoLoad("b1"));
        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard g = new GroupCard(c);
            g.title("", -1, false, false);
            g.head.setVisibility(View.GONE);
            int n = 0;
            for (final Map<String, Object> m : items) {
                String cn = Json.str(Json.obj(m.get("category")), "name");
                if (cat.length() > 0 && !cat.equals(cn)) continue;
                boolean answered = "true".equals(String.valueOf(m.get("isAnswered")));
                if (onlyUnanswered && answered) continue;
                RowItem r = new RowItem(c);
                String author = Json.str(Json.obj(m.get("author")), "login");
                int cmN = Json.i(Json.obj(m.get("comments")), "totalCount", 0);
                r.set("", "#" + Json.i(m, "number", 0) + "　" + Json.str(m, "title"),
                        (cn.length() > 0 ? cn + "　·　" : "") + (answered ? "已回答" : "未回答")
                                + "　·　" + cmN + " 条回复"
                                + (author.length() > 0 ? "　·　@" + author : ""));
                r.setIcon(answered ? "check" : "issue");
                r.right = "看";
                r.subLines(2);
                final int num = Json.i(m, "number", 0);
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { host.open(new DiscussionPage(host, full, num), false); }
                };
                g.add(r);
                n++;
            }
            if (n == 0) {
                RowItem empty = new RowItem(c);
                empty.set("", "当前筛选下没有条目", "把「只未回答」关掉、或分类改回「全部」");
                empty.setIcon("info");
                empty.arrow = false;
                empty.subLines(2);
                g.add(empty);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));

            if (hasNext) {
                col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
                GroupCard more = new GroupCard(c);
                more.title("", -1, false, false);
                more.head.setVisibility(View.GONE);
                RowItem mr = new RowItem(c);
                mr.set("", busy ? "正在加载…" : "加载更多", "按最近更新往下翻 30 条");
                mr.setIcon("refresh");
                mr.right = busy ? "" : "加载";
                mr.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { if (!busy) load(true); }
                };
                more.add(mr);
                col.addView(more, new LinearLayout.LayoutParams(-1, -2));
            }
        }
        return sv;
    }

    private void cycleCat() {
        if (cats.isEmpty()) return;
        if (cat.length() == 0) {
            cat = Json.str(cats.get(0), "name");
        } else {
            int idx = -1;
            for (int i = 0; i < cats.size(); i++) {
                if (cat.equals(Json.str(cats.get(i), "name"))) { idx = i; break; }
            }
            cat = idx + 1 >= cats.size() ? "" : Json.str(cats.get(idx + 1), "name");
        }
        host.toast("分类：" + (cat.length() == 0 ? "全部" : cat));
        host.rebuild();
    }

    private void loadCats() {
        catBusy = true;
        GhApi.discussionCategories(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                catBusy = false;
                cats.clear();
                cats.addAll(list);
                host.rebuild();
            }

            public void fail(int code, String msg) { catBusy = false; }
        });
    }

    private void load(final boolean append) {
        if (busy) return;
        busy = true;
        if (!append) err = "";
        GhApi.discussions(full, append ? cursor : "", new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                if (!append) items.clear();
                String cur = cursor;
                boolean more = hasNext;
                for (Map<String, Object> m : list) {
                    cur = Json.str(m, "_cursor");
                    more = "true".equals(String.valueOf(m.get("_hasNext")));
                    m.remove("_cursor");
                    m.remove("_hasNext");
                    items.add(m);
                }
                if (list.size() > 0) { cursor = cur; hasNext = more; }
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取讨论失败：" + GhApi.errText(code, msg)
                        + (code == 0 ? "（讨论区需要 GraphQL，令牌不支持时只能去网页版）" : "");
                host.rebuild();
            }
        });
    }
}
