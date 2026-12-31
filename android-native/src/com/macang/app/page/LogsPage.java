package com.macang.app.page;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.ApiLog;
import com.macang.app.core.Http;
import com.macang.app.core.Store;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.List;

/**
 * 接口日志（原生，v6.12.2）。
 *
 * 定位到的缺陷：出错只有一行红字 + 一个 Toast，滑走就没了；用户报「用着用着卡住」时，
 * 谁也不知道是哪台接口、哪一码。这里把 Http 层记下的最近 120 条失败摊开来。
 * 只记路径不记 query（避开令牌泄漏），可整段复制给排查方，也可一键清空。
 */
public class LogsPage extends Page {

    private String note = "";
    // v6.12.13：重放状态（同一时刻只跑一条，避免连点把额度点没）
    private boolean replaying = false;

    public LogsPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "接口日志"; }

    public String subtitle() { return "最近 " + ApiLog.MAX + " 条失败记录"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { note = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        List<String> lines = ApiLog.lines();
        TextView tip = Ui.label(c, th, note.length() > 0 ? note
                : (lines.isEmpty() ? "还没有失败记录（成功请求不入日志）"
                : lines.size() + " 条 · 时间 / 方法 / 路径 / 码 / 原因"));
        tip.setTextColor(note.length() > 0 ? th.ok_() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
        GroupCard act = new GroupCard(c);
        act.title("", -1, false, false);
        act.head.setVisibility(View.GONE);

        RowItem cp = new RowItem(c);
        cp.set("", "复制全部", lines.size() + " 条 · 整段贴给排查方");
        cp.setIcon("zip");
        cp.arrow = false;
        cp.subLines(1);
        cp.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { copy(); }
        };
        act.add(cp);

        RowItem cl = new RowItem(c);
        cl.set("", "清空日志", "只清本地记录，不影响账号与缓存");
        cl.setIcon("broom");
        cl.arrow = false;
        cl.danger = true;
        cl.subLines(1);
        cl.divider = false;
        cl.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                ApiLog.clear();
                note = "已清空";
                host.rebuild();
            }
        };
        act.add(cl);
        col.addView(act, new LinearLayout.LayoutParams(-1, -2));

        if (!lines.isEmpty()) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard g = new GroupCard(c);
            g.title("记录", lines.size(), false, true);
            g.head.setVisibility(View.GONE);
            List<String[]> ents = ApiLog.entries();
            for (int i = 0; i < lines.size(); i++) {
                final int idx = i;
                String l = lines.get(i);
                String[] e = i < ents.size() ? ents.get(i) : null;
                RowItem r = new RowItem(c);
                boolean canReplay = e != null && "GET".equalsIgnoreCase(e[0]) && e[1] != null && e[1].startsWith("http");
                r.set("", l, canReplay ? "点这一行重试这个 GET 请求" : "非 GET 或地址缺失，不能就地重放（只给复制）");
                r.setIcon("info");
                r.subLines(1);
                r.right = canReplay ? (replaying ? "…" : "重试") : "";
                r.arrow = false;
                r.divider = i < lines.size() - 1;
                if (canReplay) {
                    r.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) { replay(idx); }
                    };
                }
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        TextView hint = Ui.label(c, th, "日志只存在本机，不上传；路径已去掉查询串，不含令牌。");
        col.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    /**
     * v6.12.13：就地把一条失败的 GET 重放一次。
     * 只重放 GET——重放 POST/PATCH/DELETE 会真的改线上数据（重复发评论、重复建 issue），不提供。
     */
    private void replay(int idx) {
        if (replaying) { host.toast("上一条还在跑"); return; }
        List<String[]> ents = ApiLog.entries();
        if (idx < 0 || idx >= ents.size()) { note = "这条记录已不在（可能被清空或挤出 120 条）"; host.rebuild(); return; }
        final String[] e = ents.get(idx);
        if (!"GET".equalsIgnoreCase(e[0]) || e[1] == null || !e[1].startsWith("http")) {
            note = "这条不能重放：" + e[0] + " 方法或地址缺失";
            host.rebuild();
            return;
        }
        replaying = true;
        final String url = e[1];
        note = "正在重试 " + ApiLog.shortPathPub(url) + " …";
        host.rebuild();
        Http.req("GET", url, Store.get(host).token(), null, "application/vnd.github+json", 20000,
                new Http.Cb() {
                    public void done(final Http.Resp r) {
                        host.runOnUiThread(new Runnable() {
                            public void run() {
                                replaying = false;
                                note = r.ok()
                                        ? ("重试成功：" + r.code + " · " + ApiLog.shortPathPub(url))
                                        : ("重试仍失败：" + (r.code == 0 ? "NET" : String.valueOf(r.code))
                                        + (r.msg() == null || r.msg().length() == 0 ? "" : " · " + r.msg()));
                                host.rebuild();
                            }
                        });
                    }
                });
    }

    private void copy() {
        try {
            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("macang-apilog", ApiLog.text()));
            note = "已复制 " + ApiLog.count() + " 条";
            host.toast("已复制接口日志");
        } catch (Throwable e) {
            note = "复制失败：" + e;
        }
        host.rebuild();
    }
}
