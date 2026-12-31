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

import java.util.Map;

/**
 * 安全告警详情与处置（原生，v6.12.31）。
 *
 * 定位到的缺陷：SecurityPage 只列告警，点开处置要 openWeb。
 * 正解：详情用列表里已有的字段（编号/包名/版本/严重度/CVE）本页展示；
 * 处置走 `PATCH /dependabot/alerts/{n}`（dismiss）与 `PATCH /secret-scanning/alerts/{n}`（resolve），
 * 都是写操作，先确认再提交。
 */
public class SecurityAlertPage extends Page {

    public static final String KIND_DEP = "dependabot", KIND_SECRET = "secret";

    private final String full, kind;
    private final long number;
    private final Map<String, Object> alert;
    private boolean busy = false;
    private String note = "";

    public SecurityAlertPage(NativeActivity h, String full, String kind, long number, Map<String, Object> alert) {
        super(h);
        this.full = full;
        this.kind = kind == null ? KIND_DEP : kind;
        this.number = number;
        this.alert = alert;
    }

    public String title() { return "告警详情"; }

    public String subtitle() { return full + " · #" + number; }

    public String path() { return "#/ghx/repo/" + full + "/security/" + kind + "/" + number; }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, note.length() > 0 ? note
                : (busy ? "正在提交…" : (KIND_DEP.equals(kind) ? "Dependabot 告警" : "Secret scanning 告警")));
        tip.setTextColor(note.startsWith("失败") ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        GroupCard g = new GroupCard(c);
        g.title("", -1, false, false);
        g.head.setVisibility(View.GONE);

        if (KIND_DEP.equals(kind)) {
            Map<String, Object> adv = Json.obj(alert.get("security_advisory"));
            Map<String, Object> dep = Json.obj(alert.get("dependency"));
            Map<String, Object> pkg = Json.obj(dep.get("package"));
            String sev = Json.str(adv, "severity");
            g.add(kv(c, "包", Json.str(pkg, "name") + "（" + Json.str(pkg, "ecosystem") + "）"));
            g.add(kv(c, "受影响版本", Json.str(Json.obj(alert.get("security_vulnerability")), "vulnerable_version_range")));
            g.add(kv(c, "已修复版本", Json.str(Json.obj(Json.obj(alert.get("security_vulnerability")).get("first_patched_version")), "identifier")));
            g.add(kv(c, "严重度", sev.length() > 0 ? sev : "未标注"));
            g.add(kv(c, "CVE", joinStr(Json.arr(adv.get("identifiers")))));
            g.add(kv(c, "摘要", Json.str(adv, "summary")));
            g.add(kv(c, "状态", Json.str(alert, "state")));
        } else {
            g.add(kv(c, "密钥类型", Json.str(alert, "secret_type_display_name")));
            g.add(kv(c, "状态", Json.str(alert, "state")));
            g.add(kv(c, "泄露位置", Json.str(alert, "html_url")));
            g.add(kv(c, "创建时间", Json.str(alert, "created_at")));
        }
        col.addView(g, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "处置"), new LinearLayout.LayoutParams(-1, -2));
        GroupCard ops = new GroupCard(c);
        ops.title("", -1, false, false);
        ops.head.setVisibility(View.GONE);

        if (KIND_DEP.equals(kind)) {
            ops.add(act(c, "关闭为「不会修复」", "not_used", "不是这个依赖，或明确不修"));
            ops.add(act(c, "关闭为「不打算修」", "tolerable_risk", "已知风险，接受"));
            ops.add(act(c, "关闭为「修复代码不可用」", "no_bandwidth", "暂时没人修"));
        } else {
            ops.add(act(c, "标记为已撤销（revoked）", "revoked", "密钥已在平台侧作废"));
            ops.add(act(c, "标记为已用新密钥（used_in_tests 不适用则选这个）", "false_positive", "误报"));
        }
        col.addView(ops, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard back = new GroupCard(c);
        back.title("", -1, false, false);
        back.head.setVisibility(View.GONE);
        RowItem b = new RowItem(c);
        b.set("", "回到安全页", "两类告警的全量列表在那儿");
        b.setIcon("shield");
        b.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new SecurityPage(host, full), false); }
        };
        back.add(b);
        col.addView(back, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private RowItem act(Context c, String label, final String reason, String hint) {
        RowItem r = new RowItem(c);
        r.set("", label, hint + "　·　写操作，提交后告警移出未处理列表");
        r.setIcon("shield");
        r.right = "执行";
        r.subLines(2);
        r.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                host.confirm("处置这条告警？", labelOf(reason), new Runnable() {
                    public void run() { submit(reason); }
                });
            }
        };
        return r;
    }

    private static String labelOf(String reason) {
        if ("revoked".equals(reason)) return "标记为已撤销";
        if ("false_positive".equals(reason)) return "标记为误报";
        return "关闭这条告警（理由：" + reason + "）";
    }

    private void submit(String reason) {
        busy = true;
        note = "";
        host.rebuild();
        GhApi.ObjCb cb = new GhApi.ObjCb() {
            public void ok(Map<String, Object> m, boolean fromCache) {
                busy = false;
                note = "已处置，状态：" + Json.str(m, "state");
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                note = "失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        };
        if (KIND_DEP.equals(kind)) GhApi.dismissDependabot(full, number, reason, cb);
        else GhApi.resolveSecretAlert(full, number, reason, cb);
    }

    private RowItem kv(Context c, String k, String v) {
        RowItem r = new RowItem(c);
        r.set("", k, v == null || v.length() == 0 ? "—" : v);
        r.arrow = false;
        r.subLines(4);
        return r;
    }

    private static String joinStr(java.util.List<Object> l) {
        StringBuilder sb = new StringBuilder();
        if (l != null) for (Object o : l) {
            Map<String, Object> m = Json.obj(o);
            String t = Json.str(m, "value");
            if (t.length() == 0) t = Json.str(m, "name");
            if (t.length() > 0) {
                if (sb.length() > 0) sb.append(" / ");
                sb.append(t);
            }
        }
        return sb.length() == 0 ? "—" : sb.toString();
    }
}
