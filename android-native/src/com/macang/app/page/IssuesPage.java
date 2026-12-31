package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.core.Pin;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 仓库问题列表（原生，v6.12.0）。
 * 仓库页原来「问题」一行直接跳网页版；现在先给原生列表（开/全部/已关三档 + 标签 + 时间），
 * 点某一条才交回 H5 看正文与评论（Markdown、@、附件那套仍留网页）。
 *
 * v6.12.8：补分页 —— 原来只取第一页 30 条，第 31 条之后的问题在原生侧根本看不到，滚到底也没路。
 * 现在滚到底自动续下一页（per_page=30 + page），按编号去重，没有更多就明说「已经到底」。
 */
public class IssuesPage extends Page {

    private final String full;
    private String state = "open";
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private final Set<Integer> seen = new HashSet<Integer>();
    private int page = 1;
    private boolean more = true;          // 上一页是否满页（决定还有没有下一页）
    private boolean busy = false;
    private boolean loadingMore = false;
    private String err = "";
    // v6.12.9：服务端筛选（关键词走搜索接口，标签/指派人走列表接口参数）
    private String kw = "", labels = "", assignee = "";
    private boolean filterOpen = false;
    // v6.12.14：本地置顶（id = 仓库全名#编号）
    private boolean pinMode = false;

