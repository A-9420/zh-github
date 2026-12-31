package com.macang.app.page;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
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
 * 单条合并请求详情（原生，v6.12.2）。
 *
 * 定位到的缺陷：v6.12.1 的 PullsPage 只到列表，点一条 openWeb —— 想知道「这个 PR 改了哪些文件、
 * 加了几行删了几行」必须开网页版。GitHub 的 /pulls/{n} 与 /pulls/{n}/files 都是纯 JSON，
 * 原生可算也可列：分支从哪到哪、可合并与否、改了 N 个文件、+a/-d 合计，再逐文件列增删。
 * 具体 diff 行仍留给网页版（patch 长、要语法着色，原生不做半成品）。
 */
public class PullPage extends Page {

    private final String full;
    private final int num;
    private Map<String, Object> pull;
    private List<Map<String, Object>> files = new ArrayList<Map<String, Object>>();
    private List<Map<String, Object>> comments = new ArrayList<Map<String, Object>>();
    // v6.12.8：评论分页（与问题页同口径，30/页）
    private int cmtPage = 1;
    private boolean cmtMore = true, cmtLoading = false;
    private boolean busy = false;
    private boolean pullBusy = false;    // v6.12.6：关闭/重开在途
    private boolean cmtBusy = false;     // v6.12.7：评论在途
    private String cmtDraft = "", quote = "";   // v6.12.7：评论草稿与引用块（draft 已被「草稿 PR」占用）
    // v6.12.9：评审列表 + 文件改动行号区间展开
    private List<Map<String, Object>> reviews = new ArrayList<Map<String, Object>>();
    private boolean revDone = false, revBusy = false;
    private final java.util.HashSet<String> openFiles = new java.util.HashSet<String>();
    private String err = "";

    public PullPage(NativeActivity h, String full, int num) {
        super(h);
        this.full = full;
        this.num = num;
    }

