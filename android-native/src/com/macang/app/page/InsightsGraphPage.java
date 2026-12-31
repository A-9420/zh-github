package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.net.GhApi;
import com.macang.app.ui.BarsView;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 洞察图形：语言占比 / 近 52 周提交 / 贡献者 / 复刻（原生，v6.12.31）。
 *
 * 定位到的缺陷：InsightsPage 把「图表」整块丢给 openWeb。数据其实早就有：
 * `/languages`（字节占比）、`/stats/commit_activity`（52 周）、`/contributors`、`/forks`。
 * 这里全部用 BarsView 横向条形画出来，不联网取图、不依赖 H5。
 */
public class InsightsGraphPage extends Page {

    private final String full;
    private final List<String> langName = new ArrayList<String>();
    private final List<Float> langVal = new ArrayList<Float>();
    private final List<String> weekName = new ArrayList<String>();
    private final List<Float> weekVal = new ArrayList<Float>();
    private final List<Map<String, Object>> contribs = new ArrayList<Map<String, Object>>();
    private final List<Map<String, Object>> forks = new ArrayList<Map<String, Object>>();
    private int left = 4;
    private boolean loaded = false, busy = false;
    private String err = "";
    private long totalBytes = 0;

    public InsightsGraphPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "洞察图形"; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/insights/graph"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset();
            loaded = false; left = 4; err = "";
            langName.clear(); langVal.clear(); weekName.clear(); weekVal.clear();
            contribs.clear(); forks.clear();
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

        if (!loaded && !busy && left == 4 && autoLoad("left4")) load();

