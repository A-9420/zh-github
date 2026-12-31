package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

/**
 * 原生兜底页：确实只能在系统浏览器打开的页面（原生，v6.12.31）。
 *
 * 定位到的缺陷：`NativeActivity.openWeb` 是唯一的「兜底出口」——任何做不到的地方都往
 * WebView 里塞一个 hash。这一版把它改成：兜底不再是 WebView，而是这一页，
 * 明确告诉你「这个地址原生没有对应页」，并给两个动作：系统浏览器打开 / 复制链接。
 * 也就是说，包里的 H5 引擎不再参与任何导航（只在用户主动选「网页版」时才跑）。
 */
public class LinkPage extends Page {

    private final String title, why, url;

    public LinkPage(NativeActivity h, String title, String why, String url) {
        super(h);
        this.title = title == null ? "网页功能" : title;
        this.why = why == null ? "" : why;
        this.url = url == null ? "" : url;
    }

    public String title() { return title; }

    public String subtitle() { return "原生未覆盖"; }

    public String path() { return "#/ghx/external"; }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 14), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, "这一页在原生端没有对应实现，所以不再往内置网页引擎里塞。");
        tip.setTextColor(th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (why.length() > 0) {
            TextView w = Ui.label(c, th, "原因：" + why);
            w.setTextColor(th.faint());
            w.setPadding(0, Ui.dpi(c, 6), 0, 0);
            col.addView(w, new LinearLayout.LayoutParams(-1, -2));
        }

        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        GroupCard g = new GroupCard(c);
        g.title("", -1, false, false);
        g.head.setVisibility(View.GONE);

        RowItem open = new RowItem(c);
        open.set("", "用系统浏览器打开", url.length() > 0 ? url : "没有可打开的地址");
        open.setIcon("link");
        open.right = "打开";
        open.subLines(3);
        open.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                if (url.length() == 0) { host.toast("没有地址"); return; }
                host.openExternal(url);
            }
        };
        g.add(open);

        RowItem copy = new RowItem(c);
        copy.set("", "复制链接", "贴到浏览器或发给别人");
        copy.setIcon("copy");
        copy.right = "复制";
        copy.subLines(1);
        copy.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                if (url.length() == 0) { host.toast("没有地址"); return; }
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager)
                            host.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("url", url));
                    host.toast("已复制");
                } catch (Throwable e) {
                    host.toast("复制失败：" + e);
                }
            }
        };
        g.add(copy);
        col.addView(g, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard back = new GroupCard(c);
        back.title("", -1, false, false);
        back.head.setVisibility(View.GONE);
        RowItem b = new RowItem(c);
        b.set("", "返回上一页", "继续用原生页面");
        b.setIcon("back");
        b.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.back(); }
        };
        back.add(b);
        col.addView(back, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }
}
