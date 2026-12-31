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
 * 里程碑详情（原生，v6.12.20）。
 *
 * 定位到的缺陷：v6.12.x 的标签页只把里程碑折成一行计数（「3 个」），
 * 想知道「哪个快到期、还剩几条、做完了几条」只能进网页版 Settings/Milestones。
 * `/milestones?state=all` 已给出 title / state / due_on / open_issues / closed_issues，
 * 原生排成「进度 + 到期」就够回答这三问。
 *
 * 边界：**建里程碑、改标题、改到期日、关闭**一律仍留网页版 —— 写操作不做半套。
 */
public class MilestonePage extends Page {

    private final String full;
    private List<Map<String, Object>> items = null;
    private boolean busy = false;
    private String err = "";

    public MilestonePage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "里程碑"; }

    public String subtitle() { return full + (items == null ? "" : "　·　" + items.size() + " 个"); }

    public String path() { return "#/ghx/repo/" + full + "/milestones"; }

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
            TextView tip = Ui.label(c, th, err.length() > 0 ? err : "正在取里程碑…");
            tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
            col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
            return sv;
        }

        if (items.isEmpty()) {
            col.addView(GroupCard.section(c, "里程碑"), new LinearLayout.LayoutParams(-1, -2));
            GroupCard e = new GroupCard(c);
            e.title("", -1, false, false);
            e.head.setVisibility(View.GONE);
            RowItem r = new RowItem(c);
            r.set("", "这个仓库还没有里程碑",
                    "接口确实返回空数组，不是加载失败 · 建里程碑是写操作，只能去网页版");
            r.setIcon("book");
            r.arrow = false;
            r.subLines(2);
            e.add(r);
            col.addView(e, new LinearLayout.LayoutParams(-1, -2));
            return sv;
        }

        List<Map<String, Object>> open = new ArrayList<Map<String, Object>>();
        List<Map<String, Object>> closed = new ArrayList<Map<String, Object>>();
        int openLeft = 0, openDone = 0;
        for (Map<String, Object> m : items) {
            if ("closed".equals(Json.str(m, "state"))) closed.add(m);
            else {
                open.add(m);
                openLeft += Json.i(m, "open_issues", 0);
                openDone += Json.i(m, "closed_issues", 0);
            }
        }

        TextView sum = Ui.label(c, th, "未关闭 " + open.size() + " 个里程碑 · 还差 "
                + openLeft + " 条 · 已完成 " + openDone + " 条"
                + (closed.size() > 0 ? "　·　已关闭 " + closed.size() + " 个" : ""));
        sum.setTextColor(th.sub());
        col.addView(sum, new LinearLayout.LayoutParams(-1, -2));

        addGroup(c, col, "未关闭（" + open.size() + "）", open);
        addGroup(c, col, "已关闭（" + closed.size() + "）", closed);

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard note = new GroupCard(c);
        note.title("", -1, false, false);
        note.head.setVisibility(View.GONE);
        RowItem n = new RowItem(c);
        n.set("", "新建 / 修改里程碑", "原生写操作：新建（POST）/ 改标题与到期日（PATCH）/ 关闭");
        n.setIcon("plus");
        n.right = "管理";
        n.subLines(2);
        n.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new MilestoneEditPage(host, full, null), false); }
        };
        note.add(n);
        col.addView(note, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void addGroup(Context c, LinearLayout col, String head, List<Map<String, Object>> list) {
        if (list.isEmpty()) return;
        col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
        col.addView(GroupCard.section(c, head), new LinearLayout.LayoutParams(-1, -2));
        GroupCard g = new GroupCard(c);
        g.title("", -1, false, false);
        g.head.setVisibility(View.GONE);
        for (final Map<String, Object> m : list) g.add(rowOf(m));
        col.addView(g, new LinearLayout.LayoutParams(-1, -2));
    }

    private RowItem rowOf(final Map<String, Object> m) {
        final String t = Json.str(m, "title");
        final int num = Json.i(m, "number", 0);
        int openN = Json.i(m, "open_issues", 0);
        int closedN = Json.i(m, "closed_issues", 0);
        String due = Json.str(m, "due_on");
        boolean closed = "closed".equals(Json.str(m, "state"));
        int total = openN + closedN;
        int pct = total == 0 ? 0 : (int) Math.round(closedN * 100.0 / total);
        String line = closed ? "已关闭" : (total == 0 ? "还没有关联议题"
                : "完成 " + closedN + "/" + total + "（" + pct + "%）· 还差 " + openN + " 条");
        if (!closed && due.length() >= 10) {
            line += "　·　到期 " + due.substring(0, 10) + (overdue(due) ? "（已过期）" : "");
        }
        RowItem r = new RowItem(host);
        r.set("", t, line);
        r.setIcon(closed ? "archive" : (overdue(due) && !closed ? "bolt" : "book"));
        if (overdue(due) && !closed) r.emojiColor = th.danger();
        r.right = "复制链接";
        r.subLines(2);
        r.divider = false;
        r.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-ms",
                        "https://github.com/" + full + "/milestone/" + num));
                host.toast("里程碑链接已复制");
            }
        };
        return r;
    }

    /** due_on 形如 2027-01-31T00:00:00Z；只比日期，不比时区 */
    private static boolean overdue(String due) {
        if (due == null || due.length() < 10) return false;
        String d = due.substring(0, 10);
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
        try {
            java.util.Date x = f.parse(d);
            return x != null && x.getTime() < System.currentTimeMillis();
        } catch (Throwable e) {
            return false;
        }
    }

    private void load() {
        busy = true;
        err = "";
        GhApi.milestones(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取里程碑失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
