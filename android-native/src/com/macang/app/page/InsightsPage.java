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

import java.util.List;
import java.util.Map;

/**
 * 仓库统计（原生轻量版，v6.12.21）。
 *
 * 定位到的缺陷：Insights（提交节奏 / 参与度 / 代码增减）在原生侧完全没有，只能开网页版。
 * 这里只取 REST `/stats/*` 三个端点，用「横向条」自绘，不做 GitHub 那种大图表：
 *  - `commit_activity`：最近 12 周每周提交数
 *  - `participation`：最近 12 周「我 / 其他人」提交数（owner 数组）
 *  - `code_frequency`：最近 12 周代码增删净值
 *
 * 诚实边界：`/stats/*` 首次请求可能返回 **202**（GitHub 后台在算），此时如实说「还在算」，
 * 不当成零数据；数据窗口是 GitHub 固定给出的 52 周，本页只展示最近 12 周并注明。
 */
public class InsightsPage extends Page {

    private final String full;
    private Map<String, Object> commit = null, part = null, freq = null;
    private boolean busy = false;
    private String err = "";

    public InsightsPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "统计"; }

    public String subtitle() { return full + "　·　近 12 周"; }

    public String path() { return "#/ghx/repo/" + full + "/graphs"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); commit = null; part = null; freq = null; err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (epochs() == 0 && !busy && autoLoad("b1")) load();

        TextView tip = Ui.label(c, th, busy ? "正在取仓库统计…"
                : (err.length() > 0 ? err : "数据来自 /stats/*（GitHub 固定给 52 周，这里只画最近 12 周）"));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        // 1) 每周提交
        long[] weeks = last12(commitArray());
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "每周提交（最近 12 周）"), new LinearLayout.LayoutParams(-1, -2));
        col.addView(bars(c, weeks, th.accent(), "次"), new LinearLayout.LayoutParams(-1, -2));

        // 2) 参与度：owner vs 其他人
        long[] owner = last12(ownerArray()), other = last12(otherArray());
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "参与度：我 / 其他人（最近 12 周）"),
                new LinearLayout.LayoutParams(-1, -2));
        col.addView(dualBars(c, owner, other), new LinearLayout.LayoutParams(-1, -2));

        // 3) 代码增减
        long[] add = new long[12], del = new long[12];
        fillDelta(freqArray(), add, del);
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "代码增减（最近 12 周）"), new LinearLayout.LayoutParams(-1, -2));
        col.addView(dualBars(c, add, del), new LinearLayout.LayoutParams(-1, -2));
        TextView lg = Ui.label(c, th, "主色条 = 新增 / 减色条 = 删除；空条 = 该周为 0 或还没统计到");
        lg.setTextColor(th.faint());
        col.addView(lg, new LinearLayout.LayoutParams(-1, -2));

        // 边界说明
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard note = new GroupCard(c);
        note.title("", -1, false, false);
        note.head.setVisibility(View.GONE);
        RowItem n = new RowItem(c);
        n.set("", "访问量 / 克隆数", "`/traffic/*` 需要 push 权限，没有权限时接口直接 403，故不放进本页");
        n.setIcon("info");
        n.arrow = false;
        n.subLines(2);
        note.add(n);
        RowItem w = new RowItem(c);
        w.set("", "看图形：语言占比 / 每周提交 / 贡献者 / 复刻", "本机 Canvas 画条形图，不联网取图");
        w.setIcon("chart");
        w.right = "图形";
        w.divider = false;
        w.subLines(2);
        w.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new InsightsGraphPage(host, full), false); }
        };
        note.add(w);
        col.addView(note, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private int epochs() {
        return (commit == null ? 0 : 1) + (part == null ? 0 : 1) + (freq == null ? 0 : 1);
    }

    /* ---------- 数据取用 ---------- */

    private List<Object> commitArray() {
        return commit == null ? new java.util.ArrayList<Object>() : Json.arr(commit.get("raw"));
    }

    private List<Object> ownerArray() {
        if (part == null) return new java.util.ArrayList<Object>();
        return Json.arr(Json.obj(part.get("raw")).get("owner"));
    }

    private List<Object> otherArray() {
        if (part == null) return new java.util.ArrayList<Object>();
        return Json.arr(Json.obj(part.get("raw")).get("all"));
    }

    private List<Object> freqArray() {
        return freq == null ? new java.util.ArrayList<Object>() : Json.arr(freq.get("raw"));
    }

    /** commit_activity 的 total 数组取最后 12 个 */
    private long[] last12(List<Object> arr) {
        long[] out = new long[12];
        int n = arr.size();
        for (int i = 0; i < 12; i++) {
            int idx = n - 12 + i;
            if (idx < 0) continue;
            Map<String, Object> m = Json.obj(arr.get(idx));
            out[i] = Json.l(m, "total", 0);
        }
        return out;
    }

    /** code_frequency：[[week,add,del], …]，周值是秒级时间戳；取最后 12 个并拆正负 */
    private void fillDelta(List<Object> arr, long[] add, long[] del) {
        int n = arr.size();
        for (int i = 0; i < 12; i++) {
            int idx = n - 12 + i;
            if (idx < 0) continue;
            List<Object> row = Json.arr(arr.get(idx));
            if (row.size() < 3) continue;
            add[i] = Json.l(new java.util.LinkedHashMap<String, Object>() {{
                put("a", row.get(1));
            }}, "a", 0);
            del[i] = Json.l(new java.util.LinkedHashMap<String, Object>() {{
                put("d", row.get(2));
            }}, "d", 0);
        }
    }

    /* ---------- 自绘条状图（纯 View，不用 Canvas） ---------- */

    private LinearLayout bars(Context c, long[] vals, int color, String unit) {
        long max = 1;
        for (long v : vals) max = Math.max(max, v);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setBackground(Ui.round(th.card(), 12, th.line(), 0.8f, c));
        box.setPadding(Ui.dpi(c, 10), Ui.dpi(c, 10), Ui.dpi(c, 10), Ui.dpi(c, 8));
        int h = Ui.dpi(c, 88);
        for (int i = 0; i < vals.length; i++) {
            LinearLayout colV = new LinearLayout(c);
            colV.setOrientation(LinearLayout.VERTICAL);
            View sp = new View(c);
            View bar = new View(c);
            bar.setBackground(Ui.round(color, 3, color, 0, c));
            int ratio = (int) Math.round(vals[i] * 100.0 / max);
            if (ratio < 0) ratio = 0;
            colV.addView(sp, new LinearLayout.LayoutParams(-1, 0, 100 - ratio));
            colV.addView(bar, new LinearLayout.LayoutParams(-1, 0, ratio == 0 ? 0.01f : ratio));
            TextView v = new TextView(c);
            v.setText(vals[i] == 0 ? "" : String.valueOf(vals[i]));
            v.setTextSize(8);
            v.setTextColor(th.faint());
            v.setGravity(android.view.Gravity.CENTER);
            colV.addView(v, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, h, 1);
            lp.leftMargin = Ui.dpi(c, 2);
            lp.rightMargin = Ui.dpi(c, 2);
            box.addView(colV, lp);
        }
        return box;
    }

    /** 双序列：主色 / 减色并排，同一列两根细条 */
    private LinearLayout dualBars(Context c, long[] a, long[] b) {
        long max = 1;
        for (long v : a) max = Math.max(max, v);
        for (long v : b) max = Math.max(max, v);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setBackground(Ui.round(th.card(), 12, th.line(), 0.8f, c));
        box.setPadding(Ui.dpi(c, 10), Ui.dpi(c, 10), Ui.dpi(c, 10), Ui.dpi(c, 8));
        int h = Ui.dpi(c, 88);
        for (int i = 0; i < 12; i++) {
            LinearLayout pair = new LinearLayout(c);
            pair.setOrientation(LinearLayout.HORIZONTAL);
            pair.addView(colBar(c, a[i], max, h, th.accent()), new LinearLayout.LayoutParams(0, -1, 1));
            pair.addView(colBar(c, b[i], max, h, th.danger()), new LinearLayout.LayoutParams(0, -1, 1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, h, 1);
            lp.leftMargin = Ui.dpi(c, 2);
            lp.rightMargin = Ui.dpi(c, 2);
            box.addView(pair, lp);
        }
        return box;
    }

    private LinearLayout colBar(Context c, long v, long max, int h, int color) {
        LinearLayout colV = new LinearLayout(c);
        colV.setOrientation(LinearLayout.VERTICAL);
        int ratio = (int) Math.round(Math.max(0, v) * 100.0 / max);
        colV.addView(new View(c), new LinearLayout.LayoutParams(-1, 0, 100 - ratio));
        View bar = new View(c);
        bar.setBackground(Ui.round(color, 2, color, 0, c));
        colV.addView(bar, new LinearLayout.LayoutParams(-1, 0, ratio == 0 ? 0.01f : ratio));
        return colV;
    }

    private void load() {
        busy = true;
        err = "";
        final int[] left = {3};
        GhApi.ObjCb cb = new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) { done(); }
            public void fail(int code, String msg) {
                if (code == 202) err = "GitHub 正在后台算统计，过几秒点右上角刷新";
                else if (code == 403) err = "这个仓库的统计需要 push 权限（403）";
                else if (err.length() == 0) err = "取统计失败：" + GhApi.errText(code, msg);
                done();
            }

            private void done() {
                left[0]--;
                if (left[0] <= 0) { busy = false; host.rebuild(); }
            }
        };
        GhApi.repoStats(full, "commit_activity", new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) { commit = item; cb.ok(item, fromCache); }
            public void fail(int code, String msg) { cb.fail(code, msg); }
        });
        GhApi.repoStats(full, "participation", new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) { part = item; cb.ok(item, fromCache); }
            public void fail(int code, String msg) { cb.fail(code, msg); }
        });
        GhApi.repoStats(full, "code_frequency", new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) { freq = item; cb.ok(item, fromCache); }
            public void fail(int code, String msg) { cb.fail(code, msg); }
        });
    }
}
