package com.macang.app.page;

import android.content.Context;
import android.view.Gravity;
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
 * 单条问题详情（原生，v6.12.2）。
 *
 * 定位到的缺陷：v6.12.0 的 IssuesPage 只到列表，点一条就 openWeb 跳去看正文 —— 想看「这条到底说什么」
 * 必须等 WebView 起来、等 H5 引擎加载、再加载 Markdown 渲染；断网/慢网时基本等于打不开。
 * 正文与评论都只是纯文本，原生完全能显示：标题、状态、标签、作者、当天原文、评论（作者 + 时间 + 正文）。
 * Markdown 排版、图片附件、回复框仍然留网页版（底部一行给入口）。
 */
public class IssuePage extends Page {

    private final String full;
    private final int num;
    private Map<String, Object> issue;
    private List<Map<String, Object>> comments = new ArrayList<Map<String, Object>>();
    // v6.12.8：评论分页（原来一次 50 条封顶，长帖的老评论根本翻不到）
    private int cmtPage = 1;
    private boolean cmtMore = true, cmtLoading = false;
    private boolean busy = false;
    private boolean mdBody = true;        // v6.12.31：正文排版开关（默认按 Markdown 排版）
    // v6.12.10：时间线（评论 + 事件按发生顺序合并），与「评论」档二选一
    private boolean tlMode = false;
    private List<Map<String, Object>> tl = new ArrayList<Map<String, Object>>();
    private boolean tlBusy = false, tlMore = true;
    private int tlPage = 1;
    private String tlErr = "";
    private boolean cmtBusy = false;      // v6.12.5：发送评论在途
    private boolean stRowBusy = false;    // v6.12.6：关闭/重开在途
    private String draft = "";            // v6.12.7：回复草稿（rebuild 不丢字）
    private String quote = "";            // v6.12.7：待插入的引用块（点评论行产生）
    private String err = "";
    // v6.12.14：就地改标题/正文（PATCH，只送 title/body，不动 state）
    private boolean editOpen = false, editBusy = false;
    private String editNote = "";
    private String editTitle = "", editBody = "";
    private EditText edT, edB;
    // v6.12.15：标签与指派（真下发 PUT /labels、POST-DELETE /assignees）
    private boolean metaOpen = false, metaBusy = false;
    private String metaNote = "";
    private List<Map<String, Object>> repoLabels = new ArrayList<Map<String, Object>>();
    private List<Map<String, Object>> people = new ArrayList<Map<String, Object>>();
    private boolean metaLoaded = false;
    private final java.util.HashSet<String> labelPick = new java.util.HashSet<String>();
    // v6.12.16：锁定对话（PUT/DELETE /issues/{n}/lock，PR 也走 issues 端点）
    private boolean lockBusy = false;

    public IssuePage(NativeActivity h, String full, int num) {
        super(h);
        this.full = full;
        this.num = num;
    }

