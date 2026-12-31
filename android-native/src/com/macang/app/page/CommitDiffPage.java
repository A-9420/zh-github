package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.net.GhApi;
import com.macang.app.ui.DiffView;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 提交逐行 diff（原生，v6.12.31）。
 *
 * 定位到的缺陷：v6.12.30 的 CommitPage 只到「改了哪几个文件」，想看逐行就 openWeb。
 * 正解：`GET /repos/{full}/commits/{sha}` 的 files[].patch 就是 unified diff，
 * 自己按 @@ 解析上色即可，不需要 H5。
 */
public class CommitDiffPage extends Page {

    private final String full, sha;
    private final List<Map<String, Object>> files = new ArrayList<Map<String, Object>>();
    private String message = "", author = "", date = "";
    private boolean busy = false, loaded = false;
    private String err = "";

    public CommitDiffPage(NativeActivity h, String full, String sha) {
        super(h);
        this.full = full;
        this.sha = sha;
    }

    public String title() { return "逐行差异"; }

    public String subtitle() { return full + " · " + (sha.length() > 7 ? sha.substring(0, 7) : sha); }

    public String path() { return "#/ghx/repo/" + full + "/commit/" + sha + "/diff"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); loaded = false; files.clear(); err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (!loaded && !busy && autoLoad("main")) load();

        TextView tip = Ui.label(c, th, busy ? "正在取差异…" : (err.length() > 0 ? err
                : (files.isEmpty() ? "这个提交没有文件差异" : files.size() + " 个文件 · 逐行对着看")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (message.length() > 0) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard head = new GroupCard(c);
            head.title("", -1, false, false);
            head.head.setVisibility(View.GONE);
            RowItem m = new RowItem(c);
            m.set("", firstLine(message), (author.length() > 0 ? author : "?") + "　·　"
                    + (date.length() >= 16 ? date.substring(0, 16).replace('T', ' ') : ""));
            m.setIcon("commit");
            m.arrow = false;
            m.subLines(2);
            head.add(m);
            col.addView(head, new LinearLayout.LayoutParams(-1, -2));
        }

        for (Map<String, Object> f : files) {
            String name = Json.str(f, "filename");
            int add = Json.i(f, "additions", 0), del = Json.i(f, "deletions", 0);
            String patch = Json.str(f, "patch");
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            col.addView(GroupCard.section(c, name + "　+" + add + "　-" + del),
                    new LinearLayout.LayoutParams(-1, -2));
            LinearLayout box = new LinearLayout(c);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackground(Ui.round(th.card(), 8, th.line(), 0.5f, c));
            box.setPadding(0, Ui.dpi(c, 4), 0, Ui.dpi(c, 4));
            box.addView(DiffView.of(c, th, patch), new LinearLayout.LayoutParams(-1, -2));
            col.addView(box, new LinearLayout.LayoutParams(-1, -2));
        }
        return sv;
    }

    private static String firstLine(String s) {
        int i = s.indexOf('\n');
        String t = i > 0 ? s.substring(0, i) : s;
        return t.length() > 90 ? t.substring(0, 90) + "…" : t;
    }

    private void load() {
        busy = true;
        err = "";
        GhApi.commit(full, sha, new GhApi.ObjCb() {
            public void ok(Map<String, Object> m, boolean fromCache) {
                busy = false;
                loaded = true;
                Map<String, Object> commit = Json.obj(m.get("commit"));
                message = Json.str(commit, "message");
                Map<String, Object> au = Json.obj(commit.get("author"));
                author = Json.str(au, "name");
                date = Json.str(au, "date");
                files.clear();
                for (Object o : Json.arr(m.get("files"))) files.add(Json.obj(o));
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                loaded = true;
                err = "取差异失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
