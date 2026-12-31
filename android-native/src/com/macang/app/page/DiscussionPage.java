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

import java.util.List;
import java.util.Map;

/**
 * 讨论详情（原生，v6.12.21）。
 *
 * 正文取 `bodyText`（GraphQL 直接给纯文本，不用自己剥 Markdown）；
 * 评论取前 30 条并在界面上如实标注「共 N 条，这里显示 30 条」。
 * 回复与「标记回答」是写操作 —— 回复走网页版，不在这里做半套。
 */
public class DiscussionPage extends Page {

    private final String full;
    private final int number;
    private Map<String, Object> d = null;
    private boolean busy = false;
    private String err = "";

    public DiscussionPage(NativeActivity h, String full, int number) {
        super(h);
        this.full = full;
        this.number = number;
    }

    public String title() { return "讨论 #" + number; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/discussion/" + number; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); d = null; err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (d == null) {
            if (!busy && autoLoad("b1")) load();
            TextView tip = Ui.label(c, th, err.length() > 0 ? err : "正在取讨论…");
            tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
            col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
            return sv;
        }

        boolean answered = "true".equals(String.valueOf(d.get("isAnswered")));
        String cn = Json.str(Json.obj(d.get("category")), "name");
        String author = Json.str(Json.obj(d.get("author")), "login");

        GroupCard head = new GroupCard(c);
        head.title("", -1, false, false);
        head.head.setVisibility(View.GONE);
        RowItem t = new RowItem(c);
        t.set("", Json.str(d, "title"), "#" + number + "　·　" + (cn.length() > 0 ? cn : "无分类")
                + "　·　" + (answered ? "已回答" : "未回答")
                + (author.length() > 0 ? "　·　@" + author : ""));
        t.setIcon(answered ? "check" : "issue");
        t.arrow = false;
        t.subLines(2);
        head.add(t);
        RowItem cp = new RowItem(c);
        cp.set("", "复制这条讨论的链接", Json.str(d, "url"));
        cp.setIcon("link");
        cp.right = "复制";
        cp.subLines(2);
        cp.divider = false;
        cp.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-disc", Json.str(d, "url")));
                host.toast("链接已复制");
            }
        };
        head.add(cp);
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // 正文
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "正文"), new LinearLayout.LayoutParams(-1, -2));
        String body = Json.str(d, "bodyText");
        col.addView(textCard(c, "讨论正文", body.length() == 0 ? "（没有写正文）" : body),
                new LinearLayout.LayoutParams(-1, -2));

        // 回复
        Map<String, Object> cms = Json.obj(d.get("comments"));
        int total = Json.i(cms, "totalCount", 0);
        List<Object> nodes = Json.arr(cms.get("nodes"));
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "回复（共 " + total + " 条，这里显示 " + nodes.size() + " 条）"),
                new LinearLayout.LayoutParams(-1, -2));
        if (nodes.isEmpty()) {
            GroupCard e = new GroupCard(c);
            e.title("", -1, false, false);
            e.head.setVisibility(View.GONE);
            RowItem r = new RowItem(c);
            r.set("", "还没有回复", "回复与「标记回答」是写操作，只做一半更糟，仍留网页版");
            r.setIcon("info");
            r.arrow = false;
            r.subLines(2);
            e.add(r);
            col.addView(e, new LinearLayout.LayoutParams(-1, -2));
        } else {
            for (Object o : nodes) {
                Map<String, Object> m = Json.obj(o);
                boolean isAns = "true".equals(String.valueOf(m.get("isAnswer")));
                String who = Json.str(Json.obj(m.get("author")), "login");
                String txt = Json.str(m, "bodyText");
                col.addView(textCard(c, (isAns ? "✔ 回答 · " : "") + (who.length() > 0 ? "@" + who : "某人"),
                        txt.length() == 0 ? "（空回复）" : txt), new LinearLayout.LayoutParams(-1, -2));
            }
        }
        return sv;
    }

    private LinearLayout textCard(Context c, String label, String body) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.round(th.card(), 12, th.line(), 0.8f, c));
        box.setPadding(Ui.dpi(c, 14), Ui.dpi(c, 12), Ui.dpi(c, 14), Ui.dpi(c, 14));
        TextView h = new TextView(c);
        h.setText(label);
        h.setTextSize(th.fontSp() - 3);
        h.setTextColor(th.faint());
        box.addView(h, new LinearLayout.LayoutParams(-1, -2));
        TextView t = new TextView(c);
        t.setText(body);
        t.setTextSize(th.fontSp());
        t.setTextColor(th.text());
        t.setLineSpacing(Ui.sp(c, 3), 1f);
        box.addView(t, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dpi(c, 8);
        box.setLayoutParams(lp);
        return box;
    }

    private void load() {
        busy = true;
        err = "";
        GhApi.discussionDetail(full, number, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                busy = false;
                d = item;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取讨论失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
