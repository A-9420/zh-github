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
 * 合并请求列表（原生，v6.12.1）：GET /repos/{full}/pulls，开 / 关 / 全部三档。
 * 列表给编号、标题、作者、草稿标记、更新时间；点一条进原生 PullPage 看文件与评论。
 *
 * v6.12.8：补分页 —— 原来只取第一页 30 条，滚到底也没有下一页；现在滚到底自动续（按编号去重）。
 */
public class PullsPage extends Page {

    private final String full;
    private String state = "open";
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private final Set<Integer> seen = new HashSet<Integer>();
    private int page = 1;
    private boolean more = true;
    private boolean busy = false;
    private boolean loadingMore = false;
    private String err = "";
    private boolean pinMode = false;

    public PullsPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "合并请求"; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/pulls"; }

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
        String[][] sts = {{"open", "进行中"}, {"closed", "已关闭"}, {"all", "全部"}};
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

        TextView tip = Ui.label(c, th, busy && items.isEmpty() ? "正在取合并请求…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "没有符合条件的分支合并" : items.size() + " 条（第 " + page + " 页已取）· 点一条看改了哪些文件")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        tip.setPadding(0, Ui.dpi(c, 10), 0, 0);
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
        // v6.12.34：首次取数、一条数据都没有时先出骨架，别让整页空着
        if (busy && items.isEmpty()) col.addView(com.macang.app.ui.Skeleton.list(c, th, 5),
                new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            GroupCard pinG = new GroupCard(c);
            pinG.title("置顶", -1, false, false);
            pinG.head.setVisibility(View.GONE);
            RowItem pinRow = new RowItem(c);
            pinRow.set("", pinMode ? "退出置顶管理" : "置顶管理",
                    pinMode ? "点一行 = 置顶或取消置顶（不打开详情）"
                            : "已置顶 " + Pin.count(Pin.PULL) + " 条 · 置顶的排最前，翻页后也认编号");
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
            g.title(state.equals("open") ? "进行中" : (state.equals("closed") ? "已关闭" : "全部"), items.size(), false, true);
            g.head.setVisibility(View.GONE);
            List<Map<String, Object>> view = Pin.reorder(Pin.PULL, items, new Pin.IdOf<Map<String, Object>>() {
                public String id(Map<String, Object> m) { return full + "#" + Json.i(m, "number", 0); }
            });
            for (final Map<String, Object> m : view) {
                final int num = Json.i(m, "number", 0);
                String title = Json.str(m, "title");
                String user = Json.str(Json.obj(m.get("user")), "login");
                boolean draft = Json.bool(m, "draft", false);
                boolean merged = Json.str(m, "merged_at").length() > 0;
                String stt = Json.str(m, "state");
                String upd = Json.str(m, "updated_at");
                String stateText = merged ? "已合并" : ("open".equals(stt) ? "进行中" : "已关闭");
                boolean pinned = Pin.has(Pin.PULL, full + "#" + num);
                RowItem r = new RowItem(c);
                r.set(pinned ? "★" : "", "#" + num + "  " + title + (draft ? "（草稿）" : ""),
                        "@" + user + "　·　" + stateText
                                + (upd.length() >= 10 ? "　·　" + upd.substring(0, 10) : ""));
                r.subLines(2);
                r.setIcon("pull");
                r.right = pinMode ? (pinned ? "取消置顶" : "置顶") : (merged ? "已合并" : stateText);
                if (pinned) r.emojiColor = th.accent();
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (pinMode) { Pin.toggle(Pin.PULL, full + "#" + num); host.rebuild(); return; }
                        host.open(new PullPage(host, full, num), false);    // v6.12.2：文件与评论原生
                    }
                };
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        // v6.12.8：续页行（滚到底自动、也可手点）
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
            moreRow.set("", "已经到底了", "共 " + items.size() + " 条，没有更多合并请求");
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

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.pullsPaged(full, state, page, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                seen.clear();
                for (Map<String, Object> m : list) seen.add(Json.i(m, "number", 0));
                more = list.size() >= 30;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取合并请求失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    /** v6.12.8：续下一页，按编号去重后追加 */
    private void loadMore() {
        if (loadingMore || busy || !more) return;
        loadingMore = true;
        final int want = page + 1;
        host.rebuild();
        GhApi.pullsPaged(full, state, want, new GhApi.ListCb() {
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
        });
    }
}
