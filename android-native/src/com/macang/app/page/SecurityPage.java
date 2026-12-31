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
 * 安全告警（原生只读，v6.12.22）。
 *
 * 定位到的缺陷：Dependabot 与 Secret scanning 告警在原生侧完全看不到。
 * 两个接口都只读，正好适合放进原生：`/dependabot/alerts` 与 `/secret-scanning/alerts`。
 *
 * 诚实边界：
 *  - 两者都需要对应权限（dependabot_alerts / secret_scanning_alerts），私人仓库还要 push 权限；
 *    拿不到就 403，页面说「缺权限」，**不显示成 0 条**。
 *  - 「修复 / 关闭告警」是写操作 + 决策，一律留网页版。
 */
public class SecurityPage extends Page {

    private final String full;
    private List<Map<String, Object>> dep = null, sec = null;
    private String depErr = "", secErr = "";
    private int left = 2;

    public SecurityPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "安全"; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/security"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { dep = null; sec = null; depErr = ""; secErr = ""; left = 2; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        boolean busy = (dep == null || sec == null) && depErr.length() == 0 && secErr.length() == 0;
        if (dep == null && sec == null && left == 2) load(busy);

        TextView tip = Ui.label(c, th, busy ? "正在取安全告警…"
                : "只读视图 · 修复与关闭告警仍留网页版");
        tip.setTextColor(busy ? th.sub() : th.faint());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        addSection(c, col, "Dependabot（依赖漏洞）", dep, depErr,
                "依赖版本问题：按 severity / package / 是否有修复版本列出，详情去网页版");
        addSection(c, col, "Secret scanning（密钥泄漏）", sec, secErr,
                "仓库里被识别出的密钥或令牌：这里只报「哪个文件、什么类型」，处置必须去网页版");

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard note = new GroupCard(c);
        note.title("", -1, false, false);
        note.head.setVisibility(View.GONE);
        RowItem w = new RowItem(c);
        w.set("", "打开网页版安全页", "告警详情、修复建议、关闭理由都在那里");
        w.setIcon("globe");
        w.right = "网页";
        w.subLines(2);
        w.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.openWeb("#/ghx/" + full + "/security"); }
        };
        note.add(w);
        col.addView(note, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void addSection(Context c, LinearLayout col, String head, List<Map<String, Object>> list,
                            String err, String why) {
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, head + (list == null ? "" : "（" + list.size() + "）")),
                new LinearLayout.LayoutParams(-1, -2));
        GroupCard g = new GroupCard(c);
        g.title("", -1, false, false);
        g.head.setVisibility(View.GONE);
        if (list == null) {
            RowItem r = new RowItem(c);
            r.set("", err.length() > 0 ? "读不到" : "读取中…", err.length() > 0 ? err : why);
            r.setIcon("lock");
            r.arrow = false;
            r.subLines(2);
            g.add(r);
        } else if (list.isEmpty()) {
            RowItem r = new RowItem(c);
            r.set("", "没有未处理的告警", "接口确实返回空数组（不是加载失败）· " + why);
            r.setIcon("check");
            r.arrow = false;
            r.subLines(2);
            g.add(r);
        } else {
            for (Map<String, Object> m : list) {
                RowItem r = new RowItem(c);
                Map<String, Object> sec2 = Json.obj(m.get("security_advisory"));
                Map<String, Object> dep2 = Json.obj(m.get("dependency"));
                Map<String, Object> pkg = Json.obj(dep2.get("package"));
                String title = Json.str(sec2, "summary");
                if (title.length() == 0) title = Json.str(m, "secret_type_display_name");
                if (title.length() == 0) title = Json.str(m, "secret_type");
                if (title.length() == 0) title = "（没有标题的告警）";
                String sev = Json.str(sec2, "severity");
                String pkgName = Json.str(pkg, "name");
                String path = Json.str(m, "first_location_path");
                if (path.length() == 0) path = Json.str(Json.obj(m.get("first_location")), "path");
                String sub = (sev.length() > 0 ? sev : Json.str(m, "state"))
                        + (pkgName.length() > 0 ? "　·　" + pkgName : "")
                        + (path.length() > 0 ? "　·　" + path : "");
                r.set("", title, sub);
                r.setIcon("lock");
                r.arrow = false;
                r.subLines(2);
                g.add(r);
            }
        }
        col.addView(g, new LinearLayout.LayoutParams(-1, -2));
    }

    private void load(boolean sync) {
        left = 2;
        GhApi.dependabotAlerts(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                dep = list == null ? new ArrayList<Map<String, Object>>() : list;
                depErr = "";
                done();
            }

            public void fail(int code, String msg) {
                depErr = code == 403 || code == 404
                        ? "缺权限（dependabot_alerts）或该仓库没开 Dependabot：" + GhApi.errText(code, msg)
                        : "取 Dependabot 告警失败：" + GhApi.errText(code, msg);
                done();
            }
        });
        GhApi.secretAlerts(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                sec = list == null ? new ArrayList<Map<String, Object>>() : list;
                secErr = "";
                done();
            }

            public void fail(int code, String msg) {
                secErr = code == 403 || code == 404
                        ? "缺权限（secret_scanning_alerts）或该仓库没开 Secret scanning：" + GhApi.errText(code, msg)
                        : "取 Secret scanning 告警失败：" + GhApi.errText(code, msg);
                done();
            }
        });
    }

    private void done() {
        left--;
        if (left <= 0) host.rebuild();
    }
}
