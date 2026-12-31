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

import java.util.Map;

/**
 * 通知线程详情（原生，v6.12.6）。
 *
 * 定位到的缺陷：v6.12.0 的 NotifyPage 把「点一行」和「标已读」绑成同一个动作 ——
 * 想先看清是哪条问题被 @ 了，行已经被划掉了，而且通知本身没有落点（要看得回网页版）。
 * 本页把两件事拆开：先看（标题 / 类型 / 仓库 / 原因 / 更新时刻），再决定标已读或进实体页。
 */
public class NotifyDetailPage extends Page {

    private final String id;
    private Map<String, Object> data;
    private boolean busy = false, readBusy = false;
    private String err = "";
    private boolean readDone = false;

    public NotifyDetailPage(NativeActivity h, String id) {
        super(h);
        this.id = id == null ? "" : id;
    }

    public String title() { return "通知详情"; }

    public String subtitle() { return id.length() > 10 ? id.substring(0, 10) : id; }

    public String path() { return "#/ghx/notifications/" + id; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { data = null; err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (data == null) {
            if (!busy) load();
            TextView tip = Ui.label(c, th, err.length() > 0 ? err : "正在取通知…");
            tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
            col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
            return sv;
        }

        Map<String, Object> sub = Json.obj(data.get("subject"));
        Map<String, Object> rep = Json.obj(data.get("repository"));
        String full = Json.str(rep, "full_name");
        String title = Json.str(sub, "title");
        String type = Json.str(sub, "type");
        String reason = reasonOf(Json.str(data, "reason"));
        String updated = Json.str(data, "updated_at");
        String lastRead = Json.str(data, "last_read_at");
        int num = parseNum(Json.str(sub, "url"));

        GroupCard info = new GroupCard(c);
        info.title("", -1, false, false);
        info.head.setVisibility(View.GONE);
        RowItem t = new RowItem(c);
        t.set("", title.length() > 0 ? title : "（无标题通知）",
                full + (type.length() > 0 ? "　·　" + typeCn(type) : "") + (num > 0 ? "　·　#" + num : ""));
        t.setIcon(iconOf(type));
        t.arrow = false;
        t.subLines(2);
        info.add(t);

        RowItem r = new RowItem(c);
        r.set("", "为什么通知你", reason);
        r.setIcon("bell");
        r.arrow = false;
        info.add(r);

        RowItem tm = new RowItem(c);
        tm.set("", "时间", (updated.length() >= 16 ? updated.substring(0, 16).replace('T', ' ') : "")
                + (lastRead.length() >= 10 ? "　·　上次读 " + lastRead.substring(0, 10) : ""));
        tm.setIcon("info");
        tm.arrow = false;
        tm.divider = false;
        info.add(tm);
        col.addView(info, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "动作"), new LinearLayout.LayoutParams(-1, -2));
        GroupCard ops = new GroupCard(c);
        ops.title("", -1, false, false);
        ops.head.setVisibility(View.GONE);

        // 进实体页：按 subject.url 的形状分流到已有原生页，不硬跳网页版
        String kindPath = entityPath(Json.str(sub, "url"), full, num, Json.str(sub, "latest_comment_url"));
        if (kindPath.length() > 0) {
            RowItem open = new RowItem(c);
            open.set("", "打开这条" + typeCn(type), "原生页面，评论与正文都能看");
            open.setIcon(iconOf(type));
            open.right = "进入";
            final String hp = kindPath;
            open.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.openWeb(hp); }
            };
            // 内部已经是原生 hash，走的仍是同一个单点路由，不会被甩回网页版
            ops.add(open);
        }

        RowItem read = new RowItem(c);
        read.set("", readDone ? "已标为已读" : (readBusy ? "正在标记…" : "标为已读"),
                readDone ? "这条通知已从列表里消失" : "处理完再标，别把线索提前清掉");
        read.setIcon("check");
        read.right = readDone ? "已读" : "";
        read.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { markRead(); }
        };
        ops.add(read);

        RowItem copy = new RowItem(c);
        copy.set("", "复制通知链接", "分享给别人或留档");
        copy.setIcon("link");
        copy.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                String u = Json.str(sub, "url");
                copyText(u.length() > 0 ? u : full);
                host.toast("已复制");
            }
        };
        ops.add(copy);
        col.addView(ops, new LinearLayout.LayoutParams(-1, -2));

        return sv;
    }

    /** subject.url 的形状决定去哪个原生页：#/ghx/repo/{o}/{n}/issue|pull/{no} */
    private static String entityPath(String subUrl, String full, int num, String lastCmt) {
        if (full.length() == 0 || num <= 0) return "";
        String u = subUrl.toLowerCase();
        if (u.indexOf("/pulls/") >= 0) return "#/ghx/repo/" + full + "/pull/" + num;
        if (u.indexOf("/issues/") >= 0) return "#/ghx/repo/" + full + "/issue/" + num;
        if (u.indexOf("/commits/") >= 0) {
            int i = subUrl.lastIndexOf('/');
            String sha = i >= 0 ? subUrl.substring(i + 1) : "";
            if (sha.length() >= 7) return "#/ghx/repo/" + full + "/commit/" + sha;
        }
        if (u.indexOf("/releases/") >= 0) return "#/ghx/repo/" + full + "/releases";
        return "";
    }

    private static int parseNum(String url) {
        if (url == null || url.length() == 0) return 0;
        int i = url.lastIndexOf('/');
        if (i < 0 || i + 1 >= url.length()) return 0;
        try { return Integer.parseInt(url.substring(i + 1)); } catch (Throwable e) { return 0; }
    }

    private static String typeCn(String t) {
        if ("Issue".equals(t)) return "问题";
        if ("PullRequest".equals(t)) return "合并请求";
        if ("Release".equals(t)) return "发布";
        if ("Commit".equals(t)) return "提交";
        if ("Discussion".equals(t)) return "讨论";
        return t == null ? "" : t;
    }

    private static String iconOf(String t) {
        if ("PullRequest".equals(t)) return "pull";
        if ("Issue".equals(t)) return "issue";
        if ("Release".equals(t)) return "tag";
        if ("Commit".equals(t)) return "commit";
        return "bell";
    }

    private static String reasonOf(String k) {
        if ("mention".equals(k)) return "有人 @ 你";
        if ("review_requested".equals(k)) return "请你 review";
        if ("assign".equals(k)) return "指派给你";
        if ("comment".equals(k)) return "有新评论";
        if ("subscribed".equals(k)) return "你关注的仓库有动静";
        if ("state_change".equals(k)) return "状态变了";
        if ("ci_activity".equals(k)) return "CI 有结果";
        if ("team_mention".equals(k)) return "你的团队被 @ 了";
        return k == null || k.length() == 0 ? "（无说明）" : k;
    }

    private void copyText(String s) {
        try {
            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("macang", s));
        } catch (Throwable e) { host.toast("复制失败"); }
    }

    private void markRead() {
        if (readBusy || readDone) return;
        readBusy = true;
        GhApi.markThreadRead(id, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                readBusy = false;
                if (r.ok()) { readDone = true; host.toast("已标为已读"); }
                else host.toast("标记失败：" + GhApi.errText(r.code, r.msg()));
                host.rebuild();
            }
        });
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.thread(id, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                busy = false;
                data = item;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取通知失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