    public IssuesPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "问题"; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/issues"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { autoLoadReset(); reset(); }
    }

    private void reset() {
        items.clear();
        seen.clear();
        page = 1;
        more = true;
        err = "";
        load();
    }

    public View build() {
        Context c = host;
        final ScrollView sv = Ui.scroll(c);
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
                    seen.clear();
                    page = 1;
                    more = true;
                    err = "";
                    host.rebuild();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (bar.getChildCount() > 0) lp.leftMargin = Ui.dpi(c, 8);
            bar.addView(b, lp);
        }
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.9：筛选卡（关键词 / 标签 / 指派人）—— 原来只能按开关三个状态看，想筛标签只能开网页版
        GroupCard fc = new GroupCard(c);
        fc.title("筛选" + filterSummary(), -1, true, filterOpen);
        fc.head.onHead = new GroupCard.OnHead() {
            public void onHead(int a) {
                filterOpen = !filterOpen;
                fc.collapsed(!filterOpen);
            }
        };
        fc.collapsed(!filterOpen);
        if (filterOpen) {
            final android.widget.EditText kwE = Ui.edit(c, th, "关键词（走搜索接口，title/正文都算）");
            kwE.setText(kw);
            kwE.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s2, int a, int b, int d2) { }
                public void onTextChanged(CharSequence s2, int a, int b, int d2) { }
                public void afterTextChanged(android.text.Editable e2) { kw = e2.toString(); }
            });
            RowItem kwRow = new RowItem(c);
            kwRow.set("", "关键词", "留空=不按关键词过滤");
            kwRow.setIcon("search");
            kwRow.arrow = false;
            fc.add(kwRow);
            LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(-1, -2);
            klp.leftMargin = Ui.dpi(c, 12);
            klp.rightMargin = Ui.dpi(c, 12);
            klp.bottomMargin = Ui.dpi(c, 6);
            fc.body.addView(kwE, new LinearLayout.LayoutParams(klp));

            final android.widget.EditText lbE = Ui.edit(c, th, "标签（逗号分隔，如 bug,help wanted）");
            lbE.setText(labels);
            lbE.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s2, int a, int b, int d2) { }
                public void onTextChanged(CharSequence s2, int a, int b, int d2) { }
                public void afterTextChanged(android.text.Editable e2) { labels = e2.toString(); }
            });
            RowItem lbRow = new RowItem(c);
            lbRow.set("", "标签", "多个标签是「同时具备」的关系");
            lbRow.setIcon("tag");
            lbRow.arrow = false;
            fc.add(lbRow);
            fc.body.addView(lbE, new LinearLayout.LayoutParams(klp));

            final android.widget.EditText asE = Ui.edit(c, th, "指派人登录名（如 octocat）");
            asE.setText(assignee);
            asE.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s2, int a, int b, int d2) { }
                public void onTextChanged(CharSequence s2, int a, int b, int d2) { }
                public void afterTextChanged(android.text.Editable e2) { assignee = e2.toString(); }
            });
            RowItem asRow = new RowItem(c);
            asRow.set("", "指派人", "只看指派给某个人的");
            asRow.setIcon("user");
            asRow.arrow = false;
            fc.add(asRow);
            fc.body.addView(asE, new LinearLayout.LayoutParams(klp));

            RowItem apply = new RowItem(c);
            apply.set("", "应用筛选", "清空列表后按条件重新取第一页");
            apply.setIcon("check");
            apply.right = "应用";
            apply.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { reset(); }
            };
            fc.add(apply);
            RowItem clear = new RowItem(c);
            clear.set("", "清空筛选", "回到只看状态三档");
            clear.setIcon("close");
            clear.right = "清空";
            clear.divider = false;
            clear.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    kw = ""; labels = ""; assignee = "";
                    reset();
                }
            };
            fc.add(clear);
        }
        LinearLayout.LayoutParams fclp = new LinearLayout.LayoutParams(-1, -2);
        fclp.topMargin = Ui.dpi(c, 10);
        col.addView(fc, fclp);

        TextView tip = Ui.label(c, th, busy && items.isEmpty() ? "正在取问题…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "没有符合条件的问题" : items.size() + " 条（第 " + page + " 页已取）· 点一条看正文与评论")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        tip.setPadding(0, Ui.dpi(c, 10), 0, 0);
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
        // v6.12.34：首次取数、一条数据都没有时先出骨架，别让整页空着
        if (busy && items.isEmpty()) col.addView(com.macang.app.ui.Skeleton.list(c, th, 5),
                new LinearLayout.LayoutParams(-1, -2));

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
            GroupCard pinG = new GroupCard(c);
            pinG.title("置顶", -1, false, false);
            pinG.head.setVisibility(View.GONE);
            RowItem pinRow = new RowItem(c);
            pinRow.set("", pinMode ? "退出置顶管理" : "置顶管理",
                    pinMode ? "点一行 = 置顶或取消置顶（不打开详情）"
                            : "已置顶 " + Pin.count(Pin.ISSUE) + " 条 · 置顶的排最前，翻页后也认编号");
            pinRow.setIcon("star");
            pinRow.right = pinMode ? "退出" : "管理";
            pinRow.subLines(2);
            pinRow.divider = false;
            pinRow.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { pinMode = !pinMode; host.rebuild(); }
            };
            pinG.add(pinRow);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
            plp.topMargin = Ui.dpi(c, 8);
            col.addView(pinG, plp);
        }

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard g = new GroupCard(c);
            g.title(state.equals("open") ? "未关闭" : (state.equals("closed") ? "已关闭" : "全部"), items.size(), false, true);
            g.head.setVisibility(View.GONE);
            List<Map<String, Object>> view = Pin.reorder(Pin.ISSUE, items, new Pin.IdOf<Map<String, Object>>() {
                public String id(Map<String, Object> m) { return full + "#" + Json.i(m, "number", 0); }
            });
            for (final Map<String, Object> m : view) {
                final int num = Json.i(m, "number", 0);
                String title = Json.str(m, "title");
                String user = Json.str(Json.obj(m.get("user")), "login");
                String labels = labelText(m);
                String upd = Json.str(m, "updated_at");
                int comments = Json.i(m, "comments", 0);
                boolean pinned = Pin.has(Pin.ISSUE, full + "#" + num);
                RowItem r = new RowItem(c);
                r.set(pinned ? "★" : "", "#" + num + "  " + title,
                        (labels.length() > 0 ? labels + "\n" : "") + "@" + user + "　·　💬" + comments
                                + (upd.length() >= 10 ? "　·　" + upd.substring(0, 10) : ""));
                r.subLines(labels.length() > 0 ? 2 : 1);
                r.setIcon("issue");
                r.right = pinMode ? (pinned ? "取消置顶" : "置顶") : "看";
                if (pinned) r.emojiColor = th.accent();
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (pinMode) { Pin.toggle(Pin.ISSUE, full + "#" + num); host.rebuild(); return; }
                        host.open(new IssuePage(host, full, num), false);   // v6.12.2：正文与评论原生
                    }
                };
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        // v6.12.8：续页行 —— 滚到接近底部自动触发，也可以手动点
        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        GroupCard pg = new GroupCard(c);
        pg.title("", -1, false, false);
        pg.head.setVisibility(View.GONE);
        RowItem moreRow = new RowItem(c);
        moreRow.setIcon("refresh");
        if (loadingMore) {
            moreRow.set("", "正在取下一页…", "第 " + (page + 1) + " 页");
            moreRow.right = "取中";
        } else if (!more) {
            moreRow.set("", "已经到底了", "共 " + items.size() + " 条，没有更多问题");
            moreRow.right = "完";
            moreRow.arrow = false;
        } else {
            moreRow.set("", "加载下一页", "滚到底自动加载 · 也可点这里");
            moreRow.right = "下一页";
            moreRow.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { loadMore(); }
            };
        }
        pg.add(moreRow);
        col.addView(pg, new LinearLayout.LayoutParams(-1, -2));

        if (items.isEmpty() && !busy && autoLoad("b1")) load();

        // 滚到底自动续页：只认「内容确实比屏幕长」的情况，避免首屏就狂拉
        sv.getViewTreeObserver().addOnScrollChangedListener(new ViewTreeObserver.OnScrollChangedListener() {
            public void onScrollChanged() {
                if (!more || loadingMore || busy) return;
                View ch = sv.getChildCount() > 0 ? sv.getChildAt(0) : null;
                if (ch == null) return;
                int slack = Ui.dpi(host, 240);
                if (ch.getHeight() <= sv.getHeight() + Ui.dpi(host, 8)) return;
                if (sv.getScrollY() + sv.getHeight() >= ch.getHeight() - slack) loadMore();
            }
        });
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
        GhApi.ListCb cb0 = new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                seen.clear();
                for (Map<String, Object> m : list) seen.add(Json.i(m, "number", 0));
                more = list.size() >= 30;       // 满页才可能有下一页
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取问题失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        };
        if (kw.trim().length() > 0) GhApi.searchIssues(full, kw, page, cb0);
        else GhApi.issuesFiltered(full, state, labels, assignee, page, cb0);
    }

    /** 筛选摘要（列在筛选组标题上，收起也能一眼看到当前条件） */
    private String filterSummary() {
        StringBuilder b = new StringBuilder();
        if (kw.trim().length() > 0) b.append(" · 词「").append(kw.trim()).append("」");
        if (labels.trim().length() > 0) b.append(" · 标签 ").append(labels.trim());
        if (assignee.trim().length() > 0) b.append(" · 指派给 ").append(assignee.trim());
        return b.length() == 0 ? "（无）" : b.toString();
    }

    /** v6.12.8：续下一页，按编号去重后追加 */
    private void loadMore() {
        if (loadingMore || busy || !more) return;
        loadingMore = true;
        final int want = page + 1;
        host.rebuild();
        GhApi.ListCb cb1 = new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                loadingMore = false;
                int add = 0;
                for (Map<String, Object> m : list) {
                    int n = Json.i(m, "number", 0);
                    if (seen.contains(n)) continue;
                    seen.add(n);
                    items.add(m);
                    add++;
                }
                page = want;
                more = list.size() >= 30;
                if (add == 0 && !more) host.toast("已经到底了");
                host.rebuild();
            }

            public void fail(int code, String msg) {
                loadingMore = false;
                err = "取第 " + want + " 页失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        };
        if (kw.trim().length() > 0) GhApi.searchIssues(full, kw, want, cb1);
        else GhApi.issuesFiltered(full, state, labels, assignee, want, cb1);
    }
}
