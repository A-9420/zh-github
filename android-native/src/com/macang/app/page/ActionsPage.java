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
    // v6.12.13：筛选档（0=全部 1=只看失败 2=只看成功），接口没有「按结论筛」的参数，只能本地筛
    private int filter = 0;
    // v6.12.16：重跑失败任务
    private boolean rerunBusy = false;
    private String rerunNote = "";

    public ActionsPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "运行记录"; }

    public String subtitle() { return full; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public String path() { return "#/ghx/repo/" + full + "/actions"; }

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

        // v6.12.13：筛选 chip（CI 挂了之后排查，只想看红的那几次）
        LinearLayout fr = new LinearLayout(c);
        fr.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams frLp = new LinearLayout.LayoutParams(-1, -2);
        frLp.topMargin = Ui.dpi(c, 8);
        final String[] fn = {"全部", "只看失败", "只看成功"};
        for (int i = 0; i < fn.length; i++) {
            final int fi = i;
            TextView b = Ui.button(c, th, filter == i ? fn[i] + " ✓" : fn[i]);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { filter = fi; host.rebuild(); }
            });
            LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) lp3.leftMargin = Ui.dpi(c, 6);
            fr.addView(b, lp3);
        }
        col.addView(fr, frLp);

        // v6.12.16：重跑失败任务（只对最近一次失败的运行；接口只接受有失败 job 的 run）
        Map<String, Object> failRun = null;
        for (Map<String, Object> m : items) {
            String c2 = Json.str(m, "conclusion");
            if ("failure".equals(c2) || "timed_out".equals(c2)) { failRun = m; break; }
        }
        if (failRun != null) {
            final long runId = Json.l(failRun, "id", 0);
            GroupCard rr = new GroupCard(c);
            rr.title("", -1, false, false);
            rr.head.setVisibility(android.view.View.GONE);
            if (rerunNote.length() > 0) {
                RowItem nt = new RowItem(c);
                nt.set("", "结果", rerunNote);
                nt.setIcon("info");
                nt.arrow = false;
                nt.subLines(3);
                nt.divider = true;
                rr.add(nt);
            }
            RowItem rb = new RowItem(c);
            rb.set("", rerunBusy ? "正在提交重跑…" : "重跑最近一次失败的运行",
                    "只重跑失败的 job，不会把跑成功的再跑一遍（run #" + Json.l(failRun, "run_number", 0) + "）");
            rb.setIcon("refresh");
            rb.right = rerunBusy ? "…" : "重跑";
            rb.subLines(2);
            rb.divider = false;
            if (!rerunBusy) {
                rb.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { rerun(runId); }
                };
            }
            rr.add(rb);
            LinearLayout.LayoutParams rrlp = new LinearLayout.LayoutParams(-1, -2);
            rrlp.topMargin = Ui.dpi(c, 8);
            col.addView(rr, rrlp);
        }

        List<Map<String, Object>> view = filtered();
        TextView tip = Ui.label(c, th, busy ? "正在取运行记录…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "这个仓库还没有跑过工作流"
                : (filter == 0 ? items.size() + " 次运行" : "筛出 " + view.size() + " / " + items.size() + " 次")
                + " · 点一条去网页版看日志")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard g = new GroupCard(c);
            g.title(filter == 0 ? "最近运行" : (filter == 1 ? "失败的运行" : "成功的运行"),
                    view.size(), false, true);
            g.head.setVisibility(View.GONE);
            if (view.isEmpty()) {
                RowItem none = new RowItem(c);
                none.set("", filter == 1 ? "没有失败的运行" : "没有成功的运行",
                        "当前筛选下一条都没有；切「全部」看完整列表");
                none.setIcon("info");
                none.arrow = false;
                none.divider = false;
                g.add(none);
            }
            for (Map<String, Object> m : view) {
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
                // v6.12.31：点一次运行 → 原生「运行详情」（作业 + 步骤 + 重跑失败作业）
                final long rid = Json.l(m, "id", 0);
                final String rname = name;
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { host.open(new RunDetailPage(host, full, rid, rname), false); }
                };
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        if (items.isEmpty() && !busy && autoLoad("b1")) load();
        return sv;
    }

    /** v6.12.13：按筛选档过滤（失败含 failure / timed_out / cancelled；只看成功只认 success） */
    private List<Map<String, Object>> filtered() {
        if (filter == 0) return items;
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> m : items) {
            String c2 = Json.str(m, "conclusion");
            if (filter == 1) {
                if ("failure".equals(c2) || "timed_out".equals(c2) || "cancelled".equals(c2)) out.add(m);
            } else {
                if ("success".equals(c2)) out.add(m);
            }
        }
        return out;
    }

    /** v6.12.16：重跑失败 job。全成功或无失败 job 的 run 会 403/409，如实回显码与原因 */
    private void rerun(long runId) {
        if (rerunBusy || runId <= 0) return;
        rerunBusy = true;
        host.rebuild();
        GhApi.rerunFailedJobs(full, runId, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                rerunBusy = false;
                if (r.ok()) {
                    rerunNote = "已提交重跑（" + r.code + "），新的运行稍后出现在列表里，点刷新能看到";
                    host.toast("已提交重跑");
                    // 稍等再拉，太早拉还是旧列表
                    new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                        public void run() { items.clear(); load(); }
                    }, 2500);
                } else {
                    rerunNote = "重跑失败：" + r.code + " · " + GhApi.errText(r.code, r.msg())
                            + (r.code == 403 ? "（这条 run 可能没有失败的 job，或令牌缺 actions:write）" : "");
                    host.rebuild();
                }
            }
        });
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
