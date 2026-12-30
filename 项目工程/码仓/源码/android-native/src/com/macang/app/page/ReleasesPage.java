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
        if ("refresh".equals(key)) load();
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
                if (i == 0) badge = "最新";
                if (curVer.length() > 0 && tag.replaceAll("^v", "").startsWith(curVer)) badge = badge.length() > 0 ? "最新 · 正在用" : "正在用";
                hd.set("", (name != null && name.length() > 0 ? name : tag), shortTime(at) + "　·　" + assets.size() + " 个附件　·　共 " + kb(total));
                hd.right = badge;
                hd.arrow = false;
                hd.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { host.openWeb("#/ghx/" + full + "/releases"); }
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
                    ar.right = apk ? "复制直链" : "复制";
                    ar.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            copy(url);
                            host.toast("已复制：" + nm);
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
            return "清单 " + tag + " 与当前安装一致 · 附件可复制直链";
        }
        return "最新发布 " + tag + "（当前安装 " + (cur.length() > 0 ? "v" + cur : "未知") + "）";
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
