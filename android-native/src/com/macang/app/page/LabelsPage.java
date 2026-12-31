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
 * 仓库标签与里程碑（原生，v6.12.4）。
 *
 * 定位到的缺陷：仓库的标签体系与里程碑进度在原生侧完全不可见（只能进网页版 Settings / Milestones）。
 * `/labels` 给名称与颜色，`/milestones` 给 open/closed 计数 —— 原生列出来就能回答
 * 「这个仓库用哪套标签」「哪个里程碑快到期、还剩多少条」。建标签、改里程碑仍留网页版。
 */
public class LabelsPage extends Page {

    private final String full;
    private List<Map<String, Object>> labels = new ArrayList<Map<String, Object>>();
    private List<Map<String, Object>> miles = new ArrayList<Map<String, Object>>();
    private boolean busyL = false, busyM = false;
    private String errL = "", errM = "";

    public LabelsPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "标签与里程碑"; }

    public String subtitle() { return full; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public String path() { return "#/ghx/repo/" + full + "/labels"; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); labels.clear(); miles.clear(); host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        // 里程碑（进度：已关 / 总数）
        col.addView(GroupCard.section(c, "里程碑"), new LinearLayout.LayoutParams(-1, -2));
        if (errM.length() > 0) {
            TextView t = Ui.label(c, th, errM);
            t.setTextColor(th.danger());
            col.addView(t, new LinearLayout.LayoutParams(-1, -2));
        } else if (busyM && miles.isEmpty()) {
            col.addView(Ui.label(c, th, "正在取里程碑…"), new LinearLayout.LayoutParams(-1, -2));
        } else if (miles.isEmpty()) {
            col.addView(Ui.label(c, th, "没有里程碑"), new LinearLayout.LayoutParams(-1, -2));
        } else {
            GroupCard mg = new GroupCard(c);
            mg.title("里程碑", miles.size(), false, true);
            mg.head.setVisibility(View.GONE);
            for (Map<String, Object> m : miles) {
                String title = Json.str(m, "title");
                String st2 = Json.str(m, "state");
                String due = Json.str(m, "due_on");
                int open = Json.i(m, "open_issues", 0);
                int closed = Json.i(m, "closed_issues", 0);
                int total = open + closed;
                int pct = total == 0 ? 0 : (closed * 100 / total);
                RowItem r = new RowItem(c);
                r.set("", title, st2 + "　·　" + closed + "/" + total + " 已完成（" + pct + "%）"
                        + (due.length() >= 10 ? "　·　截止 " + due.substring(0, 10) : ""));
                r.setIcon("tag");
                r.right = pct + "%";
                r.iconColor = "closed".equals(st2) ? th.ok_() : 0;
                r.subLines(2);
                // v6.12.20：里程碑改原生详情（进度 / 到期 / 还差几条），写操作仍留网页版
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { host.open(new MilestonePage(host, full), false); }
                };
                mg.add(r);
            }
            col.addView(mg, new LinearLayout.LayoutParams(-1, -2));
        }

        // 标签（名称 + 十六进制色点）
        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "标签"), new LinearLayout.LayoutParams(-1, -2));
        if (errL.length() > 0) {
            TextView t = Ui.label(c, th, errL);
            t.setTextColor(th.danger());
            col.addView(t, new LinearLayout.LayoutParams(-1, -2));
        } else if (busyL && labels.isEmpty()) {
            col.addView(Ui.label(c, th, "正在取标签…"), new LinearLayout.LayoutParams(-1, -2));
        } else if (labels.isEmpty()) {
            col.addView(Ui.label(c, th, "没有标签"), new LinearLayout.LayoutParams(-1, -2));
        } else {
            GroupCard lg = new GroupCard(c);
            lg.title("标签", labels.size(), false, true);
            lg.head.setVisibility(View.GONE);
            for (Map<String, Object> m : labels) {
                String name = Json.str(m, "name");
                String color = Json.str(m, "color");
                String desc = Json.str(m, "description");
                RowItem r = new RowItem(c);
                r.set("", name, desc.length() > 0 ? desc : "#" + color);
                r.emoji = "●";                                        // 色点：直接用标签自己的颜色
                r.emojiColor = Ui.color(color.startsWith("#") ? color : "#" + color, th.text());
                r.arrow = false;
                r.subLines(1);
                lg.add(r);
            }
            col.addView(lg, new LinearLayout.LayoutParams(-1, -2));
        }

        if (labels.isEmpty() && !busyL && autoLoad("labels")) loadLabels();
        if (miles.isEmpty() && !busyM && autoLoad("miles")) loadMiles();
        return sv;
    }

    private void loadLabels() {
        busyL = true;
        errL = "";
        GhApi.labels(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busyL = false;
                labels = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busyL = false;
                errL = "取标签失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private void loadMiles() {
        busyM = true;
        errM = "";
        GhApi.milestones(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busyM = false;
                miles = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busyM = false;
                errM = "取里程碑失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
