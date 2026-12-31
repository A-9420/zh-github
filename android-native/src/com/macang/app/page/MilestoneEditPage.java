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

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 里程碑新建 / 修改 / 关闭（原生，v6.12.31）。
 *
 * 定位到的缺陷：MilestonePage 只读，建里程碑要 openWeb。写操作不是不能做，
 * 是不能只做一半：所以这里三个动作都给齐 —— 新建（POST）、改标题与到期日（PATCH）、
 * 关闭（PATCH state=closed），每一步都有结果回执。
 */
public class MilestoneEditPage extends Page {

    private final String full;
    private final Map<String, Object> exist;   // null = 新建
    private boolean busy = false;
    private String note = "";

    public MilestoneEditPage(NativeActivity h, String full, Map<String, Object> exist) {
        super(h);
        this.full = full;
        this.exist = exist;
    }

    public String title() { return exist == null ? "新建里程碑" : "修改里程碑"; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/milestones/edit"; }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, note.length() > 0 ? note
                : (busy ? "正在提交…" : "写操作 · 只改你填的字段，不改别的"));
        tip.setTextColor(note.startsWith("失败") ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        String curTitle = exist == null ? "" : Json.str(exist, "title");
        String curDue = exist == null ? "" : Json.str(exist, "due_on");
        String curState = exist == null ? "open" : Json.str(exist, "state", "open");

        GroupCard g = new GroupCard(c);
        g.title("", -1, false, false);
        g.head.setVisibility(View.GONE);

        RowItem t = new RowItem(c);
        t.set("", "标题", curTitle.length() > 0 ? curTitle : "未命名（点这里填）");
        t.setIcon("milestone");
        t.right = "改";
        t.subLines(2);
        t.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { editTitle(); }
        };
        g.add(t);

        RowItem d = new RowItem(c);
        d.set("", "到期日", curDue.length() >= 10 ? curDue.substring(0, 10) : "未设置（点这里填 YYYY-MM-DD）");
        d.setIcon("calendar");
        d.right = "改";
        d.subLines(2);
        d.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { editDue(); }
        };
        g.add(d);

        RowItem st = new RowItem(c);
        st.set("", "状态", "open".equals(curState) ? "进行中" : "已关闭");
        st.setIcon("check");
        st.right = "open".equals(curState) ? "关闭" : "重开";
        st.subLines(1);
        st.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { toggleState("open".equals(curState)); }
        };
        g.add(st);
        col.addView(g, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard sub = new GroupCard(c);
        sub.title("", -1, false, false);
        sub.head.setVisibility(View.GONE);
        RowItem sv2 = new RowItem(c);
        sv2.set("", exist == null ? "保存这个里程碑" : "以上修改已逐次提交", exist == null
                ? "POST /repos/{full}/milestones —— 点这里建" : "每次改动都单独回执，不会静默丢");
        sv2.setIcon("check");
        sv2.right = exist == null ? "创建" : "";
        sv2.subLines(2);
        sv2.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { if (exist == null) create(); }
        };
        sub.add(sv2);
        RowItem back = new RowItem(c);
        back.set("", "回到里程碑列表", "进度、到期、还差几条");
        back.setIcon("milestone");
        back.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new MilestonePage(host, full), false); }
        };
        sub.add(back);
        col.addView(sub, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void editTitle() {
        host.prompt(exist == null ? "里程碑标题" : "改标题", "例如 v6.12.31",
                exist == null ? "" : Json.str(exist, "title"), new NativeActivity.OnText() {
                    public void onText(String s) {
                        if (s.trim().length() == 0) { host.toast("标题不能为空"); return; }
                        if (exist == null) { pend.put("title", s.trim()); note = "标题已填好，点「创建」提交"; host.rebuild(); }
                        else patch("title", s.trim());
                    }
                });
    }

    private void editDue() {
        host.prompt("到期日", "YYYY-MM-DD", exist == null ? "" : Json.str(exist, "due_on"), new NativeActivity.OnText() {
            public void onText(String s) {
                String v = s.trim();
                if (v.length() < 8) { host.toast("格式：YYYY-MM-DD"); return; }
                if (exist == null) { pend.put("due_on", v); note = "到期日已填好，点「创建」提交"; host.rebuild(); }
                else patch("due_on", v.length() >= 10 ? v.substring(0, 10) + "T00:00:00Z" : v);
            }
        });
    }

    private void toggleState(boolean close) {
        if (exist == null) { host.toast("新建时状态固定为进行中"); return; }
        patch("state", close ? "closed" : "open");
    }

    private final Map<String, Object> pend = new LinkedHashMap<String, Object>();

    private void create() {
        if (busy) return;
        String title = Json.str(pend, "title");
        if (title.length() == 0) { host.toast("先填标题"); return; }
        busy = true;
        note = "";
        host.rebuild();
        GhApi.createMilestone(full, title, Json.str(pend, "due_on"), "", new GhApi.ObjCb() {
            public void ok(Map<String, Object> m, boolean fromCache) {
                busy = false;
                note = "创建成功：" + Json.str(m, "title");
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                note = "失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private void patch(String key, Object value) {
        if (busy) return;
        Map<String, Object> f = new LinkedHashMap<String, Object>();
        f.put(key, value);
        busy = true;
        note = "";
        host.rebuild();
        GhApi.patchMilestone(full, Json.i(exist, "number", 0), f, new GhApi.ObjCb() {
            public void ok(Map<String, Object> m, boolean fromCache) {
                busy = false;
                exist.putAll(m);
                note = "已更新：" + Json.str(m, "title");
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                note = "失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
