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
 * 仓库 Actions 运行记录（原生，v6.12.4）。
 *
 * 定位到的缺陷：仓库页「Actions」行一直 openWeb —— 只想看「刚才那次跑成功没有」，
 * 也得等 WebView 起来加载整张运行页。`/repos/{full}/actions/runs` 返回的就是一份运行列表
 * （名字 / 分支 / 事件 / 结论 / 耗时），原生列出来足够判断，具体日志再进网页版。
 */
public class ActionsPage extends Page {

    private final String full;
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";

    public ActionsPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "运行记录"; }

    public String subtitle() { return full; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public String path() { return "#/ghx/repo/" + full + "/actions"; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { items.clear(); load(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, busy ? "正在取运行记录…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "这个仓库还没有跑过工作流" : items.size() + " 次运行 · 点一条去网页版看日志")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard g = new GroupCard(c);
            g.title("最近运行", items.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (Map<String, Object> m : items) {
                String name = Json.str(m, "name");
                if (name.length() == 0) name = Json.str(m, "display_title");
                String branch = Json.str(m, "head_branch");
                String event = Json.str(m, "event");
                String conclusion = Json.str(m, "conclusion");
                String status = Json.str(m, "status");
                String created = Json.str(m, "created_at");
                long dur = GhApi.runDurationMs(m);

                String verdict = GhApi.runVerdict(m);
                RowItem r = new RowItem(c);
                r.set("", name.length() > 0 ? name : "未命名工作流",
                        verdict + "　·　" + (branch.length() > 0 ? branch : "?") + "　·　" + event
                                + (dur > 0 ? "　·　" + GhApi.durText(dur) : "")
                                + (created.length() >= 10 ? "　·　" + created.substring(0, 10) : ""));
                r.setIcon("bolt");
                r.right = verdict;
                String tone = GhApi.runTone(m);
                r.iconColor = "success".equals(tone) ? th.ok_() : ("fail".equals(tone) ? th.danger() : 0);
                r.subLines(2);
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { host.openWeb("#/ghx/repo/" + full + "/actions"); }
                };
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        if (items.isEmpty() && !busy) load();
        return sv;
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.actionRuns(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取运行记录失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