    public String title() { return "#" + num; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/issue/" + num; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            issue = null; comments.clear(); tl.clear(); tlPage = 1; tlMore = true; tlErr = ""; err = "";
            host.rebuild();
        }
    }

    public android.view.View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (issue == null) {
            if (!busy) load();
            TextView tip = Ui.label(c, th, err.length() > 0 ? err : "正在取问题…");
            tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
            col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
            if (err.length() > 0) col.addView(retryRow(c), new LinearLayout.LayoutParams(-1, Ui.dpi(c, 52)));
            return sv;
        }

        String title = Json.str(issue, "title");
        String stateS = Json.str(issue, "state");
        String user = Json.str(Json.obj(issue.get("user")), "login");
        String body = Json.str(issue, "body");
        String created = Json.str(issue, "created_at");
        String upd = Json.str(issue, "updated_at");
        boolean pr = issue.get("pull_request") != null;
        int cmt = Json.i(issue, "comments", 0);

        GroupCard head = new GroupCard(c);
        head.title("", -1, false, false);
        head.head.setVisibility(android.view.View.GONE);

        RowItem t1 = new RowItem(c);
        t1.set("", title.length() > 0 ? title : "（无标题）",
                (pr ? "合并请求" : "问题") + " · " + ("closed".equals(stateS) ? "已关闭" : "进行中")
                        + "　·　@" + user + "　·　💬" + cmt);
        t1.setIcon(pr ? "pull" : "issue");
        t1.arrow = false;
        t1.subLines(2);
        head.add(t1);

        String labels = labelText(issue);
        if (labels.length() > 0) {
            RowItem t2 = new RowItem(c);
            t2.set("", "标签", labels);
            t2.setIcon("tag");
            t2.arrow = false;
            t2.subLines(2);
            head.add(t2);
        }

        RowItem t3 = new RowItem(c);
        t3.set("", "时间", (created.length() >= 10 ? created.substring(0, 10) + " 提出" : "")
                + (upd.length() >= 10 && !upd.startsWith(created.substring(0, Math.min(10, created.length())))
                ? "　·　" + upd.substring(0, 10) + " 更新" : ""));
        t3.setIcon("info");
        t3.arrow = false;
        t3.subLines(1);
        t3.divider = false;
        head.add(t3);
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.31：正文不再只给「纯文本 / 去网页版看」——本机 MarkdownView 自绘排版，
        // 顶部一行可切回源码视图（贴代码、看原始语法时用）
        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        RowItem mdTog = new RowItem(c);
        mdTog.set("", mdBody ? "正文按排版显示" : "正文按源码显示", mdBody ? "点一下看原始 Markdown" : "点一下看排版结果");
        mdTog.setIcon("file");
        mdTog.right = mdBody ? "看源码" : "看排版";
        mdTog.subLines(1);
        mdTog.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { mdBody = !mdBody; host.rebuild(); }
        };
        GroupCard mdG = new GroupCard(c);
        mdG.title("", -1, false, false);
        mdG.head.setVisibility(android.view.View.GONE);
        mdG.add(mdTog);
        col.addView(mdG, new LinearLayout.LayoutParams(-1, -2));
        col.addView(mdBody ? mdCard(c, "正文", body) : textCard(c, "正文", body.length() == 0 ? "（没有写正文）" : body),
                new LinearLayout.LayoutParams(-1, -2));

        // v6.12.10：评论 / 时间线两档。评论接口只有评论，看不到「谁关了它、谁加了标签」——那些在 timeline 里
        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        GroupCard modeG = new GroupCard(c);
        modeG.title("", -1, false, false);
        modeG.head.setVisibility(android.view.View.GONE);
        RowItem modeRow = new RowItem(c);
        modeRow.set("", tlMode ? "评论与事件混排（时间线）" : "只看评论",
                tlMode ? "评论、关闭/重开、加标签、指派都按时间顺序列在一起" : "当前是评论档，点一下切到时间线看完整经过");
        modeRow.setIcon("trend");
        modeRow.right = tlMode ? "切回评论" : "看时间线";
        modeRow.divider = false;
        modeRow.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                tlMode = !tlMode;
                if (tlMode && tl.isEmpty() && !tlBusy) loadTimeline();
                host.rebuild();
            }
        };
        modeG.add(modeRow);
        col.addView(modeG, new LinearLayout.LayoutParams(-1, -2));

        if (tlMode) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard tg = new GroupCard(c);
            tg.title("时间线", tl.size(), false, true);
            tg.head.setVisibility(android.view.View.GONE);
            if (tlErr.length() > 0) {
                RowItem er = new RowItem(c);
                er.set("", tlErr, "点一下重试");
                er.setIcon("info");
                er.right = "重试";
                er.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { tl.clear(); tlPage = 1; tlMore = true; loadTimeline(); }
                };
                tg.add(er);
            } else if (tl.isEmpty()) {
                RowItem ld = new RowItem(c);
                ld.set("", tlBusy ? "正在取时间线…" : "没有时间线条目", tlBusy ? "" : "可能是号太老或权限不足");
                ld.setIcon("refresh");
                ld.arrow = false;
                tg.add(ld);
            }
            for (final Map<String, Object> m : tl) {
                String ev = Json.str(m, "event");
                String at = Json.str(m, "created_at");
                String who = Json.str(Json.obj(m.get("actor") == null ? m.get("user") : m.get("actor")), "login");
                RowItem r = new RowItem(c);
                if (ev.length() == 0) {
                    String txt = Json.str(m, "body");
                    r.set("", "@" + who + (at.length() >= 10 ? "　" + at.substring(0, 10) : "") + "　评论",
                            txt.length() == 0 ? "（空评论）" : txt);
                    r.setIcon("user");
                    r.right = "引用";          // v6.12.11：时间线里的评论也能直接引用进回复框
                    r.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            String w = Json.str(Json.obj(m.get("user") == null ? m.get("actor") : m.get("user")), "login");
                            String t = Json.str(m, "body");
                            quote = "> @" + w + " 写道：\n> "
                                    + (t.length() == 0 ? "" : t.replace("\n", "\n> ")) + "\n\n";
                            host.rebuild();
                        }
                    };
                } else {
                    r.set("", eventText(m, ev) ,
                            "@" + (who.length() > 0 ? who : "某人")
                                    + (at.length() >= 10 ? "　" + at.substring(0, 10) : ""));
                    r.setIcon(eventIcon(ev));
                    r.subLines(1);
                }
                r.arrow = false;
                r.subLines(ev.length() == 0 ? 3 : 1);
                tg.add(r);
            }
            if (tlMore && tl.size() > 0) {
                RowItem more = new RowItem(c);
                more.set("", tlBusy ? "正在取更多…" : "继续往前翻",
                        "第 " + (tlPage + 1) + " 页 · 已在 " + tl.size() + " 条");
                more.setIcon("refresh");
                more.right = tlBusy ? "取中" : "更多";
                if (!tlBusy) more.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { loadTimeline(); }
                };
                tg.add(more);
            }
            col.addView(tg, new LinearLayout.LayoutParams(-1, -2));
        }

        if (!tlMode && comments.size() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard cg = new GroupCard(c);
            cg.title("评论", comments.size(), false, true);
            cg.head.setVisibility(android.view.View.GONE);
            for (final Map<String, Object> m : comments) {
                String who = Json.str(Json.obj(m.get("user")), "login");
                String txt = Json.str(m, "body");
                String at = Json.str(m, "created_at");
                RowItem r = new RowItem(c);
                r.set("", "@" + who + (at.length() >= 10 ? "　" + at.substring(0, 10) : ""),
                        txt.length() == 0 ? "（空评论）" : txt);
                r.setIcon("user");
                r.right = "引用";       // v6.12.7：点评论行 = 把这段原文带进回复框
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
            // v6.12.8：还有下一页评论就给一行入口（点了续取，追加在后面）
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

        // v6.12.14：就地改标题/正文（PATCH /issues/{n}，只送 title 与 body）
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard edg = new GroupCard(c);
        edg.title("改标题与正文", -1, false, false);
        edg.head.setVisibility(android.view.View.GONE);
        RowItem edRow = new RowItem(c);
        edRow.set("", editOpen ? "收起编辑框" : "编辑这条" + (pr ? "合并请求" : "问题"),
                editOpen ? "改完点「保存修改」；不保存收起不影响原文" : "标题与正文就地改，不用跳网页版");
        edRow.setIcon("gear");
        edRow.right = editOpen ? "收起" : "编辑";
        edRow.subLines(2);
        edRow.divider = editOpen;
        edRow.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                if (!editOpen) { editTitle = title; editBody = body; }
                editOpen = !editOpen;
                host.rebuild();
            }
        };
        edg.add(edRow);
        if (editOpen) {
            edT = Ui.edit(c, th, "标题");
            edT.setText(editTitle.length() > 0 ? editTitle : title);
            edg.body.addView(edT, new LinearLayout.LayoutParams(-1, -2));
            edB = Ui.editMulti(c, th, "正文（纯文本 / Markdown 源码）", 6);
            edB.setText(editBody.length() > 0 ? editBody : body);
            LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(-1, -2);
            blp2.topMargin = Ui.dpi(c, 8);
            edg.body.addView(edB, blp2);
            final TextView save = Ui.button(c, th, editBusy ? "保存中…" : "保存修改");
            save.setOnClickListener(new android.view.View.OnClickListener() {
                public void onClick(android.view.View v) { saveEdit(save); }
            });
            LinearLayout.LayoutParams blp3 = new LinearLayout.LayoutParams(-1, -2);
            blp3.topMargin = Ui.dpi(c, 8);
            edg.body.addView(save, blp3);
            if (editNote.length() > 0) {
                TextView nt = Ui.label(c, th, editNote);
                nt.setTextColor(editNote.startsWith("失败") ? th.danger() : th.ok_());
                edg.body.addView(nt, new LinearLayout.LayoutParams(-1, -2));
            }
            TextView tip2 = Ui.label(c, th, "PATCH 只送标题与正文，不会顺手改掉开关状态；标题留空就不送标题。");
            edg.body.addView(tip2, new LinearLayout.LayoutParams(-1, -2));
        }
        col.addView(edg, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.15：标签与指派（会真的改线上，标签接口是全量替换语义）
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard mg = new GroupCard(c);
        mg.title("标签与指派", -1, false, false);
        mg.head.setVisibility(android.view.View.GONE);
        RowItem mRow = new RowItem(c);
        mRow.set("", metaOpen ? "收起标签与指派" : "改标签 / 改指派",
                metaOpen ? "标签勾选后一次性提交（全量替换）；指派点名字就加或减"
                        : "现在 " + labelPickCount() + " 个标签 · " + assigneeText(issue));
        mRow.setIcon("tag");
        mRow.right = metaOpen ? "收起" : "管理";
        mRow.subLines(2);
        mRow.divider = metaOpen;
        mRow.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                metaOpen = !metaOpen;
                if (metaOpen && !metaLoaded) loadMeta();
                host.rebuild();
            }
        };
        mg.add(mRow);
        if (metaOpen) {
            if (metaNote.length() > 0) {
                RowItem nt = new RowItem(c);
                nt.set("", "结果", metaNote);
                nt.setIcon("info");
                nt.arrow = false;
                nt.subLines(3);
                nt.divider = true;
                mg.add(nt);
            }
            RowItem labTitle = new RowItem(c);
            labTitle.set("", "标签（仓内有 " + repoLabels.size() + " 个）", "勾选=最终状态，取消勾选=去掉");
            labTitle.setIcon("tag");
            labTitle.arrow = false;
            labTitle.subLines(1);
            labTitle.divider = true;
            mg.add(labTitle);
            if (repoLabels.isEmpty()) {
                RowItem em = new RowItem(c);
                em.set("", "仓内还没有标签", "去网页版先建标签，这里才有得选");
                em.setIcon("info");
                em.arrow = false;
                em.divider = true;
                mg.add(em);
            }
            for (final Map<String, Object> lm : repoLabels) {
                final String lname = Json.str(lm, "name");
                boolean on = labelPick.contains(lname);
                RowItem lr = new RowItem(c);
                lr.set(on ? "☑" : "☐", lname, Json.str(lm, "description"));
                lr.subLines(1);
                lr.right = on ? "取消" : "选上";
                if (on) lr.emojiColor = th.accent();
                lr.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (!labelPick.remove(lname)) labelPick.add(lname);
                        host.rebuild();
                    }
                };
                mg.add(lr);
            }
            RowItem saveLab = new RowItem(c);
            saveLab.set("", metaBusy ? "提交中…" : ("提交标签（" + labelPick.size() + " 个）"),
                    "全量替换：没勾的会被去掉，勾上的会加上");
            saveLab.setIcon("check");
            saveLab.right = metaBusy ? "…" : "提交";
            saveLab.subLines(2);
            saveLab.divider = true;
            if (!metaBusy) {
                saveLab.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { saveLabels(); }
                };
            }
            mg.add(saveLab);

            RowItem asTitle = new RowItem(c);
            asTitle.set("", "指派（协作者 " + people.size() + " 位）", "点一下加指派，再点一下移除（一次一个人）");
            asTitle.setIcon("user");
            asTitle.arrow = false;
            asTitle.subLines(1);
            asTitle.divider = true;
            mg.add(asTitle);
            if (people.isEmpty()) {
                RowItem em2 = new RowItem(c);
                em2.set("", "拿不到协作者列表", "可能没有 push 权限，或这仓库只有你一个人");
                em2.setIcon("info");
                em2.arrow = false;
                em2.divider = true;
                mg.add(em2);
            }
            for (final Map<String, Object> pm : people) {
                final String login = Json.str(pm, "login");
                boolean on = isAssignee(issue, login);
                RowItem pr2 = new RowItem(c);
                pr2.set(on ? "●" : "○", login, on ? "当前已指派，点一下移除" : "点一下加为指派");
                pr2.subLines(1);
                pr2.right = on ? "移除" : "指派";
                if (on) pr2.emojiColor = th.accent();
                pr2.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (metaBusy) { host.toast("上一个还在提交"); return; }
                        if (isAssignee(issue, login)) unassign(login); else assign(login);
                    }
                };
                mg.add(pr2);
            }
        }
        col.addView(mg, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.6：关闭 / 重开（PATCH /issues/{n}），状态未知时不谎报、按钮按当前 state 取反
        final boolean isOpen = !"closed".equals(stateS);
        RowItem stRow = new RowItem(c);
        stRow.set("", isOpen ? "关闭这条问题" : "重新打开",
                isOpen ? "关掉后仍可继续评论，随时可重开" : "重新变成进行中");
        stRow.setIcon(isOpen ? "close" : "refresh");
        stRow.right = stRowBusy ? "处理中" : (isOpen ? "关闭" : "重开");
        stRow.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { toggleState(isOpen ? "closed" : "open"); }
        };
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard stG = new GroupCard(c);
        stG.title("", -1, false, false);
        stG.head.setVisibility(android.view.View.GONE);
        stG.add(stRow);
        col.addView(stG, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.18：复制这条的固定链接（issue 与 PR 前缀不同，别一律拼 issues）
        RowItem perma = new RowItem(c);
        final boolean isPr2 = issue != null && issue.get("pull_request") != null;
        final String permaUrl = "https://github.com/" + full + (isPr2 ? "/pull/" : "/issues/") + num;
        perma.set("", "复制这条的固定链接", permaUrl);
        perma.setIcon("link");
        perma.right = "复制";
        perma.subLines(2);
        perma.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                android.content.ClipboardManager cm =
                        (android.content.ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-issue", permaUrl));
                host.toast("链接已复制");
            }
        };
        GroupCard permaG = new GroupCard(c);
        permaG.title("", -1, false, false);
        permaG.head.setVisibility(android.view.View.GONE);
        permaG.add(perma);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
        plp.topMargin = Ui.dpi(c, 12);
        col.addView(permaG, plp);

        // v6.12.16：锁定 / 解锁对话
        final boolean locked = issue != null && Json.bool(issue, "locked", false);
        RowItem lkRow = new RowItem(c);
        lkRow.set("", locked ? "解锁这条对话" : "锁定这条对话",
                locked ? "解锁后可以继续评论" : "锁定后只有协作者能评论；需要 push 权限，无权限会 403");
        lkRow.setIcon(locked ? "refresh" : "lock");
        lkRow.right = lockBusy ? "处理中" : (locked ? "解锁" : "锁定");
        lkRow.subLines(2);
        lkRow.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { toggleLock(!locked); }
        };
        GroupCard lkG = new GroupCard(c);
        lkG.title("", -1, false, false);
        lkG.head.setVisibility(android.view.View.GONE);
        lkG.add(lkRow);
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(lkG, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.5：原生回复框（POST /issues/{n}/comments），发完立刻刷新本页评论
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "回复"), new LinearLayout.LayoutParams(-1, -2));
        final EditText cmtE = Ui.editMulti(c, th, ("closed".equals(stateS) ? "已关闭也能继续评论" : "写一条评论") + "（纯文本 / Markdown 源码）", 3);
        if (quote.length() > 0) {
            draft = quote + draft;          // 引用插在草稿最前，且只插一次
            quote = "";
        }
        if (draft.trim().length() == 0) {
            com.macang.app.core.Drafts.D dd =
                    com.macang.app.core.Drafts.get(com.macang.app.core.Drafts.COMMENT, full + "#" + num);
            if (dd != null && dd.body.trim().length() > 0) draft = dd.body;
        }
        cmtE.setText(draft);
        // v6.12.17：草稿状态明示（存了没有、多少字），别让人猜
        final TextView cmtHint = Ui.label(c, th, draftHintText(draft.length()));
        col.addView(cmtE, new LinearLayout.LayoutParams(-1, -2));
        col.addView(cmtHint, new LinearLayout.LayoutParams(-1, -2));
        final TextView clearDraft = Ui.label(c, th, "清空草稿");
        clearDraft.setTextColor(th.accent());
        clearDraft.setOnClickListener(new android.view.View.OnClickListener() {
            public void onClick(android.view.View v) {
                draft = "";
                cmtE.setText("");
                com.macang.app.core.Drafts.remove(com.macang.app.core.Drafts.COMMENT, full + "#" + num);
                if (cmtHint != null) cmtHint.setText(draftHintText(0));
                host.toast("草稿已清空");
            }
        });
        col.addView(clearDraft, new LinearLayout.LayoutParams(-1, -2));
        cmtE.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s2, int a, int b2, int d2) { }
            public void onTextChanged(CharSequence s2, int a, int b2, int d2) { }
            public void afterTextChanged(android.text.Editable e2) {
                draft = e2.toString();
                // v6.12.16：落本机草稿箱，切页/杀进程/断网发送失败都不丢
                com.macang.app.core.Drafts.save(com.macang.app.core.Drafts.COMMENT,
                        full + "#" + num, title() + " · " + full + "#" + num, draft);
                if (cmtHint != null) cmtHint.setText(draftHintText(e2.length()));
            }
        });

        final TextView cmtBtn = Ui.button(c, th, cmtBusy ? "发送中…" : "发送评论");
        cmtBtn.setOnClickListener(new android.view.View.OnClickListener() {
            public void onClick(android.view.View v) { sendComment(cmtE, cmtBtn); }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = Ui.dpi(c, 8);
        col.addView(cmtBtn, blp);

        // 网页版入口（Markdown 排版 / 图片 / 引用回复）
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard tail = new GroupCard(c);
        tail.title("", -1, false, false);
        tail.head.setVisibility(android.view.View.GONE);
        RowItem web = new RowItem(c);
        web.set("", "回到问题列表", "筛选、搜索、按标签看全部问题");
        web.setIcon("issue");
        web.right = "列表";
        web.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new IssuesPage(host, full), false); }
        };
        tail.add(web);
        col.addView(tail, new LinearLayout.LayoutParams(-1, -2));

        return sv;
    }

    /** v6.12.6：关闭 / 重开（成功后重取详情，状态与网页一致） */
    private int labelPickCount() {
        return issue == null ? 0 : Json.arr(issue.get("labels")).size();
    }

    private static String assigneeText(Map<String, Object> m) {
        if (m == null) return "无人";
        StringBuilder b = new StringBuilder();
        for (Object o : Json.arr(m.get("assignees"))) {
            String l = Json.str(Json.obj(o), "login");
            if (l.length() > 0) { if (b.length() > 0) b.append("、"); b.append(l); }
        }
        return b.length() == 0 ? "无人" : b.toString();
    }

    private static boolean isAssignee(Map<String, Object> m, String login) {
        if (m == null) return false;
        for (Object o : Json.arr(m.get("assignees"))) {
            if (login.equals(Json.str(Json.obj(o), "login"))) return true;
        }
        return false;
    }

    /** v6.12.15：展开时拉仓内标签 + 协作者，并把本条的现有标签灌进勾选集 */
    private void loadMeta() {
        metaLoaded = true;
        labelPick.clear();
        for (Object o : Json.arr(issue.get("labels"))) {
            String n = Json.str(Json.obj(o), "name");
            if (n.length() > 0) labelPick.add(n);
        }
        GhApi.labels(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                repoLabels = list;
                host.rebuild();
            }
            public void fail(int code, String msg) {
                metaNote = "标签列表取不到：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
        GhApi.collaborators(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                people = list;
                host.rebuild();
            }
            public void fail(int code, String msg) { }
        });
    }

    /** 标签是全量替换：把勾选集原样送上去 */
    private void saveLabels() {
        if (metaBusy) return;
        metaBusy = true;
        host.rebuild();
        GhApi.setLabels(full, num, new ArrayList<String>(labelPick), new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                metaBusy = false;
                metaNote = "标签已提交（" + labelPick.size() + " 个）";
                issue = item;
                host.rebuild();
            }
            public void fail(int code, String msg) {
                metaBusy = false;
                metaNote = "标签提交失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private void assign(final String login) {
        metaBusy = true;
        host.rebuild();
        GhApi.addAssignee(full, num, login, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                metaBusy = false;
                metaNote = "已指派 @" + login;
                issue = item;
                host.rebuild();
            }
            public void fail(int code, String msg) {
                metaBusy = false;
                metaNote = "指派失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private void unassign(final String login) {
        metaBusy = true;
        host.rebuild();
        GhApi.removeAssignee(full, num, login, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                metaBusy = false;
                metaNote = "已移除 @" + login;
                issue = item;
                host.rebuild();
            }
            public void fail(int code, String msg) {
                metaBusy = false;
                metaNote = "移除失败：" + GhApi.errText(code, msg) + "（若 404 可能是 DELETE 带 body 被代理丢了）";
                host.rebuild();
            }
        });
    }

    /** v6.12.17：草稿提示文案。空稿说清「没存」，有稿说清「存了、多少字」 */
    private String draftHintText(int n) {
        if (n == 0) return "还没有内容；写了会自动存进草稿箱，切页断网都不丢";
        return "草稿已自动保存 · " + n + " 字（本机，不上传）";
    }

    /** v6.12.16：锁 / 解锁。PR 与议题都打 /issues/{n}/lock —— /pulls 没有 lock 端点 */
    private void toggleLock(final boolean lock) {
        if (lockBusy) { host.toast("上一步还在处理"); return; }
        lockBusy = true;
        host.rebuild();
        GhApi.lockThread(full, num, lock, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                lockBusy = false;
                if (r.ok()) {
                    host.toast(lock ? "已锁定对话" : "已解锁对话");
                    // 只有 issue 这类顶层页面能拿到 locked 字段，刷新一次确认，而不是本地硬改
                    host.rebuild();
                    refreshIssue();
                } else {
                    host.toast("失败：" + GhApi.errText(r.code, r.msg())
                            + (r.code == 403 ? "（这条需要 push 权限）" : ""));
                    host.rebuild();
                }
            }
        });
    }

    /** 重新取一次详情（锁定状态、标签、指派的唯一可信来源都在服务端） */
    private void refreshIssue() {
        GhApi.issue(full, num, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                issue = item;
                host.rebuild();
            }
            public void fail(int code, String msg) { }
        });
    }

    private void toggleState(final String want) {
        if (stRowBusy) { host.toast("上一请求还在跑"); return; }
        stRowBusy = true;
        host.rebuild();
        GhApi.setIssueState(full, num, want, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                stRowBusy = false;
                issue = item;
                host.toast("open".equals(want) ? "已重新打开" : "已关闭");
                host.rebuild();
            }

            public void fail(int code, String msg) {
                stRowBusy = false;
                host.toast("操作失败：" + GhApi.errText(code, msg));
                host.rebuild();
            }
        });
    }

    /** v6.12.14：保存标题/正文。PR 走 /pulls/{n}，议题走 /issues/{n} —— 同一个按钮按类型分派 */
    private void saveEdit(final TextView btn) {
        if (editBusy) { host.toast("上一次还在保存"); return; }
        final String t2 = edT.getText().toString().trim();
        final String b2 = edB.getText().toString();
        if (t2.length() == 0 && b2.trim().length() == 0) {
            editNote = "失败：标题和正文都空，没有可保存的内容";
            host.rebuild();
            return;
        }
        editBusy = true;
        btn.setText("保存中…");
        btn.setEnabled(false);
        GhApi.ObjCb cb = new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                editBusy = false;
                editNote = "已保存（" + (t2.length() == 0 ? "正文" : "标题" + (b2.trim().length() == 0 ? "" : " + 正文")) + "）";
                editOpen = false;
                host.toast("已保存修改");
                issue = item;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                editBusy = false;
                editNote = "失败：" + GhApi.errText(code, msg);
                host.toast("保存失败：" + GhApi.errText(code, msg));
                host.rebuild();
            }
        };
        boolean isPr = issue != null && issue.get("pull_request") != null;
        if (isPr) GhApi.editPull(full, num, t2, b2, cb);
        else GhApi.editIssue(full, num, t2, b2, cb);
    }

    /** v6.12.5：发评论（成功就地刷新评论列表，不跳页） */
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
                draft = "";
                quote = "";
                com.macang.app.core.Drafts.remove(com.macang.app.core.Drafts.COMMENT, full + "#" + num);
                btn.setText("发送评论");
                btn.setEnabled(true);
                host.toast("评论已发送");
                comments.add(item);          // 先落到本地，再拉一次保证顺序与网页一致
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

    /** v6.12.31：Markdown 排版卡片（正文按标题/列表/引用/代码块渲染；排版由本机 MarkdownView 画） */
    private LinearLayout mdCard(Context c, String label, String body) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.round(th.card(), 12, th.line(), 0.8f, c));
        box.setPadding(Ui.dpi(c, 14), Ui.dpi(c, 12), Ui.dpi(c, 14), Ui.dpi(c, 14));
        TextView h = new TextView(c);
        h.setText(label);
        h.setTextSize(th.fontSp() - 3);
        h.setTextColor(th.faint());
        box.addView(h, new LinearLayout.LayoutParams(-1, -2));
        box.addView(com.macang.app.ui.MarkdownView.of(c, th, body, 40000), new LinearLayout.LayoutParams(-1, -2));
        return box;
    }

    /** 纯文本卡片：标题 + 多行正文（行距 1.25，长内容自动换行，不截断） */
    private LinearLayout textCard(Context c, String label, String body) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.round(th.card(), 12, th.line(), 0.8f, c));
        box.setPadding(Ui.dpi(c, 14), Ui.dpi(c, 12), Ui.dpi(c, 14), Ui.dpi(c, 14));

        TextView h = new TextView(c);
        h.setText(label);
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
        return box;
    }

    /** 事件的一句话说明（GitHub timeline 的 event 字段） */
    private static String eventText(Map<String, Object> m, String ev) {
        if ("closed".equals(ev)) return "关闭了这条";
        if ("reopened".equals(ev)) return "重新打开了这条";
        if ("labeled".equals(ev)) return "加了标签「" + Json.str(Json.obj(m.get("label")), "name") + "」";
        if ("unlabeled".equals(ev)) return "去掉了标签「" + Json.str(Json.obj(m.get("label")), "name") + "」";
        if ("assigned".equals(ev)) return "指派给 @" + Json.str(Json.obj(m.get("assignee")), "login");
        if ("unassigned".equals(ev)) return "取消了 @" + Json.str(Json.obj(m.get("assignee")), "login") + " 的指派";
        if ("review_requested".equals(ev)) return "请求 @" + Json.str(Json.obj(m.get("requested_reviewer")), "login") + " 评审";
        if ("review_request_removed".equals(ev)) return "撤回了评审请求";
        if ("merged".equals(ev)) return "合并了这个合并请求";
        if ("referenced".equals(ev)) return "引用了 " + Json.str(m, "commit_id");
        if ("cross-referenced".equals(ev)) return "被其它条目引用了";
        if ("committed".equals(ev)) return "提交了 " + Json.str(m, "sha");
        if ("milestoned".equals(ev)) return "放进了里程碑「" + Json.str(Json.obj(m.get("milestone")), "title") + "」";
        if ("demilestoned".equals(ev)) return "移出了里程碑";
        if ("renamed".equals(ev)) return "改了标题";
        if ("locked".equals(ev)) return "锁定了对话";
        if ("unlocked".equals(ev)) return "解锁了对话";
        if ("head_ref_force_pushed".equals(ev)) return "强推了分支";
        return ev;
    }

    private static String eventIcon(String ev) {
        if ("closed".equals(ev)) return "close";
        if ("reopened".equals(ev)) return "refresh";
        if ("labeled".equals(ev) || "unlabeled".equals(ev)) return "tag";
        if ("assigned".equals(ev) || "unassigned".equals(ev) || "review_requested".equals(ev)) return "user";
        if ("merged".equals(ev)) return "pull";
        if ("committed".equals(ev) || "referenced".equals(ev)) return "commit";
        return "info";
    }

    /** 取一页时间线（50 条/页），按「有没有 id/created_at 组合」去重 */
    private void loadTimeline() {
        if (tlBusy) { host.toast("上一请求还在跑"); return; }
        tlBusy = true;
        tlErr = "";
        host.rebuild();
        GhApi.timeline(full, num, tlPage, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                tlBusy = false;
                java.util.HashSet<String> has = new java.util.HashSet<String>();
                for (Map<String, Object> m : tl) has.add(Json.l(m, "id", 0) + "|" + Json.str(m, "created_at"));
                int added = 0;
                for (Map<String, Object> m : list) {
                    String k = Json.l(m, "id", 0) + "|" + Json.str(m, "created_at");
                    if (!has.contains(k)) { tl.add(m); has.add(k); added++; }
                }
                if (list.size() < 50 || added == 0) tlMore = false;
                else tlPage++;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                tlBusy = false;
                tlErr = "取时间线失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private android.view.View retryRow(Context c) {
        TextView b = Ui.button(c, th, "再试一次");
        b.setOnClickListener(new android.view.View.OnClickListener() {
            public void onClick(android.view.View v) { issue = null; comments.clear(); host.rebuild(); }
        });
        return b;
    }

    private String labelText(Map<String, Object> m) {
        StringBuilder b = new StringBuilder();
        for (Object o : Json.arr(m.get("labels"))) {
            String n = Json.str(Json.obj(o), "name");
            if (n.length() == 0) continue;
            if (b.length() > 0) b.append(" · ");
            b.append(n);
        }
        return b.toString();
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.issue(full, num, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                issue = item;
                host.rebuild();
                loadComments();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取问题失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private void loadComments() {
        GhApi.issueComments(full, num, 1, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                cmtPage = 1;
                cmtMore = list.size() >= 30;      // 满一页才可能有下一页
                if (list.size() != comments.size()) {
                    comments = list;
                    host.rebuild();
                }
            }

            public void fail(int code, String msg) {
                busy = false;      // 评论取失败不算致命：正文已经能看到
            }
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
}
