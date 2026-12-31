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
 * 单次运行的作业与步骤（原生，v6.12.31）。
 *
 * 定位到的缺陷：v6.12.11 的 ActionsPage 只给「这次跑成功没有」的摘要行，点进去 openWeb。
 * 正解：`GET /actions/runs/{id}/jobs` 返回每个 job 的 name / conclusion / steps[]（含耗时），
 * 够了就全在这页看；失败可直接 `POST /runs/{id}/rerun-failed-jobs`。
 */
public class RunDetailPage extends Page {

    private final String full, runName;
    private final long runId;
    private final List<Map<String, Object>> jobs = new ArrayList<Map<String, Object>>();
    private boolean loaded = false, busy = false, rerunning = false;
    private String err = "", note = "";

    public RunDetailPage(NativeActivity h, String full, long runId, String runName) {
        super(h);
        this.full = full;
        this.runId = runId;
        this.runName = runName == null ? "" : runName;
    }

    public String title() { return "运行详情"; }

    public String subtitle() { return full + " · run " + runId; }

    public String path() { return "#/ghx/repo/" + full + "/actions/" + runId; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); loaded = false; jobs.clear(); err = ""; note = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (!loaded && !busy && autoLoad("main")) load();

        TextView tip = Ui.label(c, th, busy ? "正在取作业…" : (err.length() > 0 ? err
                : (jobs.size() + " 个作业" + (note.length() > 0 ? "　·　" + note : ""))));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (runName.length() > 0) {
            GroupCard head = new GroupCard(c);
            head.title("", -1, false, false);
            head.head.setVisibility(View.GONE);
            RowItem r = new RowItem(c);
            r.set("", runName, "工作流名称 · 作业与步骤在下面");
            r.setIcon("bolt");
            r.arrow = false;
            r.subLines(2);
            head.add(r);
            col.addView(head, new LinearLayout.LayoutParams(-1, -2));
        }

        for (Map<String, Object> j : jobs) {
            String name = Json.str(j, "name");
            String concl = Json.str(j, "conclusion");
            if (concl.length() == 0) concl = Json.str(j, "status");
            String started = Json.str(j, "started_at"), done = Json.str(j, "completed_at");
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            col.addView(GroupCard.section(c, name + "　·　" + concl), new LinearLayout.LayoutParams(-1, -2));
            GroupCard g = new GroupCard(c);
            g.title("", -1, false, false);
            g.head.setVisibility(View.GONE);
            List<Object> steps = Json.arr(j.get("steps"));
            if (steps == null || steps.isEmpty()) {
                RowItem r = new RowItem(c);
                r.set("", "没有步骤明细", "接口没给 steps（矩阵任务或已过期）");
                r.setIcon("info");
                r.arrow = false;
                r.subLines(2);
                g.add(r);
            } else {
                for (Object so : steps) {
                    Map<String, Object> s = Json.obj(so);
                    String sn = Json.str(s, "name");
                    String sc = Json.str(s, "conclusion");
                    if (sc.length() == 0) sc = Json.str(s, "status");
                    String st = Json.str(s, "started_at"), en = Json.str(s, "completed_at");
                    RowItem r = new RowItem(c);
                    r.set("", sn, sc + (st.length() >= 19 && en.length() >= 19 ? "　·　" + dur(st, en) : ""));
                    r.setIcon("start".equals(sc) || "success".equals(sc) ? "check" : "close");
                    r.iconColor = "success".equals(sc) || "skipped".equals(sc) ? th.ok_()
                            : ("failure".equals(sc) || "cancelled".equals(sc) ? th.danger() : 0);
                    r.arrow = false;
                    r.subLines(2);
                    g.add(r);
                }
            }
            if (started.length() > 0) {
                RowItem tm = new RowItem(c);
                tm.set("", "起止时间", started.substring(0, Math.min(19, started.length())).replace('T', ' ')
                        + (done.length() >= 19 ? "　→　" + done.substring(11, 19) : ""));
                tm.setIcon("info");
                tm.arrow = false;
                tm.subLines(2);
                g.add(tm);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard ops = new GroupCard(c);
        ops.title("", -1, false, false);
        ops.head.setVisibility(View.GONE);
        RowItem re = new RowItem(c);
        re.set("", rerunning ? "正在重跑…" : "重跑失败的作业", note.length() > 0 && !rerunning ? note
                : "写操作 · 只重跑失败的那个 job，不重跑整条工作流");
        re.setIcon("refresh");
        re.right = "重跑";
        re.subLines(2);
        re.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { askRerun(); }
        };
        ops.add(re);
        RowItem back = new RowItem(c);
        back.set("", "回到工作流列表", "所有运行记录与结论在那儿");
        back.setIcon("bolt");
        back.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new ActionsPage(host, full), false); }
        };
        ops.add(back);
        col.addView(ops, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void askRerun() {
        if (rerunning) return;
        host.confirm("重跑失败作业？", full + " · run " + runId, new Runnable() {
            public void run() { doRerun(); }
        });
    }

    private void doRerun() {
        rerunning = true;
        host.rebuild();
        GhApi.rerunFailedJobs(full, runId, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                rerunning = false;
                note = r.ok() ? "已提交重跑（新一次运行会出现在列表顶部）" : "重跑失败：" + GhApi.errText(r.code, r.msg());
                host.rebuild();
            }
        });
    }

    private static String dur(String a, String b) {
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss");
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            long d = f.parse(b.substring(0, 19)).getTime() - f.parse(a.substring(0, 19)).getTime();
            if (d < 1000) return d + " ms";
            if (d < 60000) return (d / 1000) + " 秒";
            return (d / 60000) + " 分 " + ((d % 60000) / 1000) + " 秒";
        } catch (Exception e) {
            return "";
        }
    }

    private void load() {
        busy = true;
        err = "";
        GhApi.runJobs(full, runId, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> l, boolean fromCache) {
                busy = false;
                loaded = true;
                jobs.clear();
                if (l != null) jobs.addAll(l);
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                loaded = true;
                err = "取作业失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
