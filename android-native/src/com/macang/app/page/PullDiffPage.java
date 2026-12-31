package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.net.GhApi;
import com.macang.app.ui.DiffView;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.MarkdownView;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 合并请求逐行差异 + 行内评审意见 + 合并按钮（原生，v6.12.31）。
 *
 * 定位到的缺陷：PullPage 只到「改了哪些文件 / 通过没通过」，看 diff 与合并都 openWeb。
 * 正解：`/pulls/{n}/files` 带 patch，`/pulls/{n}/comments` 带行内意见，
 * 合并走 `PUT /pulls/{n}/merge`（写操作，二次确认）。
 */
public class PullDiffPage extends Page {

    private final String full;
    private final int num;
    private final List<Map<String, Object>> files = new ArrayList<Map<String, Object>>();
    private final List<Map<String, Object>> comments = new ArrayList<Map<String, Object>>();
    private boolean loaded = false, busy = false, merging = false, merged = false;
    private String err = "", mergeMsg = "";
    private String state = "", title = "";
    private int left = 2;

    public PullDiffPage(NativeActivity h, String full, int num) {
        super(h);
        this.full = full;
        this.num = num;
    }

    public String title() { return "差异与合并"; }

    public String subtitle() { return full + " #" + num; }

    public String path() { return "#/ghx/repo/" + full + "/pull/" + num + "/diff"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); loaded = false; files.clear(); comments.clear(); left = 2; err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (!loaded && !busy && left == 2 && autoLoad("left2")) load();

        TextView tip = Ui.label(c, th, busy ? "正在取差异…" : (err.length() > 0 ? err
                : (files.size() + " 个文件　·　" + comments.size() + " 条行内意见"
                + (merged || "merged".equals(state) ? "　·　已合并" : ""))));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (title.length() > 0) {
            GroupCard head = new GroupCard(c);
            head.title("", -1, false, false);
            head.head.setVisibility(View.GONE);
            RowItem m = new RowItem(c);
            m.set("", title, "状态：" + ("merged".equals(state) ? "已合并" : state));
            m.setIcon("pull");
            m.arrow = false;
            m.subLines(2);
            head.add(m);
            col.addView(head, new LinearLayout.LayoutParams(-1, -2));
        }

        for (Map<String, Object> f : files) {
            String name = Json.str(f, "filename");
            String patch = Json.str(f, "patch");
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            col.addView(GroupCard.section(c, name + "　+" + Json.i(f, "additions", 0)
                    + "　-" + Json.i(f, "deletions", 0)), new LinearLayout.LayoutParams(-1, -2));
            LinearLayout box = new LinearLayout(c);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackground(Ui.round(th.card(), 8, th.line(), 0.5f, c));
            box.setPadding(0, Ui.dpi(c, 4), 0, Ui.dpi(c, 4));
            box.addView(DiffView.of(c, th, patch), new LinearLayout.LayoutParams(-1, -2));
            col.addView(box, new LinearLayout.LayoutParams(-1, -2));
        }

        if (!comments.isEmpty()) {
            col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
            col.addView(GroupCard.section(c, "行内评审意见（" + comments.size() + "）"),
                    new LinearLayout.LayoutParams(-1, -2));
            GroupCard g = new GroupCard(c);
            g.title("", -1, false, false);
            g.head.setVisibility(View.GONE);
            for (Map<String, Object> m : comments) {
                String who = Json.str(Json.obj(m.get("user")), "login");
                String body = Json.str(m, "body");
                String at = Json.str(m, "path");
                int line = Json.i(m, "line", Json.i(m, "original_line", 0));
                RowItem r = new RowItem(c);
                r.set("", who + (at.length() > 0 ? "　·　" + at + (line > 0 ? ":" + line : "") : ""),
                        body.length() > 160 ? body.substring(0, 160) + "…" : body);
                r.setIcon("comment");
                r.arrow = false;
                r.subLines(4);
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard ops = new GroupCard(c);
        ops.title("", -1, false, false);
        ops.head.setVisibility(View.GONE);
        boolean canMerge = !merged && "merged".equals(state) == false
                && ("open".equals(state) || state.length() == 0);
        RowItem mrg = new RowItem(c);
        mrg.set("", merging ? "正在合并…" : (merged || "merged".equals(state) ? "已合并" : "合并这个请求"),
                mergeMsg.length() > 0 ? mergeMsg
                        : (canMerge ? "写操作 · 点一下先确认，再走 PUT /pulls/{n}/merge"
                        : "当前状态不可合并（已关闭或已合并）"));
        mrg.setIcon("check");
        mrg.right = merged ? "已合并" : "合并";
        mrg.subLines(2);
        mrg.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { askMerge(); }
        };
        ops.add(mrg);
        RowItem back = new RowItem(c);
        back.set("", "回到合并请求详情", "标题、检查项、讨论都在那一页");
        back.setIcon("pull");
        back.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new PullPage(host, full, num), false); }
        };
        ops.add(back);
        col.addView(ops, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void askMerge() {
        if (merged || merging || "merged".equals(state)) { host.toast("已经合并过了"); return; }
        host.confirm("合并 " + full + " #" + num + "？", "写操作：直接合并到默认分支", new Runnable() {
            public void run() { doMerge(); }
        });
    }

    private void doMerge() {
        merging = true;
        mergeMsg = "";
        host.rebuild();
        GhApi.mergePull(full, num, "merge", new GhApi.ObjCb() {
            public void ok(Map<String, Object> m, boolean fromCache) {
                merging = false;
                merged = true;
                mergeMsg = "合并结果：" + (Json.bool(m, "merged", false) ? "成功" : Json.str(m, "message"));
                host.rebuild();
            }

            public void fail(int code, String msg) {
                merging = false;
                mergeMsg = "合并失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private void load() {
        busy = true;
        err = "";
        left = 2;
        GhApi.pull(full, num, new GhApi.ObjCb() {
            public void ok(Map<String, Object> m, boolean fromCache) {
                title = Json.str(m, "title");
                state = Json.str(m, "state");
                if (Json.bool(m, "merged", false)) state = "merged";
                done();
            }

            public void fail(int code, String msg) {
                err = "取合并请求失败：" + GhApi.errText(code, msg);
                left = 0;
                busy = false;
                host.rebuild();
            }
        });
        GhApi.pullFiles(full, num, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> l, boolean fromCache) {
                files.clear();
                if (l != null) files.addAll(l);
                GhApi.pullComments(full, num, new GhApi.ListCb() {
                    public void ok(List<Map<String, Object>> c2, boolean cache2) {
                        comments.clear();
                        if (c2 != null) comments.addAll(c2);
                        done();
                    }

                    public void fail(int code, String msg) { done(); }
                });
            }

            public void fail(int code, String msg) {
                err = "取文件差异失败：" + GhApi.errText(code, msg);
                left = 0;
                busy = false;
                host.rebuild();
            }
        });
    }

    private void done() {
        left--;
        if (left <= 0) {
            busy = false;
            loaded = true;
            host.rebuild();
        }
    }
}
