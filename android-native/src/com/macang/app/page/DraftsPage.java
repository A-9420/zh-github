package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Drafts;

import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 离线草稿箱（v6.12.16）。列出本机存下的评论 / 新议题草稿，点一条回到对应页面继续写，
 * 长按不支持（RowItem 无长按），所以删除做成每条右侧的显式子行入口。
 */
public class DraftsPage extends Page {

    public DraftsPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "草稿箱"; }

    public String subtitle() { return Drafts.count() + " 条（只在本机，不上传）"; }

    public String path() { return "#/ghx/drafts"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) host.rebuild();
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        final List<Drafts.D> all = Drafts.list();
        if (all.isEmpty()) {
            col.addView(GroupCard.section(c, "空"), new LinearLayout.LayoutParams(-1, -2));
            GroupCard g = new GroupCard(c);
            g.title("", -1, false, false);
            g.head.setVisibility(View.GONE);
            RowItem r = new RowItem(c);
            r.set("", "还没有草稿", "在议题里写评论、或新建问题时，写下的内容会自动存在这里");
            r.setIcon("box");
            r.arrow = false;
            r.subLines(2);
            g.add(r);
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
            return sv;
        }

        // v6.12.20：按类型分组（评论 / 新议题各一栏），头部给计数
        java.util.List<Drafts.D> cm = new java.util.ArrayList<Drafts.D>();
        java.util.List<Drafts.D> iss = new java.util.ArrayList<Drafts.D>();
        java.util.List<Drafts.D> other = new java.util.ArrayList<Drafts.D>();
        for (Drafts.D d : all) {
            if (Drafts.COMMENT.equals(d.kind)) cm.add(d);
            else if (Drafts.ISSUE.equals(d.kind)) iss.add(d);
            else other.add(d);
        }
        int cmChars = 0, issChars = 0;
        for (Drafts.D d : cm) cmChars += d.body.length();
        for (Drafts.D d : iss) issChars += d.body.length();
        String head0 = "共 " + all.size() + " 条　·　评论 " + cm.size() + "（" + cmChars + " 字）"
                + "　·　新议题 " + iss.size() + "（" + issChars + " 字）"
                + (other.size() > 0 ? "　·　其他 " + other.size() : "");
        col.addView(GroupCard.section(c, head0), new LinearLayout.LayoutParams(-1, -2));
        SimpleDateFormat f = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
        addGroup(c, col, f, "评论草稿（" + cm.size() + " 条）", cm);
        addGroup(c, col, f, "新议题草稿（" + iss.size() + " 条）", iss);
        addGroup(c, col, f, "其他（" + other.size() + " 条）", other);
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard tail = new GroupCard(c);
        tail.title("", -1, false, false);
        tail.head.setVisibility(View.GONE);
        RowItem cl = new RowItem(c);
        cl.set("", "清空全部草稿", "只清本机副本，已经发出去的内容不受影响");
        cl.setIcon("broom");
        cl.right = "清空";
        cl.danger = true;
        cl.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                Drafts.clear();
                host.toast("已清空");
                host.rebuild();
            }
        };
        tail.add(cl);
        col.addView(tail, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    /** v6.12.20：一栏一组；空栏不出，避免「评论草稿（0 条）」占屏 */
    private void addGroup(Context c, LinearLayout col, SimpleDateFormat f, String head,
                          java.util.List<Drafts.D> list) {
        if (list.isEmpty()) return;
        col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
        col.addView(GroupCard.section(c, head), new LinearLayout.LayoutParams(-1, -2));
        for (final Drafts.D d : list) {
            GroupCard g = new GroupCard(c);
            g.title("", -1, false, false);
            g.head.setVisibility(View.GONE);
            String t = d.body.replace("\n", " ");
            if (t.length() > 40) t = t.substring(0, 40) + "…";
            RowItem r = new RowItem(c);
            r.set("", d.label(), t + "　·　" + d.body.length() + " 字");
            r.setIcon(Drafts.COMMENT.equals(d.kind) ? "issue" : "plus");
            r.right = f.format(new Date(d.at));
            r.subLines(2);
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { openDraft(d); }
            };
            g.add(r);
            RowItem del = new RowItem(c);
            del.set("", "删除这条草稿", "正文一并清掉，不可恢复");
            del.setIcon("close");
            del.right = "删除";
            del.danger = true;
            del.divider = false;
            del.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    Drafts.remove(d.kind, d.key);
                    host.toast("已删除");
                    host.rebuild();
                }
            };
            g.add(del);
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    /** comment → full#num 回议题页；issue → 回新建页，正文自动带回来 */
    private void openDraft(Drafts.D d) {
        if (Drafts.COMMENT.equals(d.kind)) {
            int i = d.key.lastIndexOf('#');
            if (i <= 0) { host.toast("这条草稿的定位信息坏了"); return; }
            String full = d.key.substring(0, i);
            int num = 0;
            try { num = Integer.parseInt(d.key.substring(i + 1)); } catch (Throwable ignored) { }
            if (num <= 0) { host.toast("这条草稿的定位信息坏了"); return; }
            host.open(new IssuePage(host, full, num), false);
        } else if (Drafts.ISSUE.equals(d.kind)) {
            host.open(new NewIssuePage(host, d.key), false);
        } else {
            host.toast("未知草稿类型");
        }
    }
}
