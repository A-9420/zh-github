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
 * 仓库协作者（原生，v6.12.3）。
 *
 * 定位到的缺陷：仓库有谁能动，原生侧完全不可见 —— 只能进网页版 Settings → Collaborators。
 * 而 /repos/{full}/collaborators 返回的每个人的权限位就是一串 boolean，
 * 原生列出来（管理 / 维护 / 推送 / 分诊 / 只读），点一个人进原生用户主页，够用也不必开浏览器。
 * 加人 / 删人需要邀请流程与确认邮件，仍留网页版。
 */
public class CollaboratorsPage extends Page {

    private final String full;
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";

    public CollaboratorsPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "协作者"; }

    public String subtitle() { return full; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public String path() { return "#/ghx/repo/" + full + "/collaborators"; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); items.clear(); load(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, busy ? "正在取协作者…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "这个仓库只有你自己（或令牌看不到协作者）"
                : items.size() + " 位协作者 · 点一位进主页")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard g = new GroupCard(c);
            g.title("协作者", items.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : items) {
                final String login = Json.str(m, "login");
                Map<String, Object> perms = Json.obj(m.get("permissions"));
                String role = roleOf(perms);
                RowItem r = new RowItem(c);
                r.set("", "@" + login, role + "　·　" + Json.str(m, "type"));
                r.setIcon("user");
                r.right = role;
                r.subLines(2);
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (login.length() == 0) return;
                        host.open(new UserPage(host, login), false);
                    }
                };
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        if (items.isEmpty() && !busy && autoLoad("b1")) load();
        return sv;
    }

    /** 权限位 → 一句中文（按最高位取，不叠加罗列） */
    private String roleOf(Map<String, Object> p) {
        if (Json.bool(p, "admin", false)) return "管理员";
        if (Json.bool(p, "maintain", false)) return "维护";
        if (Json.bool(p, "push", false)) return "可推送";
        if (Json.bool(p, "triage", false)) return "分诊";
        if (Json.bool(p, "pull", false)) return "只读";
        return "未知权限";
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.collaborators(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取协作者失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
