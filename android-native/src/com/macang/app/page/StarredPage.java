package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.view.ViewTreeObserver;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 我的星标（原生，v6.12.1）：GET /user/starred。
 * 一行一个仓库，点行进原生仓库页（可在里面直接取消星标，回来列表自动少一条）。
 *
 * v6.12.9：补分页（原来只取第一页 100 个，滚到底没路）+ 按语言筛选（语言取自已加载数据，
 * 只对已加载的仓库生效 —— 页面会把这句话写清楚，不假装筛选了全部）。
 */
public class StarredPage extends Page {

    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private final Set<String> seen = new HashSet<String>();
    private int page = 1;
    private boolean more = true;
    private boolean busy = false, loadingMore = false;
    private String err = "";
    private String langFilter = "";        // 空 = 全部语言
    // v6.12.12：排序档（0=接口顺序即星标时间 1=最近推送 2=星标最多 3=名字）
    private int sortMode = 0;
    private static final String K_SORT = "mc-stars-sort", K_LANG = "mc-stars-lang";
    private boolean viewLoaded = false;

    public StarredPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "我的星标"; }

    public String path() { return "#/ghx/stars"; }

    public String subtitle() {
        return items.size() > 0 ? items.size() + " 个仓库" + (langFilter.length() > 0 ? "（筛 " + langFilter + "）" : "") : "";
    }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) reset();
    }

    /** v6.12.13：视图记忆（排序档 + 语言筛选），下次进来沿用，避免每次重选 */
    private void loadView() {
        try { sortMode = Math.max(0, Math.min(3, Integer.parseInt(store.s(K_SORT, "0")))); }
        catch (Throwable e) { sortMode = 0; }
        langFilter = store.s(K_LANG, "");
    }

    private void saveView() {
        store.set(K_SORT, String.valueOf(sortMode));
        store.set(K_LANG, langFilter);
    }

    private void reset() {
        items.clear();
        seen.clear();
        page = 1;
        more = true;
        err = "";
        load();
    }

    public void onShown() {
        // 从仓库页取消星标回来，列表要跟着变：每次展示都重拉一次（有缓存先秒开）
        if (!busy && items.size() > 0) load();
    }

    public View build() {
        Context c = host;
        if (!viewLoaded) { viewLoaded = true; loadView(); }
        final ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, busy && items.isEmpty() ? "正在取星标列表…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "还没有星标的仓库（去仓库页点「星标这个仓库」）"
                : "共 " + items.size() + " 个已加载" + (langFilter.length() > 0 ? "，当前筛出 " + shown().size() + " 个" : "")
                + " · 点一行进仓库页")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.9：语言筛选（选项来自已加载的星标，不另打接口）
        List<String> langs = langOptions();
        if (langs.size() > 0) {
            LinearLayout chips = new LinearLayout(c);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams chipsLp = new LinearLayout.LayoutParams(-1, -2);
            chipsLp.topMargin = Ui.dpi(c, 8);
            TextView all = Ui.button(c, th, langFilter.length() == 0 ? "全部 ✓" : "全部");
            all.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { langFilter = ""; saveView(); host.rebuild(); }
            });
            chips.addView(all, new LinearLayout.LayoutParams(0, -2, 1f));
            for (final String lg : langs) {
                TextView b = Ui.button(c, th, lg.equals(langFilter) ? lg + " ✓" : lg);
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        langFilter = lg.equals(langFilter) ? "" : lg;
                        saveView();
                        host.rebuild();
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.leftMargin = Ui.dpi(c, 8);
                chips.addView(b, lp);
            }
            col.addView(chips, chipsLp);

            LinearLayout sorts = new LinearLayout(c);
            sorts.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams sortsLp = new LinearLayout.LayoutParams(-1, -2);
            sortsLp.topMargin = Ui.dpi(c, 8);
            final String[] sn = {"星标时间", "最近推送", "星标最多", "名字"};
            for (int i = 0; i < sn.length; i++) {
                final int idx2 = i;
                TextView b = Ui.button(c, th, sortMode == i ? sn[i] + " ✓" : sn[i]);
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        sortMode = idx2;
                        saveView();
                        host.rebuild();
                    }
                });
                LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, -2, 1f);
                if (i > 0) lp2.leftMargin = Ui.dpi(c, 6);
                sorts.addView(b, lp2);
            }
            col.addView(sorts, sortsLp);

            TextView note = Ui.label(c, th, "语言筛选取自已加载的 " + items.size() + " 个星标仓库"
                    + (more ? "（还有未加载的页，滚到底会继续取）" : ""));
            note.setTextColor(th.faint());
            note.setPadding(0, Ui.dpi(c, 6), 0, 0);
            col.addView(note, new LinearLayout.LayoutParams(-1, -2));
        }

        List<Map<String, Object>> show = shown();
        if (show.size() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard g = new GroupCard(c);
            g.title(langFilter.length() > 0 ? "星标 · " + langFilter : "星标仓库", show.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : show) {
                final GhApi.Repo rp = GhApi.repoOf(m);
                RowItem r = new RowItem(c);
                String desc = rp.desc == null || rp.desc.length() == 0 ? "（无简介）" : rp.desc;
                r.set("", rp.full, desc + "\n★" + Ui.num(rp.stars) + "　⑂" + Ui.num(rp.forks)
                        + (rp.lang.length() > 0 ? "　·　" + rp.lang : "")
                        + (rp.private_ ? "　·　私有" : "")
                        + (rp.archived ? "　·　已归档" : ""));
                r.subLines(2);
                r.setIcon(rp.archived ? "archive" : (rp.fork ? "fork" : "star"));
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (rp.full.length() == 0) return;
                        host.open(new RepoPage(host, rp.full), false);
                    }
                };
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        } else if (items.size() > 0 && langFilter.length() > 0) {
            TextView none = Ui.label(c, th, "已加载的仓库里没有 " + langFilter + " 语言的星标");
            none.setTextColor(th.sub());
            col.addView(none, new LinearLayout.LayoutParams(-1, -2));
        }

        // 续页行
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
            moreRow.set("", "已经到底了", "共 " + items.size() + " 个星标仓库");
            moreRow.right = "完";
            moreRow.arrow = false;
        } else {
            moreRow.set("", "加载下一页星标", "滚到底自动加载 · 也可点这里");
            moreRow.right = "下一页";
            moreRow.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { loadMore(); }
            };
        }
        pg.add(moreRow);
        col.addView(pg, new LinearLayout.LayoutParams(-1, -2));

        if (items.isEmpty() && !busy) load();

        sv.getViewTreeObserver().addOnScrollChangedListener(new ViewTreeObserver.OnScrollChangedListener() {
            public void onScrollChanged() {
                if (!more || loadingMore || busy) return;
                View ch = sv.getChildCount() > 0 ? sv.getChildAt(0) : null;
                if (ch == null) return;
                if (ch.getHeight() <= sv.getHeight() + Ui.dpi(host, 8)) return;
                if (sv.getScrollY() + sv.getHeight() >= ch.getHeight() - Ui.dpi(host, 240)) loadMore();
            }
        });
        return sv;
    }

    /** 语言选项：已加载星标里出现过的语言，按出现次数取前 4 个 */
    private List<String> langOptions() {
        java.util.LinkedHashMap<String, Integer> cnt = new java.util.LinkedHashMap<String, Integer>();
        for (Map<String, Object> m : items) {
            String lg = GhApi.repoOf(m).lang;
            if (lg == null || lg.length() == 0) continue;
            Integer v = cnt.get(lg);
            cnt.put(lg, v == null ? 1 : v.intValue() + 1);
        }
        List<String> keys = new ArrayList<String>(cnt.keySet());
        for (int a = 0; a < keys.size(); a++) {
            for (int b = a + 1; b < keys.size(); b++) {
                if (cnt.get(keys.get(b)).intValue() > cnt.get(keys.get(a)).intValue()) {
                    String t = keys.get(a); keys.set(a, keys.get(b)); keys.set(b, t);
                }
            }
        }
        return keys.size() <= 4 ? keys : new ArrayList<String>(keys.subList(0, 4));
    }

    /** v6.12.12：先按语言筛，再按当前排序档排（只在已加载数据里排，页面已如实标注） */
    private List<Map<String, Object>> shown() {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> m : items) {
            if (langFilter.length() == 0 || langFilter.equals(GhApi.repoOf(m).lang)) out.add(m);
        }
        if (sortMode == 0) return out;              // 接口顺序 = 星标时间倒序，不再动
        final Map<String, Object>[] a = out.toArray(new Map[out.size()]);
        for (int i = 0; i < a.length; i++) {
            for (int j = i + 1; j < a.length; j++) {
                if (cmp(a[j], a[i]) < 0) { Map<String, Object> t = a[i]; a[i] = a[j]; a[j] = t; }
            }
        }
        List<Map<String, Object>> sorted = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> m : a) sorted.add(m);
        return sorted;
    }

    /** 排序比较：返回 <0 表示 x 应排在 y 前 */
    private int cmp(Map<String, Object> x, Map<String, Object> y) {
        if (sortMode == 1) {
            String px = Json.str(x, "pushed_at"), py = Json.str(y, "pushed_at");
            return py.compareTo(px);                // 最近推送在前（ISO 时间可直接比字符串）
        }
        if (sortMode == 2) {
            long sx = Json.l(x, "stargazers_count", 0), sy = Json.l(y, "stargazers_count", 0);
            return sx > sy ? -1 : (sx < sy ? 1 : 0);
        }
        String nx = GhApi.repoOf(x).full.toLowerCase(), ny = GhApi.repoOf(y).full.toLowerCase();
        return nx.compareTo(ny);
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.starredRepos(1, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                seen.clear();
                for (Map<String, Object> m : list) seen.add(GhApi.repoOf(m).full);
                page = 1;
                more = list.size() >= 100;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取星标失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    /** v6.12.9：续下一页（per_page=100，按 full_name 去重后追加） */
    private void loadMore() {
        if (loadingMore || busy || !more) return;
        loadingMore = true;
        final int want = page + 1;
        host.rebuild();
        GhApi.starredRepos(want, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                loadingMore = false;
                int add = 0;
                for (Map<String, Object> m : list) {
                    String f = GhApi.repoOf(m).full;
                    if (f.length() == 0 || seen.contains(f)) continue;
                    seen.add(f);
                    items.add(m);
                    add++;
                }
                page = want;
                more = list.size() >= 100;
                if (add == 0 && !more) host.toast("已经到底了");
                host.rebuild();
            }

            public void fail(int code, String msg) {
                loadingMore = false;
                host.toast("取第 " + want + " 页失败：" + GhApi.errText(code, msg));
                host.rebuild();
            }
        });
    }
}