    public String title() { return "#" + num; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/pull/" + num; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { pull = null; files.clear(); comments.clear(); err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (pull == null) {
            if (!busy) load();
            TextView tip = Ui.label(c, th, err.length() > 0 ? err : "正在取合并请求…");
            tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
            col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
            if (err.length() > 0) {
                TextView b = Ui.button(c, th, "再试一次");
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { pull = null; host.rebuild(); }
                });
                col.addView(b, new LinearLayout.LayoutParams(-1, Ui.dpi(c, 52)));
            }
            return sv;
        }

        String title = Json.str(pull, "title");
        String stateS = Json.str(pull, "state");
        boolean merged = Json.str(pull, "merged_at").length() > 0;
        boolean draft = Json.bool(pull, "draft", false);
        boolean mergeable = Json.bool(pull, "mergeable", true);
        String user = Json.str(Json.obj(pull.get("user")), "login");
        String from = Json.str(Json.obj(pull.get("head")), "label");
        String to = Json.str(Json.obj(pull.get("base")), "label");
        int add = Json.i(pull, "additions", 0);
        int del = Json.i(pull, "deletions", 0);
        int changed = Json.i(pull, "changed_files", 0);
        int cmt = Json.i(pull, "comments", 0);
        String created = Json.str(pull, "created_at");

        GroupCard head = new GroupCard(c);
        head.title("", -1, false, false);
        head.head.setVisibility(View.GONE);

        RowItem t1 = new RowItem(c);
        t1.set("", title, "合并请求 · " + (merged ? "已合并" : ("open".equals(stateS) ? "进行中" : "已关闭"))
                + (draft ? " · 草稿" : "") + "　·　@" + user);
        t1.setIcon("pull");
        t1.arrow = false;
        t1.subLines(2);
        head.add(t1);

        RowItem t2 = new RowItem(c);
        t2.set("", "从哪到哪", (from.length() > 0 ? from : "?") + "  →  " + (to.length() > 0 ? to : "?")
                + (mergeable ? "　·　可合并" : "　·　有冲突"));
        t2.setIcon("fork");
        t2.arrow = false;
        t2.subLines(2);
        head.add(t2);

        RowItem t3 = new RowItem(c);
        t3.set("", "改动合计", "+" + add + "  -" + del + "　·　" + changed + " 个文件　·　💬" + cmt
                + (created.length() >= 10 ? "　·　" + created.substring(0, 10) : ""));
        t3.setIcon("code");
        t3.arrow = false;
        t3.subLines(2);
        t3.divider = false;
        head.add(t3);
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.6：关闭 / 重开（PATCH /pulls/{n}）；已合并的不给重开按钮，避免点了必失败
        if (!merged) {
            final boolean isOpen = "open".equals(stateS);
            RowItem stRow = new RowItem(c);
            stRow.set("", isOpen ? "关闭这个合并请求" : "重新打开",
                    isOpen ? "关闭后仍可评论，随时可重开" : "重新变成进行中");
            stRow.setIcon(isOpen ? "close" : "refresh");
            stRow.right = pullBusy ? "处理中" : (isOpen ? "关闭" : "重开");
            stRow.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { toggleState(isOpen ? "closed" : "open"); }
            };
            col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
            GroupCard stG = new GroupCard(c);
            stG.title("", -1, false, false);
            stG.head.setVisibility(View.GONE);
            stG.add(stRow);
            col.addView(stG, new LinearLayout.LayoutParams(-1, -2));
        }

        if (files.size() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard fg = new GroupCard(c);
            fg.title("改了哪些文件", files.size(), false, true);
            fg.head.setVisibility(View.GONE);
            for (final Map<String, Object> f : files) {
                String name = Json.str(f, "filename");
                int a = Json.i(f, "additions", 0), d = Json.i(f, "deletions", 0);
                String status = Json.str(f, "status");
                String stText = "added".equals(status) ? "新增" : ("removed".equals(status) ? "删除"
                        : ("renamed".equals(status) ? "改名" : "修改"));
                String patch = Json.str(f, "patch");
                int hunks = countHunks(patch);
                boolean open = openFiles.contains(name);
                RowItem r = new RowItem(c);
                r.set("", name, stText + "　+" + a + "  -" + d
                        + (patch.length() == 0 ? "　·　二进制或过大，改动内容看网页版"
                        : "　·　" + hunks + " 处改动"));
                r.setIcon("code");
                r.right = patch.length() == 0 ? "网页版" : (open ? "收起" : "行号");
                r.subLines(1);
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        String p2 = Json.str(f, "patch");
                        String nm = Json.str(f, "filename");
                        if (p2.length() == 0) { host.toast("这个文件没有 patch（二进制或太大），去网页版看"); return; }
                        if (openFiles.contains(nm)) openFiles.remove(nm); else openFiles.add(nm);
                        host.rebuild();
                    }
                };
                fg.add(r);
                // v6.12.9：展开后按 @@ 头给出「原第几行 / 新第几行、增删几行」——不做 diff 着色，只给定位
                if (open) {
                    java.util.List<String> lines = hunkLines(patch, 8);
                    for (String ln : lines) {
                        RowItem hr = new RowItem(c);
                        hr.set("", "　" + ln, "");
                        hr.setIcon("code");
                        hr.arrow = false;
                        hr.subLines(1);
                        hr.divider = false;
                        fg.add(hr);
                    }
                    if (hunks > 8) {
                        RowItem hr = new RowItem(c);
                        hr.set("", "　还有 " + (hunks - 8) + " 处没列出", "改动内容与上下文在网页版看");
                        hr.setIcon("globe");
                        hr.arrow = false;
                        hr.subLines(1);
                        hr.divider = false;
                        fg.add(hr);
                    }
                }
            }
            col.addView(fg, new LinearLayout.LayoutParams(-1, -2));
        }

        // v6.12.9：评审列表（谁批了 / 谁提了修改意见 / 谁只评论了）
        if (reviews.size() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard rvg = new GroupCard(c);
            rvg.title("评审", reviews.size(), false, true);
            rvg.head.setVisibility(View.GONE);
            for (Map<String, Object> rv : reviews) {
                String who = Json.str(Json.obj(rv.get("user")), "login");
                String st = Json.str(rv, "state");
                String at = Json.str(rv, "submitted_at");
                String bodyR = Json.str(rv, "body");
                String head2 = bodyR.length() > 140 ? bodyR.substring(0, 140) + "…" : bodyR;
                String stCn = "APPROVED".equals(st) ? "已批准" : ("CHANGES_REQUESTED".equals(st) ? "要求修改"
                        : ("COMMENTED".equals(st) ? "留了评论" : ("DISMISSED".equals(st) ? "已作废" : st)));
                RowItem rr = new RowItem(c);
                rr.set("", "@" + who + "　" + stCn,
                        (head2.length() > 0 ? head2 : "（没有写评审说明）")
                                + (at.length() >= 10 ? "\n" + at.substring(0, 10) : ""));
                rr.setIcon("check");
                rr.right = stCn;
                rr.subLines(3);
                rvg.add(rr);
            }
            col.addView(rvg, new LinearLayout.LayoutParams(-1, -2));
        }

        String body = Json.str(pull, "body");
        if (body.length() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            LinearLayout box = new LinearLayout(c);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackground(Ui.round(th.card(), 12, th.line(), 0.8f, c));
            box.setPadding(Ui.dpi(c, 14), Ui.dpi(c, 12), Ui.dpi(c, 14), Ui.dpi(c, 14));
            TextView h = new TextView(c);
            h.setText("说明");
            h.setTextSize(th.fontSp() - 3);
            h.setTextColor(th.faint());
            box.addView(h, new LinearLayout.LayoutParams(-1, -2));
            TextView t = new TextView(c);
            t.setText(body);
            t.setTextSize(th.fontSp());
            t.setTextColor(th.text());
            t.setLineSpacing(Ui.sp(c, 3), 1f);
            t.setGravity(Gravity.LEFT);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dpi(c, 6);
            box.addView(t, lp);
            col.addView(box, new LinearLayout.LayoutParams(-1, -2));
        }

        if (comments.size() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard cg = new GroupCard(c);
            cg.title("评论", comments.size(), false, true);
            cg.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : comments) {
                String who = Json.str(Json.obj(m.get("user")), "login");
                String txt = Json.str(m, "body");
                String at = Json.str(m, "created_at");
                RowItem r = new RowItem(c);
                r.set("", "@" + who + (at.length() >= 10 ? "　" + at.substring(0, 10) : ""),
                        txt.length() == 0 ? "（空评论）" : txt);
                r.setIcon("user");
                r.right = "引用";
                r.subLines(3);
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        String w = Json.str(Json.obj(m.get("user")), "login");
                        String t = Json.str(m, "body");
                        quote = "> @" + w + " 写道：\n> " + (t.length() == 0 ? "" : t.replace("\n", "\n> ")) + "\n\n";
                        host.rebuild();
                    }
                };
                cg.add(r);
            }
            if (cmtMore) {
                RowItem more = new RowItem(c);
                more.set("", cmtLoading ? "正在取更多评论…" : "查看更多评论",
                        "第 " + (cmtPage + 1) + " 页 · 已在 " + comments.size() + " 条");
                more.setIcon("refresh");
                more.right = cmtLoading ? "取中" : "更多";
                if (!cmtLoading) more.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { loadMoreComments(); }
                };
                cg.add(more);
            }
            col.addView(cg, new LinearLayout.LayoutParams(-1, -2));
        }

        // v6.12.7：原生回复框（PR 评论与问题同一个接口）+ 引用原文
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "回复"), new LinearLayout.LayoutParams(-1, -2));
        final EditText cmtE = Ui.editMulti(c, th, "写一条评论（纯文本 / Markdown 源码）", 3);
        if (quote.length() > 0) { cmtDraft = quote + cmtDraft; quote = ""; }
        cmtE.setText(cmtDraft);
        cmtE.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s2, int a, int b2, int d2) { }
            public void onTextChanged(CharSequence s2, int a, int b2, int d2) { }
            public void afterTextChanged(android.text.Editable e2) { cmtDraft = e2.toString(); }
        });
        col.addView(cmtE, new LinearLayout.LayoutParams(-1, -2));
        final TextView cmtBtn = Ui.button(c, th, "发送评论");
        cmtBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { sendComment(cmtE, cmtBtn); }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = Ui.dpi(c, 8);
        col.addView(cmtBtn, blp);

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard tail = new GroupCard(c);
        tail.title("", -1, false, false);
        tail.head.setVisibility(View.GONE);
        RowItem web = new RowItem(c);
        web.set("", "在网页版看 diff", "逐行对比、行内评论、合并按钮都在这边");
        web.setIcon("globe");
        web.right = "网页版";
        web.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.openWeb("#/ghx/repo/" + full + "/pull/" + num); }
        };
        tail.add(web);
        col.addView(tail, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    /** v6.12.7：发评论（PR 与问题共用 /issues/{n}/comments），成功就地追加 */
    private void sendComment(final EditText e, final TextView btn) {
        if (cmtBusy) { host.toast("上一条还在发"); return; }
        final String body = e.getText().toString().trim();
        if (body.length() == 0) { host.toast("评论不能为空"); e.requestFocus(); return; }
        cmtBusy = true;
        btn.setText("发送中…");
        btn.setEnabled(false);
        GhApi.addComment(full, num, body, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                cmtBusy = false;
                e.setText("");
                cmtDraft = "";
                quote = "";
                btn.setText("发送评论");
                btn.setEnabled(true);
                host.toast("评论已发送");
                comments.add(item);
                host.rebuild();
            }

            public void fail(int code, String msg) {
                cmtBusy = false;
                btn.setText("发送评论");
                btn.setEnabled(true);
                host.toast("发送失败：" + GhApi.errText(code, msg));
            }
        });
    }

    /** v6.12.6：关闭 / 重开合并请求 */
    private void toggleState(final String want) {
        if (pullBusy) { host.toast("上一请求还在跑"); return; }
        pullBusy = true;
        host.rebuild();
        GhApi.setPullState(full, num, want, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                pullBusy = false;
                pull = item;
                host.toast("open".equals(want) ? "已重新打开" : "已关闭");
                host.rebuild();
            }

            public void fail(int code, String msg) {
                pullBusy = false;
                host.toast("操作失败：" + GhApi.errText(code, msg));
                host.rebuild();
            }
        });
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.pull(full, num, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                pull = item;
                host.rebuild();
                loadRest();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取合并请求失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private void loadRest() {
        GhApi.pullFiles(full, num, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                if (list.size() != files.size()) { files = list; host.rebuild(); }
            }

            public void fail(int code, String msg) { busy = false; }
        });
        if (!revDone && !revBusy) {
            revBusy = true;
            GhApi.pullReviews(full, num, new GhApi.ListCb() {
                public void ok(List<Map<String, Object>> l2, boolean fromCache) {
                    revBusy = false;
                    revDone = true;
                    if (l2.size() != reviews.size()) { reviews = l2; host.rebuild(); }
                }

                public void fail(int code, String msg) { revBusy = false; revDone = true; }
            });
        }
        GhApi.issueComments(full, num, 1, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                cmtPage = 1;
                cmtMore = list.size() >= 30;
                if (list.size() != comments.size()) { comments = list; host.rebuild(); }
            }

            public void fail(int code, String msg) { }
        });
    }

    /** v6.12.8：续取下一页评论（追加，不覆盖已看到的） */
    private void loadMoreComments() {
        if (cmtLoading || !cmtMore) return;
        cmtLoading = true;
        final int want = cmtPage + 1;
        host.rebuild();
        GhApi.issueComments(full, num, want, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                cmtLoading = false;
                int add = 0;
                java.util.Set<Long> has = new java.util.HashSet<Long>();
                for (Map<String, Object> m : comments) has.add(Json.l(m, "id", 0));
                for (Map<String, Object> m : list) {
                    long id = Json.l(m, "id", 0);
                    if (has.contains(id)) continue;
                    has.add(id);
                    comments.add(m);
                    add++;
                }
                cmtPage = want;
                cmtMore = list.size() >= 30;
                if (add == 0 && !cmtMore) host.toast("没有更多评论了");
                host.rebuild();
            }

            public void fail(int code, String msg) {
                cmtLoading = false;
                host.toast("取更多评论失败：" + GhApi.errText(code, msg));
                host.rebuild();
            }
        });
    }

    /** v6.12.9：数一处改动（patch 里每个 @@ 头算一处） */
    private static int countHunks(String patch) {
        if (patch == null || patch.length() == 0) return 0;
        return hunkLines(patch, Integer.MAX_VALUE).size();
    }

    /**
     * 从 patch 里抽 @@ -a,b +c,d @@ 头，翻译成「原第 a 起 b 行 → 新第 c 起 d 行，本处 +x -y」。
     * 只给定位信息，不渲染 diff 内容（着色还是网页版）。
     */
    private static java.util.List<String> hunkLines(String patch, int max) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        if (patch == null || patch.length() == 0) return out;
        String[] ls = patch.split("\n");
        for (int i = 0; i < ls.length && out.size() < max; i++) {
            String ln = ls[i];
            if (!ln.startsWith("@@")) continue;
            int oa = -1, ob = 1, na = -1, nb = 1;
            try {
                String core = ln.substring(2, ln.lastIndexOf("@@") > 0 ? ln.lastIndexOf("@@") : ln.length());
                String[] parts = core.trim().split(" ");
                for (String p2 : parts) {
                    if (p2.startsWith("-") && p2.length() > 1) {
                        String[] ab = p2.substring(1).split(",");
                        oa = Integer.parseInt(ab[0].trim());
                        ob = ab.length > 1 ? Integer.parseInt(ab[1].trim()) : 1;
                    } else if (p2.startsWith("+") && p2.length() > 1) {
                        String[] ab = p2.substring(1).split(",");
                        na = Integer.parseInt(ab[0].trim());
                        nb = ab.length > 1 ? Integer.parseInt(ab[1].trim()) : 1;
                    }
                }
            } catch (Throwable e) { continue; }
            if (oa <= 0 || na <= 0) continue;
            // 统计本处增删行数（到下一个 @@ 为止）
            int plus = 0, minus = 0;
            for (int j = i + 1; j < ls.length; j++) {
                String d2 = ls[j];
                if (d2.startsWith("@@")) break;
                if (d2.startsWith("+")) plus++;
                else if (d2.startsWith("-")) minus++;
            }
            out.add("原第 " + oa + " 起 " + ob + " 行　→　新第 " + na + " 起 " + nb + " 行　·　+" + plus + " -" + minus);
        }
        return out;
    }
}
