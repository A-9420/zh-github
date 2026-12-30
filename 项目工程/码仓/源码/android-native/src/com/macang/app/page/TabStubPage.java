package com.macang.app.page;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

/**
 * tab 兜底页（云端 / 热门）。
 * 这两个域的取数口径还在网页版里演化，本版先做原生入口页：说明 + 一键进网页版。
 * 保留原生入口的意义：底栏四个 tab 都是原生页，页面栈与底栏选中态始终一致。
 */
public class TabStubPage extends Page {

    private final String label;
    private final String hash;
    private final String desc;

    public TabStubPage(NativeActivity h, String label, String hash, String desc) {
        super(h);
        this.label = label;
        this.hash = hash;
        this.desc = desc;
        tabRoot = true;
    }

    public String title() { return label; }

    public String[] actions() { return new String[]{"theme"}; }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        GroupCard card = new GroupCard(c);
        card.title(label, -1, false, false);
        card.head.setVisibility(View.GONE);
        RowItem info = new RowItem(c);
        info.set("", "本域尚未原生化", desc);
        info.arrow = false;
        info.subLines(2);
        card.add(info);
        RowItem go = new RowItem(c);
        go.set("", "在网页版打开", "同一安装包内的 H5 引擎，功能完整");
        go.setIcon("globe");
        go.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.openWeb(hash); }
        };
        card.add(go);
        col.addView(card, new LinearLayout.LayoutParams(-1, -2));

        TextView tip = new TextView(c);
        tip.setText("原生化按域推进：壳层、仓库列表、仓库详情、发布页、我的、设置已经是原生页；\n"
                + "代码浏览、提交历史、问题、合并、富文本编辑需要 Markdown 与双栏 diff，永久留在网页版。");
        tip.setTextSize(th.fontSp() - 3);
        tip.setTextColor(th.faint());
        tip.setGravity(Gravity.LEFT);
        tip.setPadding(Ui.dpi(c, 6), Ui.dpi(c, 14), Ui.dpi(c, 6), 0);
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }
}
