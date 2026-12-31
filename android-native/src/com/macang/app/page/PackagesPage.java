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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 包管理（原生，v6.12.22）。
 *
 * 定位到的缺陷：Packages 在原生侧完全没有入口。
 * `GET /user/packages` 给 name / package_type / visibility / html_url，列表就够看清「我发了哪些包」。
 *
 * 诚实边界：这个接口要 `read:packages` 范围。经典令牌一般自带，细粒度令牌常常没有 ——
 * 拿不到就 403，页面明确说「缺 read:packages」，不显示成「0 个包」。
 */
public class PackagesPage extends Page {

    private final List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";
    private int page = 1, lastCount = 0;

    public PackagesPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "包管理"; }

    public String subtitle() { return items.isEmpty() ? "" : items.size() + " 个包"; }

    public String path() { return "#/ghx/packages"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { items.clear(); page = 1; err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (items.isEmpty() && !busy && err.length() == 0) load(false);

        TextView tip = Ui.label(c, th, busy ? "正在取包列表…" : (err.length() > 0 ? err
                : (items.isEmpty() ? "还没有包（或这个账号没有可见的包）" : items.size() + " 个包")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (!items.isEmpty()) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard g = new GroupCard(c);
            g.title("", -1, false, false);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : items) {
                String name = Json.str(m, "name");
                String type = Json.str(m, "package_type");
                String vis = Json.str(m, "visibility");
                String url = Json.str(m, "html_url");
                int versions = Json.i(m, "version_count", 0);
                RowItem r = new RowItem(c);
                r.set("", name, type + "　·　" + ("public".equals(vis) ? "公开" : "私有")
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

            if (lastCount >= 30) {
                GroupCard more = new GroupCard(c);
                more.title("", -1, false, false);
                more.head.setVisibility(View.GONE);
                RowItem mr = new RowItem(c);
                mr.set("", busy ? "加载中…" : "下一页", "每页 30 个");
                mr.setIcon("refresh");
                mr.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { if (!busy) { page++; load(true); } }
                };
                more.add(mr);
                col.addView(more, new LinearLayout.LayoutParams(-1, -2));
            }
        } else if (err.length() > 0) {
            GroupCard e = new GroupCard(c);
            e.title("", -1, false, false);
            e.head.setVisibility(View.GONE);
            RowItem r = new RowItem(c);
            r.set("", "为什么是空的", "`/user/packages` 需要 read:packages 范围；"
                    + "细粒度令牌默认没有这项，去网页版 Settings → Packages 看，或换一枚带该范围的令牌");
            r.setIcon("info");
            r.arrow = false;
            r.subLines(2);
            e.add(r);
            col.addView(e, new LinearLayout.LayoutParams(-1, -2));
        }
        return sv;
    }

    private void load(final boolean append) {
        if (busy) return;
        busy = true;
        if (!append) { err = ""; }
        GhApi.packages(page, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                if (!append) items.clear();
                lastCount = list == null ? 0 : list.size();
                if (list != null) items.addAll(list);
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取包列表失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
