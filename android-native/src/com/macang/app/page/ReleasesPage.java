package com.macang.app.page;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.core.Store;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.List;
import java.util.Map;

/**
 * 发布页（原生）：Release 列表 + 附件。
 * 每条显示版本 / 时间 / 附件数 / 总大小；附件行右侧「复制直链」。
 * 「最新」「正在用」角标用右侧文本表示，不额外造图形。
 */
public class ReleasesPage extends Page {

    private final String full;
    private List<Map<String, Object>> list;
    private boolean loading = false;

    public ReleasesPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "发布"; }

    public String subtitle() { return full; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { store.clearCache(); load(); }   // v6.5.0：刷新先清本地快照
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 8), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        RowItem up = new RowItem(c);
        up.set("", "上传安装包到发布", "原生表单：tag / 标题 / 说明 + 选文件，建 Release 并上传");
        up.setIcon("upload");
        up.danger = false;
        up.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new NewReleasePage(host, full), false); }
        };
        GroupCard upCard = new GroupCard(c);
        upCard.title("", -1, false, false);
        upCard.head.setVisibility(View.GONE);
        upCard.add(up);
        col.addView(upCard, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));

        RowItem st = new RowItem(c);
        st.set("", statusText(), "");
        st.arrow = false;
        st.divider = true;
        GroupCard stCard = new GroupCard(c);
        stCard.title("", -1, false, false);
        stCard.head.setVisibility(View.GONE);
        stCard.add(st);
        col.addView(stCard, new LinearLayout.LayoutParams(-1, -2));

        if (list != null) {
            String curVer = appVer();
            for (int i = 0; i < list.size(); i++) {
                Map<String, Object> rel = list.get(i);
                col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
                GroupCard card = new GroupCard(c);
                String tag = Json.str(rel, "tag_name");
                String name = Json.str(rel, "name");
                String at = Json.str(rel, "published_at");
                List<Object> assets = Json.arr(rel.get("assets"));
                long total = 0;
                for (Object a : assets) total += Json.l(a, "size", 0);

                card.title(tag, -1, false, false);
                card.head.setVisibility(View.GONE);

                RowItem hd = new RowItem(c);
                String badge = "";
                String tagVer = tag.replaceAll("^v", "");
                boolean same = curVer.length() > 0 && tagVer.equals(curVer);
                boolean newer = curVer.length() > 0 && cmpVer(tagVer, curVer) > 0;
                if (same) badge = i == 0 ? "最新 · 正在用" : "正在用";
                else if (i == 0) badge = newer ? "最新 · 可升级" : "最新";
                else if (newer) badge = "比本机新";
                hd.set("", (name != null && name.length() > 0 ? name : tag), shortTime(at) + "　·　" + assets.size() + " 个附件　·　共 " + kb(total));
                hd.right = badge;
                hd.arrow = false;
                final String body = Json.str(rel, "body");
                final String tagF = tag;
                hd.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { showNotes(tagF, body); }
                };
                hd.setIcon("tag");
                card.add(hd);

                for (Object a : assets) {
                    final String nm = Json.str(a, "name");
                    final String url = Json.str(a, "browser_download_url");
                    RowItem ar = new RowItem(c);
                    boolean apk = nm.toLowerCase().endsWith(".apk");
                    ar.set("", nm, kb(Json.l(a, "size", 0)));
                    ar.setIcon(apk ? "box" : "zip");
                    ar.right = apk ? "安装" : "复制";
                    final long size = Json.l(a, "size", 0);
                    ar.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            if (!apk) {
                                copy(url);
                                host.toast("已复制：" + nm);
                                return;
                            }
                            apkMenu(nm, url, size, it);
                        }
                    };
                    card.add(ar);
                }
                col.addView(card, new LinearLayout.LayoutParams(-1, -2));
            }
        }
        if (list == null && !loading) load();
        return sv;
    }

    private String statusText() {
        if (list == null) return "加载中…";
        if (list.isEmpty()) return "该仓库还没有发布版本";
        String tag = Json.str(list.get(0), "tag_name");
        String cur = appVer();
        if (cur.length() > 0 && tag.replaceAll("^v", "").startsWith(cur)) {
            return "清单 " + tag + " 与当前安装一致 · APK 可直接装";
        }
        String tagVer = tag.replaceAll("^v", "");
        String tail = cur.length() > 0 && cmpVer(tagVer, cur) > 0 ? " · 建议升级" : "";
        return "最新发布 " + tag + "（当前安装 " + (cur.length() > 0 ? "v" + cur : "未知") + "）" + tail + " · APK 可直接装";
    }

    /** 语义化版本比较：a>b 返回 1，相等 0，小于 -1；非数字段按 0 处理 */
    static int cmpVer(String a, String b) {
        String[] x = (a == null ? "" : a).split("[^0-9]+");
        String[] y = (b == null ? "" : b).split("[^0-9]+");
        int n = Math.max(x.length, y.length);
        for (int i = 0; i < n; i++) {
            int xi = 0, yi = 0;
            try { xi = i < x.length && x[i].length() > 0 ? Integer.parseInt(x[i]) : 0; } catch (Throwable ignored) { }
            try { yi = i < y.length && y[i].length() > 0 ? Integer.parseInt(y[i]) : 0; } catch (Throwable ignored) { }
            if (xi != yi) return xi > yi ? 1 : -1;
        }
        return 0;
    }

    /** v6.5.0：点发布卡片先看更新说明，不必跳浏览器 */
    private void showNotes(final String tag, final String body) {
        String text = body == null ? "" : body.trim();
        if (text.length() == 0) text = "这个版本没有填写更新说明。";
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(host);
        b.setTitle(tag + " 更新说明");
        b.setMessage(text);
        b.setNegativeButton("复制说明", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                copy(tag + "\n" + body);
                host.toast("更新说明已复制");
            }
        });
        b.setPositiveButton("知道了", null);
        b.show();
    }

    private String appVer() {
        try {
            return host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "";
        }
    }

    private static String kb(long b) {
        if (b <= 0) return "0 B";
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(java.util.Locale.US, "%.1f KB", b / 1024.0);
        return String.format(java.util.Locale.US, "%.2f MB", b / 1048576.0);
    }

    private static String shortTime(String iso) {
        if (iso == null || iso.length() < 16) return "";
        return iso.substring(0, 10);
    }

    /** v6.3.0：发布包不进浏览器，App 内直接下载并交系统安装器 */
    private void apkMenu(final String nm, final String url, long size, final RowItem row) {
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(host);
        b.setTitle(nm);
        b.setMessage("来自 Release 的官方附件 · " + kb(size)
                + "\n可复制直链，或直接在 App 内下载并打开安装器。");
        b.setNegativeButton("复制直链", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                copy(url);
                host.toast("已复制：" + nm);
            }
        });
        b.setPositiveButton("下载并安装", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                installAsset(nm, url, row);
            }
        });
        b.show();
    }

    private void installAsset(final String nm, final String url, final RowItem row) {
        row.right = "下载中…";
        row.invalidate();
        final java.io.File dir = com.macang.app.core.Updater.shareDir(host);
        if (!dir.exists()) dir.mkdirs();
        final java.io.File out = new java.io.File(dir, nm);
        com.macang.app.core.Http.download(url, null, out, 180000, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                if (!r.ok() || r.body == null || r.body.length() == 0) {
                    row.right = "下载失败";
                    row.invalidate();
                    host.toast("下载失败：" + (r.err.length() > 0 ? r.err : ("HTTP " + r.code)));
                    return;
                }
                java.io.File f = new java.io.File(r.body);
                row.right = "待安装";
                row.invalidate();
                host.toast("已下载 " + kb(f.length()) + "，正在打开安装器");
                try {
                    com.macang.app.core.Updater.install(host, f);
                } catch (Throwable e) {
                    host.toast("打开安装器失败：" + e + "（请在系统设置允许本应用安装未知应用）");
                }
            }
        });
    }

    private void copy(String s) {
        try {
            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("macang", s));
        } catch (Throwable ignored) {
        }
    }

    private void load() {
        loading = true;
        GhApi.releases(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> items, boolean fromCache) {
                list = items;
                loading = false;
                if (!fromCache) host.rebuild();
            }

            public void fail(int code, String msg) {
                loading = false;
                host.toast("发布列表加载失败：" + msg);
            }
        });
    }
}
