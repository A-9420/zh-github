package com.macang.app.page;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Http;
import com.macang.app.core.Json;
import com.macang.app.core.Updater;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 更新清单详情（原生，v6.12.0）。
 * 以前「检查更新」只有一句「已是最新 / 发现新版」，看不到线上清单到底写了什么。
 * 这一页把 version.json 全字段摊开：版本、code、包名、字节数、SHA-256、更新说明、Release 链接，
 * 并当场比对「本机装的包」与「线上清单」是不是同一份（同 code 且同 sha 才算同一份）。
 */
public class UpdateInfoPage extends Page {

    private Map<String, Object> m;
    private String raw = "";
    private boolean busy = false;
    private String err = "";
    private String localSha = "";

    public UpdateInfoPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "更新清单"; }

    public String subtitle() { return "version.json 全字段"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); m = null; raw = ""; load(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        String ver = Json.str(m, "version");
        int code = Json.i(m, "code", 0);
        String name = Json.str(m, "apk_name");
        long size = Json.l(m, "size", 0);
        String sha = Json.str(m, "sha256");
        String rel = Json.str(m, "release");
        String date = Json.str(m, "date");

        TextView head = Ui.label(c, th, busy && m == null ? "正在拉线上清单…"
                : (err.length() > 0 ? err : (ver.length() > 0
                ? "线上 v" + ver + "（code " + code + "）" : "没有取到清单")));
        head.setTextColor(err.length() > 0 ? th.danger() : th.text());
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        if (m != null) {
            GroupCard g = new GroupCard(c);
            g.title("清单字段", -1, false, false);
            g.head.setVisibility(View.GONE);
            g.add(row("tag", "版本", "v" + ver + "（code " + code + "）" + (date.length() > 0 ? "　·　" + date : "")));
            g.add(row("zip", "安装包", (name.length() > 0 ? name : "（未写 apk_name）")
                    + (size > 0 ? "　·　" + size + " B" : "")));
            g.add(row("key", "SHA-256", sha.length() > 0 ? sha : "（清单未写指纹）"));
            g.add(row("download", "下载地址", Json.str(m, "apk")));
            if (Json.str(m, "pc_name").length() > 0)
                g.add(row("server", "电脑版", Json.str(m, "pc_name") + "　·　" + Json.l(m, "pc_size", 0) + " B"));
            col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));

            // 与本机对比
            col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
            col.addView(GroupCard.section(c, "本机对比"), new LinearLayout.LayoutParams(-1, -2));
            GroupCard cmp = new GroupCard(c);
            cmp.title("", -1, false, false);
            cmp.head.setVisibility(View.GONE);
            int myCode = Updater.verCode(host);
            String myVer = Updater.verName(host);
            boolean sameCode = myCode == code;
            String verdict;
            if (code > myCode) verdict = "线上更新（本机 " + myVer + " / " + myCode + "，可升级）";
            else if (sameCode) verdict = "已是同一版（" + myVer + " / " + myCode + "）";
            else verdict = "本机比线上还新（本机 " + myVer + " / " + myCode + "）";
            cmp.add(row("check", "版本对比", verdict));
            String shaVerdict;
            if (localSha.length() == 0) shaVerdict = "本机包没算出指纹（点下面「重算本机指纹」）";
            else if (sha.length() == 0) shaVerdict = "清单没写指纹，无法比对";
            else if (sha.toLowerCase().equals(localSha.toLowerCase())) shaVerdict = "一致 · 就是同一份包";
            else shaVerdict = "不一致（本机 " + localSha.substring(0, 16) + "… / 清单 " + sha.substring(0, 16) + "…）";
            cmp.add(row("key", "安装包指纹", shaVerdict));
            col.addView(cmp, new LinearLayout.LayoutParams(-1, -2));

            // 更新说明
            List<Object> notes = Json.arr(m.get("notes"));
            String note = Json.str(m, "note");
            if (note.length() > 0 || notes.size() > 0) {
                col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
                col.addView(GroupCard.section(c, "更新说明"), new LinearLayout.LayoutParams(-1, -2));
                GroupCard ng = new GroupCard(c);
                ng.title("", -1, false, false);
                ng.head.setVisibility(View.GONE);
                if (note.length() > 0) {
                    RowItem r = new RowItem(c);
                    r.set("", "本版概要", note);
                    r.subLines(4);
                    r.setIcon("info");
                    r.arrow = false;
                    ng.add(r);
                }
                for (Object o : notes) {
                    String s = String.valueOf(o);
                    if (s.length() == 0) continue;
                    RowItem r = new RowItem(c);
                    r.set("", "·", s);
                    r.subLines(3);
                    r.setIcon("check");
                    r.arrow = false;
                    ng.add(r);
                }
                col.addView(ng, new LinearLayout.LayoutParams(-1, -2));
            }

            // 动作
            col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
            GroupCard acts = new GroupCard(c);
            acts.title("", -1, false, false);
            acts.head.setVisibility(View.GONE);
            RowItem cp = new RowItem(c);
            cp.set("", "复制清单 JSON", "整份 version.json 原文进剪贴板");
            cp.setIcon("link");
            cp.right = "复制";
            cp.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { copy(raw); }
            };
            acts.add(cp);

            RowItem resha = new RowItem(c);
            resha.set("", "重算本机指纹", "按当前安装包现算 SHA-256 再比对");
            resha.setIcon("refresh");
            resha.right = "重算";
            resha.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { calcLocal(); host.rebuild(); }
            };
            acts.add(resha);

            if (rel.length() > 0) {
                final String relUrl = rel;
                RowItem open = new RowItem(c);
                open.set("", "打开 Release 页面", relUrl);
                open.setIcon("globe");
                open.right = "打开";
                open.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { host.openExternal(relUrl); }   // v6.12.31：外链交系统浏览器
                };
                acts.add(open);
            }
            col.addView(acts, new LinearLayout.LayoutParams(-1, -2));
        }

        if (m == null && !busy && err.length() == 0 && autoLoad("b1")) load();
        return sv;
    }

    private RowItem row(String icon, String title, String sub) {
        RowItem r = new RowItem(host);
        r.set("", title, sub);
        r.setIcon(icon);
        r.arrow = false;
        r.subLines(2);
        return r;
    }

    private void copy(String s) {
        try {
            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("version.json", s));
            host.toast("清单已复制（" + s.length() + " 字）");
        } catch (Throwable e) {
            host.toast("复制失败：" + e);
        }
    }

    private void calcLocal() {
        try {
            String dir = host.getPackageManager().getApplicationInfo(host.getPackageName(), 0).sourceDir;
            java.io.File f = new java.io.File(dir);
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            in.close();
            StringBuilder b = new StringBuilder();
            for (byte x : md.digest()) b.append(String.format("%02x", x));
            localSha = b.toString();
        } catch (Throwable e) {
            localSha = "";
            host.toast("算指纹失败：" + e);
        }
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        Http.get(Updater.VER_URL, null, 20000, new Http.Cb() {
            public void done(Http.Resp r) {
                busy = false;
                if (!r.ok()) {
                    err = "拉清单失败：" + GhApi.errText(r.code, r.msg());
                    host.rebuild();
                    return;
                }
                raw = r.body;
                m = Json.obj(Json.parse(r.body));
                if (localSha.length() == 0) calcLocal();
                host.rebuild();
            }
        });
    }
}