        TextView tip = Ui.label(c, th, busy ? "正在算图…" : (err.length() > 0 ? err : "四张图全部本机绘制"));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        col.addView(GroupCard.section(c, "语言占比"), new LinearLayout.LayoutParams(-1, -2));
        LinearLayout b1 = box(c);
        BarsView v1 = new BarsView(c, th);
        v1.setData(langName, langVal);
        b1.addView(v1, new LinearLayout.LayoutParams(-1, (int) Ui.dp(c, Math.max(60, 26 * Math.max(1, langName.size())))));
        col.addView(b1, new LinearLayout.LayoutParams(-1, -2));
        if (langName.isEmpty()) col.addView(hint(c, "没有语言统计（空仓库或未算完）"), lp());

        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        col.addView(GroupCard.section(c, "近 52 周每周提交"), new LinearLayout.LayoutParams(-1, -2));
        LinearLayout b2 = box(c);
        BarsView v2 = new BarsView(c, th);
        v2.setData(weekName, weekVal);
        b2.addView(v2, new LinearLayout.LayoutParams(-1, (int) Ui.dp(c, 150)));
        col.addView(b2, new LinearLayout.LayoutParams(-1, -2));
        if (weekName.isEmpty()) col.addView(hint(c, "统计还在计算中（GitHub 对新推送要算一会儿，稍后刷新）"), lp());

        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        col.addView(GroupCard.section(c, "贡献者 Top" + (contribs.isEmpty() ? "" : "（" + contribs.size() + "）")),
                new LinearLayout.LayoutParams(-1, -2));
        GroupCard gc = new GroupCard(c);
        gc.title("", -1, false, false);
        gc.head.setVisibility(View.GONE);
        if (contribs.isEmpty()) {
            gc.add(plain(c, busy ? "读取中…" : "没有贡献者数据", ""));
        }
        for (final Map<String, Object> m : contribs) {
            String login = Json.str(m, "login");
            int n = Json.i(m, "contributions", 0);
            RowItem r = new RowItem(c);
            r.set("", login, n + " 次提交");
            r.setIcon("user");
            r.right = "主页";
            r.subLines(1);
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.open(new UserPage(host, Json.str(m, "login")), false); }
            };
            gc.add(r);
        }
        col.addView(gc, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        col.addView(GroupCard.section(c, "复刻 Top" + (forks.isEmpty() ? "" : "（" + forks.size() + "）")),
                new LinearLayout.LayoutParams(-1, -2));
        GroupCard gf = new GroupCard(c);
        gf.title("", -1, false, false);
        gf.head.setVisibility(View.GONE);
        if (forks.isEmpty()) gf.add(plain(c, busy ? "读取中…" : "还没有人复刻", ""));
        for (final Map<String, Object> m : forks) {
            String fn = Json.str(m, "full_name");
            int st = Json.i(m, "stargazers_count", 0);
            RowItem r = new RowItem(c);
            r.set("", fn, "★ " + st);
            r.setIcon("fork");
            r.right = "打开";
            r.subLines(1);
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.open(new RepoPage(host, Json.str(m, "full_name")), false); }
            };
            gf.add(r);
        }
        col.addView(gf, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard back = new GroupCard(c);
        back.title("", -1, false, false);
        back.head.setVisibility(View.GONE);
        RowItem b = new RowItem(c);
        b.set("", "回到洞察", "提交活跃、参与度、代码频率的表格版在那儿");
        b.setIcon("chart");
        b.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new InsightsPage(host, full), false); }
        };
        back.add(b);
        col.addView(back, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private LinearLayout box(Context c) {
        LinearLayout b = new LinearLayout(c);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(Ui.round(th.card(), 8, th.line(), 0.5f, c));
        b.setPadding(Ui.dpi(c, 8), Ui.dpi(c, 8), Ui.dpi(c, 8), Ui.dpi(c, 8));
        return b;
    }

    private TextView hint(Context c, String s) {
        TextView t = Ui.label(c, th, s);
        t.setTextColor(th.faint());
        return t;
    }

    private RowItem plain(Context c, String a, String b) {
        RowItem r = new RowItem(c);
        r.set("", a, b);
        r.setIcon("info");
        r.arrow = false;
        r.subLines(2);
        return r;
    }

    private LinearLayout.LayoutParams lp() { return new LinearLayout.LayoutParams(-1, -2); }

    private void load() {
        busy = true;
        left = 4;
        err = "";
        GhApi.languages(full, new GhApi.ObjCb() {
            public void ok(Map<String, Object> m, boolean fromCache) {
                langName.clear(); langVal.clear();
                totalBytes = 0;
                List<Map.Entry<String, Object>> es = new ArrayList<Map.Entry<String, Object>>(m.entrySet());
                for (Map.Entry<String, Object> e : es) totalBytes += num(e.getValue());
                java.util.Collections.sort(es, new java.util.Comparator<Map.Entry<String, Object>>() {
                    public int compare(Map.Entry<String, Object> a, Map.Entry<String, Object> b) {
                        return Double.compare(num(b.getValue()), num(a.getValue()));
                    }
                });
                int shown = 0;
                for (Map.Entry<String, Object> e : es) {
                    if (shown >= 8) break;
                    double pct = totalBytes <= 0 ? 0 : num(e.getValue()) * 100.0 / totalBytes;
                    langName.add(e.getKey() + "  " + fmt(pct) + "%");
                    langVal.add(Float.valueOf((float) pct));
                    shown++;
                }
                done();
            }

            public void fail(int code, String msg) { failNote("语言统计", code, msg); }
        });
        GhApi.repoStats(full, "commit_activity", new GhApi.ObjCb() {
            public void ok(Map<String, Object> m, boolean fromCache) {
                weekName.clear(); weekVal.clear();
                List<Object> weeks = Json.arr(Json.obj(m).get("all"));
                if (weeks == null || weeks.isEmpty()) weeks = Json.arr(m.get("week"));
                int i = 0;
                for (Object o : weeks) {
                    Map<String, Object> w = Json.obj(o);
                    int total = Json.i(w, "total", 0);
                    String week = Json.str(w, "week");
                    weekName.add(week.length() >= 10 ? week.substring(5, 10) : ("W" + (++i)));
                    weekVal.add(Float.valueOf(total));
                }
                done();
            }

            public void fail(int code, String msg) { failNote("每周提交", code, msg); }
        });
        GhApi.contributors(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> l, boolean fromCache) {
                contribs.clear();
                if (l != null) for (Map<String, Object> m : l) if (contribs.size() < 15) contribs.add(m);
                done();
            }

            public void fail(int code, String msg) { failNote("贡献者", code, msg); }
        });
        GhApi.forks(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> l, boolean fromCache) {
                forks.clear();
                if (l != null) for (Map<String, Object> m : l) if (forks.size() < 10) forks.add(m);
                done();
            }

            public void fail(int code, String msg) { failNote("复刻", code, msg); }
        });
    }

    private double num(Object o) {
        if (o instanceof Number) return ((Number) o).doubleValue();
        try { return Double.parseDouble(String.valueOf(o)); } catch (Exception e) { return 0; }
    }

    private static String fmt(double d) {
        if (d >= 10) return String.valueOf(Math.round(d));
        return String.valueOf(Math.round(d * 10) / 10.0);
    }

    private void failNote(String what, int code, String msg) {
        if (err.length() == 0) err = what + "没取到：" + GhApi.errText(code, msg);
        done();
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
