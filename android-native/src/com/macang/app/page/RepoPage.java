package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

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
 * 仓库详情（原生）：概览 + 快捷入口。
 * 代码 / 提交 / 问题 / 合并 / 富文本说明 → 交回 H5（这些域需要 Markdown、diff、WebView，永久留 H5）；
 * 发布 → 原生 ReleasesPage。
 */
public class RepoPage extends Page {

    private final String full;
    private Map<String, Object> data;
    private boolean starred = false, starKnown = false, starBusy = false;
    // v6.12.5：订阅状态 / 复刻在途（互不干扰，各自一把门闩）
    private boolean watched = false, watchKnown = false, watchBusy = false, forkBusy = false;
    // v6.12.7：README 预览（纯文本折叠，不渲染 Markdown）
    private String readmeText = "", readmePath = "";
    private boolean readmeDone = false, readmeBusy = false, readmeOpen = false;
    // v6.12.10：README 大纲（按 Markdown 标题切节，点一节只读那一节，不用滚整篇）
    private int readmeSec = -1;
    // v6.12.8：语言占比（/repos/{full}/languages）—— 单个 language 字段看不出分布
    private Map<String, Object> langs = null;
    private boolean langsBusy = false;
    // v6.12.11：最新一次 Actions 运行摘要（原来的「运行记录」要进去才看得见成败）
    private Map<String, Object> lastRun = null;
    private boolean runDone = false, runBusy = false;
    private String runErr = "";
    // v6.12.12：最近一次发布摘要（标签 / 时间 / 预发布 / 资产数）
    // v6.12.15：这个仓库最近在干什么（最近 3 条提交 + 最近 3 条未关闭议题）
    private List<Map<String, Object>> recentCmts = null;
    private List<Map<String, Object>> recentIssues = null;
    private boolean actDone = false, actBusy = false;
    private Map<String, Object> lastRel = null;
    private boolean relDone = false, relBusy = false;

    public RepoPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return full.indexOf('/') >= 0 ? full.substring(full.indexOf('/') + 1) : full; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { autoLoadReset(); load(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 8), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        GroupCard info = new GroupCard(c);
        info.title(full, -1, false, false);
        info.head.setVisibility(View.GONE);

        GhApi.Repo r = data == null ? null : GhApi.repoOf(data);
        String desc = r == null || r.desc == null || r.desc.length() == 0 ? "（无简介）" : r.desc;
        RowItem d = new RowItem(c);
        d.set("", "简介", desc);
        d.setIcon("book");
        d.arrow = false;
        d.subLines(2);
        info.add(d);

        RowItem stat = new RowItem(c);
        stat.set("", "统计", (r == null ? "" : "★" + Ui.num(r.stars) + "   ⑂" + Ui.num(r.forks)
                + "   " + (r.lang.length() > 0 ? r.lang : "未标注语言")
                + (r.private_ ? "   · 私有" : "") + (r.archived ? "   · 已归档" : "")));
        stat.setIcon(r == null ? "star" : (r.archived ? "archive" : (r.private_ ? "lock" : (r.fork ? "fork" : "star"))));
        stat.arrow = false;
        info.add(stat);

        RowItem upd = new RowItem(c);
        upd.set("", "最近更新", r == null ? "" : (r.rel() + "　·　默认分支 " + r.defaultBranch));
        upd.setIcon("refresh");
        upd.arrow = false;
        info.add(upd);
        col.addView(info, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.7：README 在仓库页顶部（纯文本折叠，Markdown 排版仍留网页版）
        if (readmeText.length() > 0) {
            col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
            GroupCard rg = new GroupCard(c);
            rg.title(readmePath.length() > 0 ? readmePath : "README", -1, false, false);
            rg.head.setVisibility(View.GONE);
            android.widget.TextView body = new android.widget.TextView(c);
            body.setText(readmeOpen ? readmeText : preview(readmeText, 12));
            body.setTextSize(th.fontSp() - 1);
            body.setTextColor(th.text());
            body.setLineSpacing(Ui.sp(c, 3), 1f);
            body.setTextIsSelectable(true);
            body.setBackground(Ui.round(th.card(), 12, th.line(), 0.8f, c));
            body.setPadding(Ui.dpi(c, 14), Ui.dpi(c, 12), Ui.dpi(c, 14), Ui.dpi(c, 12));
            LinearLayout.LayoutParams blp0 = new LinearLayout.LayoutParams(-1, -2);
            blp0.topMargin = Ui.dpi(c, 8);
            col.addView(body, blp0);

            RowItem tog = new RowItem(c);
            boolean cut = readmeText.split("\n", -1).length > 12;
            tog.set("", readmeOpen ? "收起 README" : "展开 README",
                    cut ? "纯文本原样显示，Markdown 符号保留不渲染" : "内容不长，已全部显示");
            tog.setIcon("book");
            tog.right = readmeOpen ? "收起" : "展开";
            tog.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { readmeOpen = !readmeOpen; host.rebuild(); }
            };
            rg.add(tog);
            RowItem rw = new RowItem(c);
            rw.set("", "读 README 全文", "本机 Markdown 自绘：标题 / 列表 / 代码块 / 表格行");
            rw.setIcon("file");
            rw.right = "全文";
            rw.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.open(new ReadmePage(host, full), false); }
            };
            rg.add(rw);
            col.addView(rg, new LinearLayout.LayoutParams(-1, -2));

