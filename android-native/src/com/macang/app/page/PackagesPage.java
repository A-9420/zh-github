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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 包管理（原生）。
 *
 * v6.12.24 修掉了「/user/packages 不带 package_type 被 GitHub 422 拒」。
 * v6.12.25 真机实测暴露第二层缺陷：修完 422 后页面**永远停在「正在取包列表…」**——
 *   build() 里「列表为空且没在忙且没报错」就自动 load，而这个账号确实一个包都没有，
 *   成功回调把 busy 放回 false 后 items 仍为空 → rebuild() 再进 build() → 又一次 load，
 *   于是六类请求一轮接一轮无限重拉（真机等 33 秒仍在转，同时白烧额度）。
 *   根因是把「还没取过」和「取过了是空的」当成同一状态。
 * 本版：加 loaded 标记，只在第一次进页自动取一次；空态给明确文案 + 「重新取一次」；
 * 按 package_type 分组显示；单个类型失败只在组里点名，不影响其它组的包。
 */
public class PackagesPage extends Page {

    private final LinkedHashMap<String, List<Map<String, Object>>> byType =
            new LinkedHashMap<String, List<Map<String, Object>>>();
    private final LinkedHashMap<String, String> typeErr = new LinkedHashMap<String, String>();
    private boolean busy = false;
    private boolean loaded = false;          // 取过一次（含「确实是空的」）就不再自动重拉
    private String err = "";
    private int page = 1;

    private static final String[][] TYPE_LABEL = {
            {"container", "容器镜像"}, {"npm", "npm"}, {"maven", "Maven"},
            {"nuget", "NuGet"}, {"rubygems", "RubyGems"}, {"docker", "Docker"},
    };

    public PackagesPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "包管理"; }

    public String subtitle() { return count() == 0 ? "" : count() + " 个包"; }

    public String path() { return "#/ghx/packages"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) reset();
    }

    private void reset() {
        byType.clear();
        typeErr.clear();
        err = "";
        page = 1;
        loaded = false;
        host.rebuild();
    }

    private int count() {
        int n = 0;
        for (List<Map<String, Object>> v : byType.values()) n += v.size();
        return n;
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (!loaded && !busy && err.length() == 0 && autoLoad("main")) load(false);

        int n = count();
        TextView tip = Ui.label(c, th, busy ? "正在取包列表…" : (err.length() > 0 ? err
                : (n == 0 ? "还没有包（这个账号下没有可见的包）" : n + " 个包")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (n > 0) {
            for (Map.Entry<String, List<Map<String, Object>>> e : byType.entrySet()) {
                String type = e.getKey();
                List<Map<String, Object>> list = e.getValue();
                if (list == null || list.isEmpty()) continue;
                col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
                GroupCard g = new GroupCard(c);
                g.title(typeLabel(type) + "　·　" + list.size() + " 个", -1, false, false);
                for (final Map<String, Object> m : list) {
                    String name = Json.str(m, "name");
                    String vis = Json.str(m, "visibility");
                    final String url = Json.str(m, "html_url");
                    int versions = Json.i(m, "version_count", 0);
                    RowItem r = new RowItem(c);
                    r.set("", name, ("public".equals(vis) ? "公开" : "私有")
                            + (versions > 0 ? "　·　" + versions + " 个版本" : ""));
                    r.setIcon("box");
                    r.right = "复制链接";
                    r.subLines(2);
                    r.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-pkg", url));
                            host.toast("包链接已复制");
                        }
                    };
                    g.add(r);
                }
                col.addView(g, new LinearLayout.LayoutParams(-1, -2));
            }

            // 单个类型失败：单独一张卡按类型点名，不遮住其它组已经拿到的包
            if (!typeErr.isEmpty()) {
                col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
                GroupCard g = new GroupCard(c);
                g.title("这几类没取到", -1, false, false);
                for (Map.Entry<String, String> e : typeErr.entrySet()) {
                    RowItem r = new RowItem(c);
                    r.set("", typeLabel(e.getKey()), e.getValue());
                    r.setIcon("info");
                    r.arrow = false;
                    r.subLines(2);
                    g.add(r);
                }
                col.addView(g, new LinearLayout.LayoutParams(-1, -2));
            }
        } else if (err.length() > 0) {
            GroupCard e = new GroupCard(c);
            e.title("", -1, false, false);
            e.head.setVisibility(View.GONE);
            RowItem r = new RowItem(c);
            r.set("", "为什么是空的", "`/user/packages` 需要 read:packages 范围；"
                    + "经典令牌一般自带，细粒度令牌常常没有 —— 去网页版 Settings → Packages 看，或换一枚带该范围的令牌");
            r.setIcon("info");
            r.arrow = false;
            r.subLines(3);
            e.add(r);
            col.addView(e, new LinearLayout.LayoutParams(-1, -2));
        }

        // 空态与出错都留一个显式出口，绝不靠「自动再拉一次」——那正是上一版的死循环
        if (!busy && loaded && n == 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard g = new GroupCard(c);
            g.title("", -1, false, false);
            g.head.setVisibility(View.GONE);
            RowItem r = new RowItem(c);
            r.set("", "重新取一次", "清单可能刚变；不会自动重拉");
            r.setIcon("refresh");
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { if (!busy) reset(); }
            };
            g.add(r);
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }
        return sv;
    }

    private static String typeLabel(String type) {
        for (String[] kv : TYPE_LABEL) if (kv[0].equals(type)) return kv[1];
        return type;
    }

    private void load(final boolean append) {
        if (busy) return;
        busy = true;
        if (!append) { err = ""; typeErr.clear(); if (page <= 1) byType.clear(); }
        GhApi.packagesByType(page, new GhApi.PkgCb() {
            public void ok(LinkedHashMap<String, List<Map<String, Object>>> got,
                           LinkedHashMap<String, String> errs) {
                busy = false;
                loaded = true;
                if (!append) byType.clear();
                byType.putAll(got);
                typeErr.clear();
                typeErr.putAll(errs);
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                loaded = true;
                err = code == 0 ? msg : "取包列表失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
