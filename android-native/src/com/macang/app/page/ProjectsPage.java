package com.macang.app.page;

import android.content.ClipboardManager;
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
 * Projects v2（原生只读，v6.12.23）。
 *
 * 定位到的缺陷：仓库的 Projects 在原生侧完全没有。
 * REST 的 classic projects 接口已经下线，v2 只有 GraphQL `repository.projectsV2`。
 *
 * 边界：看板的价值在拖拽与分组，原生只做「列表 + 状态 + 数量」，**不做拖拽**；
 * 打开看板与改卡片状态仍在网页版。
 */
public class ProjectsPage extends Page {

    private final String full;
    private List<Map<String, Object>> items = null;
    private boolean busy = false;
    private String err = "";

    public ProjectsPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "项目"; }

    public String subtitle() { return full + (items == null ? "" : "　·　" + items.size() + " 个"); }

    public String path() { return "#/ghx/repo/" + full + "/projects"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); items = null; err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (items == null) {
            if (!busy && autoLoad("b1")) load();
            TextView tip = Ui.label(c, th, err.length() > 0 ? err : "正在取项目…");
            tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
            col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
            return sv;
        }

        if (items.isEmpty()) {
            col.addView(GroupCard.section(c, "项目"), new LinearLayout.LayoutParams(-1, -2));
            GroupCard e = new GroupCard(c);
            e.title("", -1, false, false);
            e.head.setVisibility(View.GONE);
            RowItem r = new RowItem(c);
            r.set("", "这个仓库还没有 Projects v2",
                    "GraphQL 返回空数组（不是加载失败）· 新建项目、加卡片是写操作，仍留网页版");
            r.setIcon("box");
            r.arrow = false;
            r.subLines(2);
            e.add(r);
            col.addView(e, new LinearLayout.LayoutParams(-1, -2));
            return sv;
        }

        int openN = 0;
        for (Map<String, Object> m : items) if (!"true".equals(String.valueOf(m.get("closed")))) openN++;
        TextView sum = Ui.label(c, th, "共 " + items.size() + " 个 · 未关闭 " + openN
                + " · 看板拖拽与卡片编辑仍在网页版");
        sum.setTextColor(th.sub());
        col.addView(sum, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
        GroupCard g = new GroupCard(c);
        g.title("", -1, false, false);
        g.head.setVisibility(View.GONE);
        for (final Map<String, Object> m : items) {
            boolean closed = "true".equals(String.valueOf(m.get("closed")));
            String desc = Json.str(m, "shortDescription");
            String upd = Json.str(m, "updatedAt");
            RowItem r = new RowItem(c);
            r.set("", "#" + Json.i(m, "number", 0) + "　" + Json.str(m, "title"),
                    (closed ? "已关闭" : "进行中")
                            + (desc.length() > 0 ? "　·　" + desc : "")
                            + (upd.length() >= 10 ? "　·　改于 " + upd.substring(0, 10) : ""));
            r.setIcon(closed ? "archive" : "trend");
            r.right = "复制链接";
            r.subLines(2);
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    String u = Json.str(m, "url");
                    if (u.length() == 0) { host.toast("这个项目没有链接"); return; }
                    ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-proj", u));
                    host.toast("项目链接已复制");
                }
            };
            g.add(r);
        }
        col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void load() {
        busy = true;
        err = "";
        GhApi.projectsV2(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list == null ? new ArrayList<Map<String, Object>>() : list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取项目失败：" + GhApi.errText(code, msg)
                        + "（Projects v2 只有 GraphQL，令牌不支持时只能去网页版）";
                host.rebuild();
            }
        });
    }
}
