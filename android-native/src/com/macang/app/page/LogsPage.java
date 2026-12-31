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
import java.util.Map;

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
    // v6.12.14：视图档（false=逐条，true=按码聚合）
    private boolean aggMode = false;
    // v6.12.15：码型二级过滤（0 全部 / 4 只看 4xx / 5 只看 5xx / 9 只看网络异常）
    private int codeBand = 0;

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

        if (!lines.isEmpty()) {
            LinearLayout modeRow2 = new LinearLayout(c);
            modeRow2.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
            mlp.topMargin = Ui.dpi(c, 8);
            final String[] mn = {"逐条", "按码聚合"};
            for (int i = 0; i < 2; i++) {
                final boolean want = i == 1;
                TextView b = Ui.button(c, th, aggMode == want ? mn[i] + " ✓" : mn[i]);
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { aggMode = want; host.rebuild(); }
                });
                LinearLayout.LayoutParams lp4 = new LinearLayout.LayoutParams(0, -2, 1f);
                if (i > 0) lp4.leftMargin = Ui.dpi(c, 6);
                modeRow2.addView(b, lp4);
            }
            col.addView(modeRow2, mlp);
        }

        if (!aggMode && !lines.isEmpty()) {
            LinearLayout band = new LinearLayout(c);
            band.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(-1, -2);
            blp2.topMargin = Ui.dpi(c, 8);
            final String[] bn = {"全部", "只看 4xx", "只看 5xx", "只看网络"};
            final int[] bv = {0, 4, 5, 9};
            for (int i = 0; i < bn.length; i++) {
                final int fi = i;
                TextView b = Ui.button(c, th, codeBand == bv[i] ? bn[i] + " ✓" : bn[i]);
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { codeBand = bv[fi]; host.rebuild(); }
                });
                LinearLayout.LayoutParams lp5 = new LinearLayout.LayoutParams(0, -2, 1f);
                if (i > 0) lp5.leftMargin = Ui.dpi(c, 6);
                band.addView(b, lp5);
            }
            col.addView(band, blp2);
        }

        if (aggMode && !lines.isEmpty()) {
            List<String[]> ents = ApiLog.entries();
            Map<Integer, Integer> byCode = new java.util.TreeMap<Integer, Integer>();
            int net = 0;
            for (String[] e : ents) {
                int code = 0;
                try { code = Integer.parseInt(e[2]); } catch (Throwable ignored) { code = 0; }
                if (code == 0) net++;
                else byCode.put(Integer.valueOf(code), Integer.valueOf(
                        (byCode.get(Integer.valueOf(code)) == null ? 0 : byCode.get(Integer.valueOf(code)).intValue()) + 1));
            }
            GroupCard ag = new GroupCard(c);
            ag.title("按返回码", byCode.size() + (net > 0 ? 1 : 0), false, true);
            ag.head.setVisibility(View.GONE);
            for (Map.Entry<Integer, Integer> e : byCode.entrySet()) {
                int code = e.getKey().intValue();
                RowItem r = new RowItem(c);
                r.set("", code + " · " + codeText(code), e.getValue() + " 条 · " + codeHint(code));
                r.setIcon(code >= 500 || code == 401 || code == 403 ? "bolt" : "info");
                r.iconColor = (code >= 500 || code == 401 || code == 403) ? th.danger() : 0;
                r.right = e.getValue() + "";
                r.subLines(2);
                r.arrow = false;
                ag.add(r);
            }
            if (net > 0) {
                RowItem r = new RowItem(c);
                r.set("", "网络异常（无返回码）", net + " 条 · 多半是断网 / DNS / 超时，重试一次常能好");
                r.setIcon("globe");
                r.iconColor = th.danger();
                r.right = net + "";
                r.subLines(2);
                r.arrow = false;
                r.divider = false;
                ag.add(r);
            }
            col.addView(ag, new LinearLayout.LayoutParams(-1, -2));
        }

        // v6.12.18：最慢 5 条（成功也记，用来判断「卡」是网络还是接口本身慢）
        java.util.List<String> slow = com.macang.app.core.Http.slowest();
        GroupCard sg = new GroupCard(c);
        sg.title("", -1, false, false);
        sg.head.setVisibility(View.GONE);
        RowItem st = new RowItem(c);
        st.set("", "最慢 5 次请求", slow.isEmpty() ? "还没记到，发几次请求再看"
                : "按耗时降序；成功失败的都算，用来分清是网慢还是接口慢");
        st.setIcon("trend");
        st.arrow = false;
        st.subLines(2);
        sg.add(st);
        for (int i = 0; i < slow.size(); i++) {
            RowItem sr = new RowItem(c);
            sr.set("", slow.get(i), "第 " + (i + 1) + " 慢");
            sr.setIcon("bolt");
            sr.arrow = false;
            sr.subLines(1);
            sr.divider = i != slow.size() - 1;
            sg.add(sr);
        }
        col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
        col.addView(sg, new LinearLayout.LayoutParams(-1, -2));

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

        RowItem ex = new RowItem(c);      // v6.12.16：导出成 txt 走分享面板
        ex.set("", "导出成文件并分享", "生成 txt（只含方法/地址/状态码/原因，不含令牌与正文）");
        ex.setIcon("upload");
        ex.right = "导出";
        ex.subLines(2);
        ex.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { exportShare(); }
        };
        act.add(ex);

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

        if (!lines.isEmpty() && !aggMode) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard g = new GroupCard(c);
            g.head.setVisibility(View.GONE);
            List<String[]> ents = ApiLog.entries();
            java.util.List<Integer> keep = new java.util.ArrayList<Integer>();
            for (int i = 0; i < lines.size(); i++) {
                if (codeBand == 0) { keep.add(Integer.valueOf(i)); continue; }
                int code = 0;
                if (i < ents.size()) {
                    try { code = Integer.parseInt(ents.get(i)[2]); } catch (Throwable ignored) { code = 0; }
                }
                if (codeBand == 4 && code >= 400 && code < 500) keep.add(Integer.valueOf(i));
                else if (codeBand == 5 && code >= 500) keep.add(Integer.valueOf(i));
                else if (codeBand == 9 && code == 0) keep.add(Integer.valueOf(i));
            }
            g.title(codeBand == 0 ? "记录"
                            : (codeBand == 4 ? "4xx 记录" : (codeBand == 5 ? "5xx 记录" : "网络异常记录")),
                    keep.size(), false, true);
            if (keep.isEmpty()) {
                RowItem none = new RowItem(c);
                none.set("", "这个档位下没有记录", "切回「全部」看完整日志，或换一个码型档");
                none.setIcon("info");
                none.arrow = false;
                none.divider = false;
                g.add(none);
            }
            for (int k = 0; k < keep.size(); k++) {
                final int idx = keep.get(k).intValue();
                String l = lines.get(idx);
                String[] e = idx < ents.size() ? ents.get(idx) : null;
                RowItem r = new RowItem(c);
                boolean canReplay = e != null && "GET".equalsIgnoreCase(e[0]) && e[1] != null && e[1].startsWith("http");
                r.set("", l, canReplay ? "点这一行重试这个 GET 请求" : "非 GET 或地址缺失，不能就地重放（只给复制）");
                r.setIcon("info");
                r.subLines(1);
                r.right = canReplay ? (replaying ? "…" : "重试") : "";
                r.arrow = false;
                r.divider = k < keep.size() - 1;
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

    /** 码的一句话含义（只覆盖 GitHub 上真会遇到的这几种） */
    private static String codeText(int code) {
        if (code == 401) return "令牌无效或过期";
        if (code == 403) return "权限不足或已限流";
        if (code == 404) return "对象不存在或无权看";
        if (code == 409) return "仓库为空（无提交）";
        if (code == 422) return "参数不合法";
        if (code == 429) return "请求过多";
        if (code >= 500) return "服务端故障";
        return "其它";
    }

    private static String codeHint(int code) {
        if (code == 401) return "重新登录换令牌，别继续重试";
        if (code == 403) return "看是不是额度用完了；别连点重试";
        if (code == 404) return "确认名字/编号，或这条资源已被删";
        if (code == 409) return "仓库还没有任何提交，属正常";
        if (code == 422) return "多为字段缺省或格式不对，改参数再试";
        if (code >= 500) return "GitHub 侧问题，等一会儿再试";
        return "按原因一列看具体是哪条";
    }

    /** v6.12.16：把日志落成 .txt 走系统分享面板（微信 / 邮件 / 文件管理器都能接） */
    private void exportShare() {
        try {
            java.io.File dir = new java.io.File(host.getCacheDir(), "share");
            if (!dir.exists()) dir.mkdirs();
            com.macang.app.ShareProvider.shareDir = dir;
            String ver = com.macang.app.core.Store.get(host).s("mc-ver-label", "");
            if (ver.length() == 0) ver = "v" + com.macang.app.core.Store.get(host).s("versionName", "");
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.CHINA);
            final String name = "macang-log-" + f.format(new java.util.Date()) + ".txt";
            java.io.File out = new java.io.File(dir, name);
            StringBuilder b = new StringBuilder();
            b.append("# 码仓接口日志\n");
            b.append("# 条数 ").append(ApiLog.count()).append("　导出时间 ").append(f.format(new java.util.Date())).append("\n");
            b.append("# 令牌与响应正文不在此文件内，只留方法/地址/状态码/原因\n\n");
            java.util.List<String> slow2 = com.macang.app.core.Http.slowest();
            if (!slow2.isEmpty()) {
                b.append("# 最慢 5 次请求（成功失败都算，按耗时降序）\n");
                for (int i = 0; i < slow2.size(); i++) b.append("#   ").append(i + 1).append(". ").append(slow2.get(i)).append("\n");
                b.append("\n");
            }
            b.append(ApiLog.text()).append("\n");
            java.io.FileOutputStream fo = new java.io.FileOutputStream(out);
            try {
                fo.write(b.toString().getBytes("UTF-8"));
                fo.flush();
            } finally {
                fo.close();
            }
            final String path2 = out.getAbsolutePath();
            final long size = out.length();
            note = "已导出 " + name + "（" + size + " B）";
            host.runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_SEND);
                        i.setType("text/plain");
                        i.putExtra(android.content.Intent.EXTRA_STREAM,
                                com.macang.app.ShareProvider.uriFor(name));
                        i.putExtra(android.content.Intent.EXTRA_SUBJECT, "码仓接口日志");
                        i.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        host.startActivity(android.content.Intent.createChooser(i, "导出日志到"));
                    } catch (Throwable e) {
                        host.toast("没有可用的分享应用，文件已存：" + path2);
                    }
                }
            });
        } catch (Throwable e) {
            note = "导出失败：" + e;
            host.toast(note);
        }
        host.rebuild();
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
