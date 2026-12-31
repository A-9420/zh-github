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
 * 单条提交详情（原生，v6.12.2）。
 *
 * 定位到的缺陷：v6.12.1 的 CommitsPage 点一条就 openWeb；而「这次提交改了什么」的正解不是看 diff 文本，
 * 而是先看统计：几个文件、+a/-d、谁提交的、什么时候。GitHub 的 /commits/{sha} 一次就带回 files[]，
 * 原生直接列出来，省掉整个 WebView 启动；真要逐行 diff 再交回网页版。
 */
public class CommitPage extends Page {

    private final String full;
    private final String sha;
    private Map<String, Object> commit;
    private boolean busy = false;
    private String err = "";
    // v6.12.10：文件行可展开「改动行号区间」（解析 patch 的 @@ 头，不渲染 diff）
    private final java.util.HashSet<String> openFiles = new java.util.HashSet<String>();

    public CommitPage(NativeActivity h, String full, String sha) {
        super(h);
        this.full = full;
        this.sha = sha;
    }

    public String title() { return sha.length() >= 7 ? "提交 " + sha.substring(0, 7) : "提交"; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/commit/" + sha; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); commit = null; err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (commit == null) {
            if (!busy && autoLoad("b1")) load();
            TextView tip = Ui.label(c, th, err.length() > 0 ? err : "正在取提交…");
            tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
            col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
            if (err.length() > 0) {
                TextView b = Ui.button(c, th, "再试一次");
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { commit = null; host.rebuild(); }
                });
                col.addView(b, new LinearLayout.LayoutParams(-1, Ui.dpi(c, 52)));
            }
            return sv;
        }

        Map<String, Object> cm = Json.obj(commit.get("commit"));
        Map<String, Object> au = Json.obj(cm.get("author"));
        Map<String, Object> gh = Json.obj(commit.get("author"));
        String msg = Json.str(cm, "message");
        int nl = msg.indexOf('\n');
        String first = nl >= 0 ? msg.substring(0, nl) : msg;
        String rest = nl >= 0 ? msg.substring(nl + 1).trim() : "";
        String who = Json.str(gh, "login");
        if (who.length() == 0) who = Json.str(au, "name");
        String date = Json.str(au, "date");
        List<Object> fl = Json.arr(commit.get("files"));
        Map<String, Object> stats = Json.obj(commit.get("stats"));
        int add = Json.i(stats, "additions", 0);
        int del = Json.i(stats, "deletions", 0);

        GroupCard head = new GroupCard(c);
        head.title("", -1, false, false);
        head.head.setVisibility(View.GONE);

        RowItem t1 = new RowItem(c);
        t1.set("", first.length() > 0 ? first : "（无提交信息）",
                (sha.length() >= 7 ? sha.substring(0, 7) : sha) + "　·　" + who
                        + (date.length() >= 10 ? "　·　" + date.substring(0, 10) : ""));
        t1.setIcon("commit");
        t1.arrow = false;
        t1.subLines(2);
        head.add(t1);

        RowItem t2 = new RowItem(c);
        t2.set("", "改动合计", "+" + add + "  -" + del + "　·　" + fl.size() + " 个文件");
        t2.setIcon("code");
        t2.arrow = false;
        t2.subLines(1);
        t2.divider = true;
        head.add(t2);
        // v6.12.19：复制完整 sha（行里只显示 7 位，要贴给别人得用全的）
        RowItem t3 = new RowItem(c);
        t3.set("", "复制完整 sha", sha.length() > 0 ? sha : "（这个页面没带 sha）");
        t3.setIcon("link");
        t3.right = "复制";
        t3.subLines(2);
        t3.divider = false;
        t3.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                if (sha.length() == 0) { host.toast("这个页面没带 sha"); return; }
                android.content.ClipboardManager cm =
                        (android.content.ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-sha", sha));
                host.toast("完整 sha 已复制");
            }
        };
        head.add(t3);
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        if (rest.length() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            LinearLayout box = new LinearLayout(c);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackground(Ui.round(th.card(), 12, th.line(), 0.8f, c));
            box.setPadding(Ui.dpi(c, 14), Ui.dpi(c, 12), Ui.dpi(c, 14), Ui.dpi(c, 14));
            TextView h = new TextView(c);
            h.setText("提交说明");
            h.setTextSize(th.fontSp() - 3);
            h.setTextColor(th.faint());
            box.addView(h, new LinearLayout.LayoutParams(-1, -2));
            TextView t = new TextView(c);
            t.setText(rest);
            t.setTextSize(th.fontSp());
            t.setTextColor(th.text());
            t.setLineSpacing(Ui.sp(c, 3), 1f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dpi(c, 6);
            box.addView(t, lp);
            col.addView(box, new LinearLayout.LayoutParams(-1, -2));
        }

        if (fl.size() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard fg = new GroupCard(c);
            fg.title("改了哪些文件", fl.size(), false, true);
            fg.head.setVisibility(View.GONE);
            for (Object o : fl) {
                final Map<String, Object> f = Json.obj(o);
                String name = Json.str(f, "filename");
                String st2 = Json.str(f, "status");
                String stText = "added".equals(st2) ? "新增" : ("removed".equals(st2) ? "删除"
                        : ("renamed".equals(st2) ? "改名" : "修改"));
                String patch = Json.str(f, "patch");
                int hunks = com.macang.app.core.Patch.count(patch);
                boolean open = openFiles.contains(name);
                RowItem r = new RowItem(c);
                r.set("", name, stText + "　+" + Json.i(f, "additions", 0) + "  -" + Json.i(f, "deletions", 0)
                        + (patch.length() == 0 ? "　·　二进制或过大，内容看网页版" : "　·　" + hunks + " 处改动"));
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
                if (open) {
                    // v6.12.16：看这个文件「在这次提交时」的完整内容（?ref=sha），不是默认分支最新版
                    RowItem openFile = new RowItem(c);
                    openFile.set("", "看 " + name + " 在这次提交时的内容",
                            "带 ref=" + (Json.str(commit, "sha").length() >= 7
                                    ? Json.str(commit, "sha").substring(0, 7) : "本提交") + " 取，能看到当时的样子");
                    openFile.setIcon("code");
                    openFile.right = "打开";
                    openFile.subLines(2);
                    openFile.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            String sha2 = Json.str(commit, "sha");
                            host.open(new FilePage(host, full, name, sha2), false);
                        }
                    };
                    fg.add(openFile);
                    // v6.12.17：复制该文件在这一提交下的下载直链（raw 带 ref）
                    RowItem linkRow = new RowItem(c);
                    linkRow.set("", "复制 " + name + " 在这个提交的下载直链",
                            "raw.githubusercontent.com/<repo>/<ref>/<path>，粘到浏览器就是当时那版");
                    linkRow.setIcon("link");
                    linkRow.right = "复制";
                    linkRow.subLines(2);
                    linkRow.divider = false;
                    linkRow.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            String sha3 = Json.str(commit, "sha");
                            String p3 = Json.str(f, "filename");
                            String u = "https://raw.githubusercontent.com/" + full + "/"
                                    + (sha3.length() > 0 ? sha3 : "HEAD") + "/" + p3;
                            android.content.ClipboardManager cm =
                                    (android.content.ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-raw", u));
                            host.toast("直链已复制");
                        }
                    };
                    fg.add(linkRow);
                    java.util.List<String> lines = com.macang.app.core.Patch.hunks(patch, 8);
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
                        hr.set("", "　还有 " + (hunks - 8) + " 处没列出", "完整 diff 在网页版");
                        hr.setIcon("globe");
                        hr.arrow = false;
                        hr.subLines(1);
                        hr.divider = false;
                        fg.add(hr);
                    }
                    // v6.12.12：展开块里给这个文件自己的提交历史（RowItem 自绘不判长按，所以做成正常行）
                    final String fnm = name;
                    RowItem hrow = new RowItem(c);
                    hrow.set("", "　这个文件的提交历史", name);
                    hrow.setIcon("commit");
                    hrow.right = "历史";
                    hrow.subLines(1);
                    hrow.divider = false;
                    hrow.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) { host.open(new CommitsPage(host, full, fnm), false); }
                    };
                    fg.add(hrow);
                }
            }
            col.addView(fg, new LinearLayout.LayoutParams(-1, -2));
        }

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard tail = new GroupCard(c);
        tail.title("", -1, false, false);
        tail.head.setVisibility(View.GONE);
        RowItem web = new RowItem(c);
        web.set("", "看逐行差异", "本机解析 unified patch，逐行着色，不联网取页面");
        web.setIcon("code");
        web.right = "逐行";
        web.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new CommitDiffPage(host, full, sha), false); }
        };
        tail.add(web);
        col.addView(tail, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.commit(full, sha, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                busy = false;
                commit = item;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取提交失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