            // v6.12.10：README 大纲 —— 长 README 在手机上滚到底很难找章节，按标题切出来直接跳读
            java.util.List<String> lines = splitLines(readmeText);
            java.util.List<int[]> hs = headings(lines);       // {level, lineIdx}
            if (hs.size() >= 2) {
                col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
                GroupCard og = new GroupCard(c);
                og.title("目录", hs.size(), true, true);
                og.head.setVisibility(View.GONE);
                for (int i = 0; i < hs.size(); i++) {
                    final int idx = i;
                    int lv = hs.get(i)[0];
                    int li = hs.get(i)[1];
                    String t = lines.get(li).replaceAll("^#+\\s*", "").trim();
                    boolean open = readmeSec == i;
                    RowItem or = new RowItem(c);
                    String pad = "";
                    for (int k = 1; k < lv; k++) pad += "　";
                    or.set("", pad + (t.length() > 0 ? t : "（无标题）"),
                            open ? "第 " + (li + 1) + " 行起　·　点收起" : "第 " + (li + 1) + " 行");
                    or.setIcon("book");
                    or.right = open ? "收起" : "读";
                    or.subLines(1);
                    or.divider = !open;
                    or.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            readmeSec = (readmeSec == idx) ? -1 : idx;
                            host.rebuild();
                        }
                    };
                    og.add(or);
                    if (open) {
                        String sec = section(lines, hs, idx);
                        android.widget.TextView sb = new android.widget.TextView(c);
                        sb.setText(sec.length() > 0 ? sec : "（这一节没有正文）");
                        sb.setTextSize(th.fontSp() - 1);
                        sb.setTextColor(sec.length() > 0 ? th.text() : th.sub());
                        sb.setLineSpacing(Ui.sp(c, 3), 1f);
                        sb.setTextIsSelectable(true);
                        sb.setBackground(Ui.round(th.bg(), 10, th.line(), 0.8f, c));
                        sb.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 10));
                        og.body.addView(sb, new LinearLayout.LayoutParams(-1, -2));
                    }
                }
                col.addView(og, new LinearLayout.LayoutParams(-1, -2));
            }
        }

        // v6.12.15：最近在干什么（提交 + 议题合并到一张卡，反映仓库活跃度）
        if (actDone) {
            col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
            col.addView(GroupCard.section(c, "这个仓库最近在干什么"), new LinearLayout.LayoutParams(-1, -2));
            GroupCard ag = new GroupCard(c);
            ag.title("", -1, false, false);
            ag.head.setVisibility(android.view.View.GONE);
            if (recentCmts != null) {
                for (final Map<String, Object> m : recentCmts) {
                    Map<String, Object> cm = Json.obj(m.get("commit"));
                    String msg = Json.str(cm, "message");
                    int nl = msg.indexOf('\n');
                    String first = nl >= 0 ? msg.substring(0, nl) : msg;
                    String sha = Json.str(m, "sha");
                    Map<String, Object> au = Json.obj(cm.get("author"));
                    String date = Json.str(au, "date");
                    RowItem rc = new RowItem(c);
                    rc.set("", first.length() > 0 ? first : "（无提交信息）",
                            "提交 · " + (sha.length() >= 7 ? sha.substring(0, 7) : sha)
                                    + (date.length() >= 10 ? "　·　" + date.substring(0, 10) : ""));
                    rc.subLines(2);
                    rc.setIcon("commit");
                    rc.right = "看";
                    final String fullSha = sha;
                    rc.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            if (fullSha.length() > 0) host.open(new CommitPage(host, full, fullSha), false);
                        }
                    };
                    ag.add(rc);
                }
            }
            if (recentIssues != null) {
                for (final Map<String, Object> m : recentIssues) {
                    final int num = Json.i(m, "number", 0);
                    String st = Json.str(m, "state");
                    RowItem rc = new RowItem(c);
                    rc.set("", "#" + num + "  " + Json.str(m, "title"),
                            ("open".equals(st) ? "未关闭" : "已关闭") + "　·　@"
                                    + Json.str(Json.obj(m.get("user")), "login")
                                    + "　·　💬" + Json.i(m, "comments", 0));
                    rc.subLines(2);
                    rc.setIcon("issue");
                    rc.right = "看";
                    rc.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) { host.open(new IssuePage(host, full, num), false); }
                    };
                    ag.add(rc);
                }
            }
            if ((recentCmts == null || recentCmts.isEmpty())
                    && (recentIssues == null || recentIssues.isEmpty())) {
                RowItem em = new RowItem(c);
                em.set("", "最近没有提交与议题", "空仓库或长时间没人动");
                em.setIcon("info");
                em.arrow = false;
                em.divider = false;
                ag.add(em);
            }
            RowItem allRow = new RowItem(c);
            allRow.set("", "看全部提交与议题", "提交列表 / 议题列表都是原生的，可翻页");
            allRow.setIcon("trend");
            allRow.right = "全部";
            allRow.divider = false;
            allRow.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.open(new CommitsPage(host, full), false); }
            };
            ag.add(allRow);
            col.addView(ag, new LinearLayout.LayoutParams(-1, -2));
        }

        // v6.12.8：关于信息块（许可证 / 语言占比 / 关注与复刻 / 未关闭问题 / 创建时间 / 官网 / 话题）
        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "关于"), new LinearLayout.LayoutParams(-1, -2));
        col.addView(aboutCard(c), new LinearLayout.LayoutParams(-1, -2));

        // v6.12.12：最近一次发布摘要
        if (relDone && lastRel != null) {
            col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
            col.addView(GroupCard.section(c, "最近发布"), new LinearLayout.LayoutParams(-1, -2));
            GroupCard relG = new GroupCard(c);
            relG.title("", -1, false, false);
            relG.head.setVisibility(View.GONE);
            String tag = Json.str(lastRel, "tag_name");
            String rname = Json.str(lastRel, "name");
            String published = Json.str(lastRel, "published_at");
            boolean pre = Json.bool(lastRel, "prerelease", false);
            boolean draft = Json.bool(lastRel, "draft", false);
            java.util.List<Object> assets = Json.arr(lastRel.get("assets"));
            RowItem relRow = new RowItem(c);
            relRow.set("", tag.length() > 0 ? tag : "（无标签）",
                    (rname.length() > 0 && !rname.equals(tag) ? rname + "　·　" : "")
                            + (draft ? "草稿 · 未发布" : (pre ? "预发布" : "正式发布"))
                            + (published.length() >= 10 ? "　·　" + published.substring(0, 10) : "")
                            + "　·　资产 " + assets.size() + " 个");
            relRow.setIcon("tag");
            relRow.right = draft ? "草稿" : (pre ? "预发布" : "最新");
            relRow.subLines(2);
            relRow.divider = false;
            relRow.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.open(new ReleasesPage(host, full), false); }
            };
            relG.add(relRow);
            col.addView(relG, new LinearLayout.LayoutParams(-1, -2));
        }

        // v6.12.11：最新一次运行摘要（结论 / 分支 / 事件 / 耗时，直达运行记录）
        if (runErr.length() > 0 || lastRun != null) {
            col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
            col.addView(GroupCard.section(c, "最新运行"), new LinearLayout.LayoutParams(-1, -2));
            GroupCard rg2 = new GroupCard(c);
            rg2.title("", -1, false, false);
            rg2.head.setVisibility(View.GONE);
            if (runErr.length() > 0) {
                RowItem er = new RowItem(c);
                er.set("", runErr, "点一下重取");
                er.setIcon("info");
                er.right = "重试";
                er.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { runDone = false; runErr = ""; host.rebuild(); }
                };
                rg2.add(er);
            } else {
                String verdict = GhApi.runVerdict(lastRun);
                String tone = GhApi.runTone(lastRun);
                String wf = Json.str(lastRun, "name");
                if (wf.length() == 0) wf = Json.str(lastRun, "display_title");
                String br = Json.str(lastRun, "head_branch");
                String ev = Json.str(lastRun, "event");
                long dur = GhApi.runDurationMs(lastRun);
                String created = Json.str(lastRun, "created_at");
                RowItem run = new RowItem(c);
                run.set("", "最近一次：" + verdict + "　" + (wf.length() > 0 ? wf : ""),
                        (br.length() > 0 ? "分支 " + br : "") + (ev.length() > 0 ? "　·　" + ev : "")
                                + (dur > 0 ? "　·　耗时 " + GhApi.durText(dur) : "")
                                + (created.length() >= 10 ? "　·　" + created.substring(0, 10) : ""));
                run.setIcon("bolt");
                run.right = verdict;
                run.iconColor = "success".equals(tone) ? th.ok_() : ("fail".equals(tone) ? th.danger() : 0);
                run.subLines(2);
                run.divider = false;
                run.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { host.open(new ActionsPage(host, full), false); }
                };
                rg2.add(run);
            }
            col.addView(rg2, new LinearLayout.LayoutParams(-1, -2));
        }

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "动作"), new LinearLayout.LayoutParams(-1, -2));

        GroupCard ops = new GroupCard(c);
        ops.title("", -1, false, false);
        ops.head.setVisibility(View.GONE);
        final String hx = "#/ghx/" + full;
        // v6.12.18：两个复制入口 —— 克隆地址（git clone 用）与仓库主页链接（发给别人用）
        RowItem cl = new RowItem(c);
        cl.set("", "复制克隆地址", "https://github.com/" + full + ".git　·　粘到 git clone 后面");
        cl.setIcon("link");
        cl.right = "复制";
        cl.subLines(2);
        cl.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                android.content.ClipboardManager cm =
                        (android.content.ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-clone",
                        "https://github.com/" + full + ".git"));
                host.toast("克隆地址已复制");
            }
        };
        ops.add(cl);
        // v6.12.20：只要一份最新代码时用浅克隆 —— 整库克隆对大仓库是几十秒到几分钟的差别
        RowItem shallow = new RowItem(c);
        shallow.set("", "复制浅克隆命令", "git clone --depth 1 https://github.com/" + full
                + ".git　·　只取最新一次提交，大仓库快很多");
        shallow.setIcon("download");
        shallow.right = "复制";
        shallow.subLines(2);
        shallow.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                android.content.ClipboardManager cm =
                        (android.content.ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-shallow",
                        "git clone --depth 1 https://github.com/" + full + ".git"));
                host.toast("浅克隆命令已复制");
            }
        };
        ops.add(shallow);
        RowItem home = new RowItem(c);
        home.set("", "复制仓库链接", "https://github.com/" + full);
        home.setIcon("globe");
        home.right = "复制";
        home.subLines(2);
        home.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                android.content.ClipboardManager cm =
                        (android.content.ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-repo",
                        "https://github.com/" + full));
                host.toast("仓库链接已复制");
            }
        };
        ops.add(home);
        // v6.12.0：星标改原生（GET /user/starred 判状态，PUT/DELETE 切换），不再甩回网页版
        final RowItem starRow = new RowItem(c);
        starRow.set("", starKnown ? (starred ? "取消星标" : "星标这个仓库")
                        : "星标 / 取消星标",
                starKnown ? (starred ? "已经星标了 · 点一下取消" : "还没星标 · 点一下加进星标列表")
                        : "正在读星标状态…");
        starRow.setIcon("star");
        starRow.right = starKnown ? (starred ? "已星标" : "未星标") : "";
        starRow.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { toggleStar(it); }
        };
        ops.add(starRow);
        // v6.12.5：复刻改原生（POST /repos/{full}/forks，成功直接进自己的复刻仓）
        final RowItem forkRow = new RowItem(c);
        forkRow.set("", forkBusy ? "正在复刻…" : "复刻到自己账号",
                "在自己名下建一份动手改 · 目标名 " + full.replace('/', '-'));
        forkRow.setIcon("fork");
        forkRow.right = forkBusy ? "处理中" : "";
        forkRow.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { doFork(); }
        };
        ops.add(forkRow);
        // v6.12.5：订阅改原生（GET /subscription 判状态，PUT/DELETE 切换）
        final RowItem watchRow = new RowItem(c);
        watchRow.set("", watchKnown ? (watched ? "取消关注这个仓库" : "关注这个仓库的动态")
                        : "关注 / 取消关注动态",
                watchKnown ? (watched ? "已订阅：问题、发布、提交都会推通知" : "未订阅：不推这个仓库的通知")
                        : "正在读订阅状态…");
        watchRow.setIcon("bell");
        watchRow.right = watchKnown ? (watched ? "已订阅" : "未订阅") : "";
        watchRow.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { toggleWatch(); }
        };
        ops.add(watchRow);
        ops.add(go("link", "分享", "复制或分享仓库链接", hx));
        col.addView(ops, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "分区（未原生化域交回网页版）"), new LinearLayout.LayoutParams(-1, -2));

        GroupCard tabs = new GroupCard(c);
        tabs.title("", -1, false, false);
        tabs.head.setVisibility(View.GONE);
        final RowItem rel = new RowItem(c);
        rel.set("", "发布", "版本与安装包（原生页）");
        rel.setIcon("tag");
        rel.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new ReleasesPage(host, full), false); }
        };
        tabs.add(rel);
        // v6.12.0：问题列表原生化；其余域（代码/提交/合并/Actions/设置）仍留 H5
        final RowItem iss = new RowItem(c);
        iss.set("", "问题", "未关闭 / 全部 / 已关闭（原生列表）");
        iss.setIcon("issue");
        iss.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new IssuesPage(host, full), false); }
        };
        tabs.add(iss);
        // v6.12.1：提交 / 合并 也走原生列表（diff 详情仍留 H5）
        final RowItem cmR = new RowItem(c);
        cmR.set("", "提交", "最近 30 条（原生列表）");
        cmR.setIcon("commit");
        cmR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new CommitsPage(host, full), false); }
        };
        tabs.add(cmR);

        final RowItem prR = new RowItem(c);
        prR.set("", "合并请求", "进行中 / 已关闭 / 全部（原生列表）");
        prR.setIcon("pull");
        prR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new PullsPage(host, full), false); }
        };
        tabs.add(prR);

        // v6.12.21：讨论区（GraphQL）与统计（/stats/*）—— 之前整个域只能开网页版
        final RowItem discR = new RowItem(c);
        discR.set("", "讨论", "分类 / 是否已回答 / 回复（原生列表，需 GraphQL）");
        discR.setIcon("issue");
        discR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new DiscussionsPage(host, full), false); }
        };
        tabs.add(discR);

        // v6.12.22：安全告警（Dependabot / Secret scanning，只读）
        // v6.12.23：Projects v2（只有 GraphQL；原生只读列出，不做拖拽）
        final RowItem projR = new RowItem(c);
        projR.set("", "项目", "Projects v2 列表（看板拖拽仍留网页版）");
        projR.setIcon("box");
        projR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new ProjectsPage(host, full), false); }
        };
        tabs.add(projR);

        final RowItem secR = new RowItem(c);
        secR.set("", "安全", "依赖漏洞与密钥泄漏告警（原生只读，处置去网页版）");
        secR.setIcon("lock");
        secR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new SecurityPage(host, full), false); }
        };
        tabs.add(secR);

        final RowItem insR = new RowItem(c);
        insR.set("", "统计", "近 12 周提交节奏 / 参与度 / 代码增减（原生条图）");
        insR.setIcon("trend");
        insR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new InsightsPage(host, full), false); }
        };
        tabs.add(insR);

        // v6.12.3：设置 / 协作者 / 仓库内搜索 走原生
        final RowItem setR = new RowItem(c);
        setR.set("", "设置", "描述 / 可见性 / 默认分支 / 归档");
        setR.setIcon("gear");
        setR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new RepoSettingsPage(host, full), false); }
        };
        tabs.add(setR);

        final RowItem colR = new RowItem(c);
        colR.set("", "协作者", "谁能动这个仓库、各自权限");
        colR.setIcon("user");
        colR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new CollaboratorsPage(host, full), false); }
        };
        tabs.add(colR);

        // v6.12.8：谁点了星标 / 谁在 watch —— 原来只有「★N」一个数字，名单只能去网页版
        final RowItem stargzR = new RowItem(c);
        stargzR.set("", "收藏者",
                (r != null ? "★" + Ui.num(r.stars) + " · " : "") + "都是谁点的星（原生列表）");
        stargzR.setIcon("star");
        stargzR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new RepoPeoplePage(host, full, RepoPeoplePage.MODE_STARS), false); }
        };
        tabs.add(stargzR);

        final RowItem watchR2 = new RowItem(c);
        watchR2.set("", "关注者",
                "订阅了这个仓库动态的人（原生列表）");
        watchR2.setIcon("bell");
        watchR2.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new RepoPeoplePage(host, full, RepoPeoplePage.MODE_WATCH), false); }
        };
        tabs.add(watchR2);

        final RowItem csR = new RowItem(c);
        csR.set("", "仓库内搜索", "按关键词找文件");
        csR.setIcon("search");
        csR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new CodeSearchPage(host, full), false); }
        };
        tabs.add(csR);

        // v6.12.4：运行记录 / 分支 / 标签里程碑 也走原生
        final RowItem actR = new RowItem(c);
        actR.set("", "运行记录", "最近 20 次 Actions，成功与否一眼可见");
        actR.setIcon("bolt");
        actR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new ActionsPage(host, full), false); }
        };
        tabs.add(actR);

        final RowItem brR = new RowItem(c);
        brR.set("", "分支", "有哪些分支、哪条默认、是否受保护");
        brR.setIcon("fork");
        brR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new BranchesPage(host, full), false); }
        };
        tabs.add(brR);

        final RowItem lbR = new RowItem(c);
        lbR.set("", "标签与里程碑", "标签体系 + 里程碑进度");
        lbR.setIcon("tag");
        lbR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new LabelsPage(host, full), false); }
        };
        tabs.add(lbR);

        // v6.12.5：代码浏览原生化（目录列表 + 文本预览），不再是「在网页版打开」
        final RowItem codeR = new RowItem(c);
        codeR.set("", "代码", "目录浏览 + 文本预览（原生）");
        codeR.setIcon("code");
        codeR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new FilesPage(host, full, ""), false); }
        };
        tabs.add(codeR);
        col.addView(tabs, new LinearLayout.LayoutParams(-1, -2));

        if (data == null && autoLoad("data")) load();
        if (langs == null && !langsBusy && autoLoad("langs")) loadLangs();
        if (!readmeDone && !readmeBusy && autoLoad("readme")) loadReadme();
        if (!runDone && !runBusy && autoLoad("run")) loadLatestRun();
        if (!relDone && !relBusy && autoLoad("rel")) loadLatestRelease();
        if (!actDone && !actBusy && autoLoad("act")) loadRecentActivity();
        if (!starKnown && !starBusy && autoLoad("star")) loadStar();
        if (!watchKnown && !watchBusy && autoLoad("watch")) loadWatch();
        return sv;
    }

    /** v6.12.15：最近提交（3 条）+ 最近未关闭议题（3 条）。两个接口各自失败互不影响 */
    private void loadRecentActivity() {
        actBusy = true;
        final boolean[] got = new boolean[]{false, false};
        GhApi.commitsPaged(full, 1, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                recentCmts = new ArrayList<Map<String, Object>>();
                for (int i = 0; i < list.size() && i < 3; i++) recentCmts.add(list.get(i));
                got[0] = true;
                if (got[0] && got[1]) actDone = true;
                host.rebuild();
            }
            public void fail(int code, String msg) {
                recentCmts = new ArrayList<Map<String, Object>>();
                got[0] = true;
                if (got[0] && got[1]) actDone = true;
                host.rebuild();
            }
        });
        GhApi.issuesPaged(full, "open", 1, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                recentIssues = new ArrayList<Map<String, Object>>();
                for (Map<String, Object> m : list) {
                    if (m.get("pull_request") != null) continue;     // 议题列表会把 PR 也混进来，这里剔掉
                    recentIssues.add(m);
                    if (recentIssues.size() >= 3) break;
                }
                got[1] = true;
                actDone = true;
                actBusy = false;
                host.rebuild();
            }
            public void fail(int code, String msg) {
                recentIssues = new ArrayList<Map<String, Object>>();
                got[1] = true;
                actDone = true;
                actBusy = false;
                host.rebuild();
            }
        });
    }

    /** v6.12.8：关于块（全部字段都来自 repo 对象；语言占比来自 /languages） */
    private android.view.View aboutCard(Context c) {
        Map<String, Object> m = data == null ? new java.util.HashMap<String, Object>() : data;
        GhApi.Repo r = data == null ? null : GhApi.repoOf(data);

        GroupCard g = new GroupCard(c);
        g.title("", -1, false, false);
        g.head.setVisibility(View.GONE);

        // 许可证
        Map<String, Object> lic = Json.obj(m.get("license"));
        String licName = Json.str(lic, "spdx_id");
        if (licName.length() == 0 || "NOASSERTION".equals(licName)) licName = Json.str(lic, "name");
        RowItem licR = new RowItem(c);
        licR.set("", "许可证", licName.length() == 0 ? "没有声明许可证" : licName);
        licR.setIcon("info");
        licR.arrow = false;
        g.add(licR);

        // 语言占比（前三，按字节）
        RowItem lgR = new RowItem(c);
        lgR.set("", "语言占比", langText());
        lgR.setIcon("code");
        lgR.subLines(2);
        lgR.arrow = false;
        g.add(lgR);

        // 星标 / 关注 / 复刻 / 未关闭问题
        int watchN = Json.i(m, "subscribers_count", 0);
        int openIss = Json.i(m, "open_issues_count", 0);
        RowItem numR = new RowItem(c);
        numR.set("", "数据",
                (r == null ? "" : "★" + Ui.num(r.stars) + "　⑂" + Ui.num(r.forks))
                        + "　👁" + Ui.num(watchN) + "　未关闭 " + Ui.num(openIss));
        numR.setIcon("star");
        numR.subLines(1);
        numR.arrow = false;
        g.add(numR);

        // 创建时间
        String made = Json.str(m, "created_at");
        RowItem timeR = new RowItem(c);
        timeR.set("", "创建时间", made.length() >= 10 ? made.substring(0, 10) : "（未知）");
        timeR.setIcon("refresh");
        timeR.arrow = false;
        g.add(timeR);

        // 官网
        final String home = Json.str(m, "homepage");
        if (home.length() > 0) {
            RowItem hp = new RowItem(c);
            hp.set("", "官网", home);
            hp.setIcon("globe");
            hp.right = "打开";
            hp.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    try {
                        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(home.startsWith("http") ? home : "https://" + home));
                        host.startActivity(i);
                    } catch (Throwable e) {
                        host.toast("没有能打开链接的应用");
                    }
                }
            };
            g.add(hp);
        }

        // 话题
        List<Object> topics = Json.arr(m.get("topics"));
        if (topics.size() > 0) {
            StringBuilder b = new StringBuilder();
            for (Object o : topics) {
                String t = String.valueOf(o);
                if (b.length() > 0) b.append(" · ");
                b.append("#").append(t);
            }
            RowItem tp = new RowItem(c);
            tp.set("", "话题", b.toString());
            tp.setIcon("tag");
            tp.subLines(2);
            tp.arrow = false;
            g.add(tp);
        }
        return g;
    }

    /** 语言占比文本：取字节数最大的前三种，百分比按总量算（取不到就直说） */
    private String langText() {
        if (langs == null || langs.isEmpty()) return langsBusy ? "正在取语言占比…" : "没取到语言数据";
        int n = langs.size();
        String[] names = new String[n];
        long[] bytes = new long[n];
        long total = 0;
        int i = 0;
        for (Map.Entry<String, Object> e : langs.entrySet()) {
            names[i] = e.getKey();
            long v = 0;
            try { v = (long) Double.parseDouble(String.valueOf(e.getValue())); } catch (Throwable ig) { v = 0; }
            bytes[i] = v;
            total += v;
            i++;
        }
        // 只排前 3，手写插入排序（零依赖，n 很小）
        for (int a = 0; a < n; a++) {
            for (int b = a + 1; b < n; b++) {
                if (bytes[b] > bytes[a]) {
                    long tb = bytes[a]; bytes[a] = bytes[b]; bytes[b] = tb;
                    String tn = names[a]; names[a] = names[b]; names[b] = tn;
                }
            }
        }
        StringBuilder out = new StringBuilder();
        int top = Math.min(3, n);
        for (int a = 0; a < top; a++) {
            if (out.length() > 0) out.append("　");
            int pct = total <= 0 ? 0 : (int) Math.round(bytes[a] * 100.0 / total);
            out.append(names[a]).append(" ").append(pct).append("%");
        }
        if (n > top) out.append("　等 ").append(n).append(" 种");
        return out.toString();
    }

    /** v6.12.8：取语言占比（一次就够，失败不反复打） */
    private void loadLangs() {
        langsBusy = true;
        GhApi.languages(full, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                langsBusy = false;
                langs = item;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                langsBusy = false;
                langs = new java.util.HashMap<String, Object>();   // 空表 = 已尝试过，别再打
                host.rebuild();
            }
        });
    }

    /** v6.12.7：取 README（base64 解码；404=没有 README，按空的处理，不骚扰用户） */
    private void loadReadme() {
        readmeBusy = true;
        GhApi.readme(full, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                readmeBusy = false;
                readmeDone = true;
                readmePath = Json.str(item, "path");
                String b64 = Json.str(item, "content");
                String txt = "";
                if (b64.length() > 0) {
                    try {
                        byte[] raw = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
                        txt = new String(raw, "UTF-8");
                    } catch (Throwable e) { txt = ""; }
                }
                boolean changed = !txt.equals(readmeText);
                readmeText = txt;
                if (changed) host.rebuild();
            }

            public void fail(int code, String msg) {
                readmeBusy = false;
                readmeDone = true;      // 404 就是没 README，重试没意义；其它错误也不反复打
                readmeText = "";
            }
        });
    }

    private static java.util.List<String> splitLines(String t) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        if (t == null || t.length() == 0) return out;
        for (String s2 : t.split("\n", -1)) out.add(s2);
        return out;
    }

    /** README 里的一到六级标题：`# `、`## `…（要求 # 后有空格，避免把 `#话题` 误判成标题） */
    private static java.util.List<int[]> headings(java.util.List<String> lines) {
        java.util.List<int[]> out = new java.util.ArrayList<int[]>();
        boolean inFence = false;
        for (int i = 0; i < lines.size(); i++) {
            String s2 = lines.get(i);
            if (s2.trim().startsWith("```")) { inFence = !inFence; continue; }
            if (inFence) continue;                       // 代码块里的 # 是注释，不是标题
            int n = 0;
            while (n < s2.length() && s2.charAt(n) == '#' && n < 6) n++;
            if (n >= 1 && n < s2.length() && (s2.charAt(n) == ' ' || s2.charAt(n) == '\t')) {
                out.add(new int[]{n, i});
            }
        }
        return out;
    }

    /** 一节正文 = 该标题下一行起，到下一个「同级或更高」标题前为止；末节到文末 */
    private static String section(java.util.List<String> lines, java.util.List<int[]> hs, int idx) {
        int lv = hs.get(idx)[0];
        int from = hs.get(idx)[1] + 1;
        int to = lines.size();
        for (int j = idx + 1; j < hs.size(); j++) {
            if (hs.get(j)[0] <= lv) { to = hs.get(j)[1]; break; }
        }
        StringBuilder b = new StringBuilder();
        for (int i = from; i < to; i++) {
            String s2 = lines.get(i).trim();
            if (s2.length() == 0 && b.length() == 0) continue;   // 去掉节首空行
            if (b.length() > 0) b.append('\n');
            b.append(lines.get(i));
        }
        return b.toString().trim();
    }

    /** 只取前 n 行（折叠态），不截断单行内容 */
    private static String preview(String text, int lines) {
        String[] ls = text.split("\n", -1);
        if (ls.length <= lines) return text;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < lines; i++) { b.append(ls[i]); if (i < lines - 1) b.append('\n'); }
        b.append("\n…");
        return b.toString();
    }

    /** v6.12.12：读最近一次发布（首条即最新；仓库没有发布就干脆不显示这一块） */
    private void loadLatestRelease() {
        relBusy = true;
        GhApi.releasesPaged(full, 1, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                relBusy = false;
                relDone = true;
                lastRel = list.size() > 0 ? list.get(0) : null;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                relBusy = false;
                relDone = true;          // 失败不显示摘要卡，也不打扰用户（仓库页已有入口）
                lastRel = null;
                host.rebuild();
            }
        });
    }

    /** v6.12.11：读最新一次 Actions 运行（仓库没跑过工作流时 total_count=0，按「没有」处理） */
    private void loadLatestRun() {
        runBusy = true;
        GhApi.latestRun(full, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                runBusy = false;
                runDone = true;
                // getObj 已经把 JSON 解析成 Map，runs 直接就是数组，不能拿 toList（它吃的是 JSON 字符串）
                java.util.List<Object> runs = Json.arr(item.get("workflow_runs"));
                lastRun = runs.size() > 0 ? Json.obj(runs.get(0)) : null;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                runBusy = false;
                runDone = true;
                runErr = "取最新运行失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    /** v6.12.5：读订阅状态（200 有订阅对象 / 404 未订阅） */
    private void loadWatch() {
        watchBusy = true;
        GhApi.subscription(full, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                watchBusy = false;
                if (r.ok()) { watched = true; watchKnown = true; host.rebuild(); }
                else if (r.code == 404) { watched = false; watchKnown = true; host.rebuild(); }
                else {
                    watchKnown = false;      // 未授权/限流：保持未知，不谎报
                    if (r.code != 0) host.toast("读订阅状态失败：" + GhApi.errText(r.code, r.msg()));
                }
            }
        });
    }

    /** v6.12.5：切换订阅 */
    private void toggleWatch() {
        if (watchBusy) { host.toast("上一请求还在跑"); return; }
        if (!watchKnown) { loadWatch(); host.toast("先读一下当前订阅状态"); return; }
        final boolean want = !watched;
        watchBusy = true;
        GhApi.setWatch(full, want, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                watchBusy = false;
                if (r.ok()) {
                    watched = want;
                    host.toast(want ? "已订阅这个仓库的动态" : "已取消订阅");
                } else {
                    host.toast((want ? "订阅失败：" : "取消失败：") + GhApi.errText(r.code, r.msg()));
                }
                host.rebuild();
            }
        });
    }

    /** v6.12.5：复刻（POST /repos/{full}/forks → 直接进自己的复刻仓） */
    private void doFork() {
        if (forkBusy) { host.toast("上一请求还在跑"); return; }
        forkBusy = true;
        host.rebuild();
        GhApi.forkRepo(full, "", new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                forkBusy = false;
                String newFull = Json.str(item, "full_name");
                host.toast("已复刻为 " + (newFull.length() > 0 ? newFull : "你的账号下同名仓库"));
                if (newFull.length() > 0) host.open(new RepoPage(host, newFull), false);
                else host.rebuild();
            }

            public void fail(int code, String msg) {
                forkBusy = false;
                host.toast("复刻失败：" + GhApi.errText(code, msg));
                host.rebuild();
            }
        });
    }

    /** v6.12.0：读星标状态（204 已星标 / 404 未星标） */
    private void loadStar() {
        starBusy = true;
        GhApi.starOf(full, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                starBusy = false;
                if (r.code == 204) { starred = true; starKnown = true; host.rebuild(); }
                else if (r.code == 404) { starred = false; starKnown = true; host.rebuild(); }
                else {
                    // 未授权/限流等：保持未知，不谎报状态
                    starKnown = false;
                    if (r.code != 0) host.toast("读星标状态失败：" + GhApi.errText(r.code, r.msg()));
                }
            }
        });
    }

    /** v6.12.0：切换星标 */
    private void toggleStar(final RowItem it) {
        if (starBusy) { host.toast("上一请求还在跑"); return; }
        if (!starKnown) { loadStar(); host.toast("先读一下当前星标状态"); return; }
        final boolean want = !starred;
        starBusy = true;
        it.right = "处理中…";
        it.invalidate();
        GhApi.star(full, want, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                starBusy = false;
                if (r.ok()) {
                    starred = want;
                    host.toast(want ? "已加进星标列表" : "已取消星标");
                    host.rebuild();
                } else {
                    host.toast((want ? "星标失败：" : "取消失败：") + GhApi.errText(r.code, r.msg()));
                    host.rebuild();
                }
            }
        });
    }

    private RowItem go(String icon, String title, String sub, final String hash) {
        RowItem r = new RowItem(host);
        r.set("", title, sub);
        r.setIcon(icon);
        r.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.openHash(hash); }
        };
        return r;
    }

    private void load() {
        GhApi.repo(full, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                data = item;
                if (!fromCache) host.rebuild();
            }

            public void fail(int code, String msg) {
                host.toast(code == 404 ? "仓库不存在或无权访问" : "加载失败：" + msg);
            }
        });
    }

    public void onShown() {
        host.refreshChrome();
    }
}
