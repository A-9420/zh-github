package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.MarkdownView;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Gist 全文（原生，v6.12.31）。
 *
 * 定位到的缺陷：GistPage 只列文件名，看内容与编辑都 openWeb。
 * 正解：`GET /gists/{id}` 的 files 里带 content（大文件可能被截断），
 * 有 content 就在本页用 Markdown 渲染，截断了给 raw 入口；
 * 编辑走 PATCH（写操作，二次确认 + 单行输入新内容）。
 */
public class GistFullPage extends Page {

    private final String id;
    private final List<String[]> files = new ArrayList<String[]>();  // [name, content, rawUrl, lang]
    private boolean loaded = false, busy = false, saving = false;
    private String err = "", note = "", desc = "";

    public GistFullPage(NativeActivity h, String id) {
        super(h);
        this.id = id;
    }

    public String title() { return "代码片段全文"; }

    public String subtitle() { return id; }

    public String path() { return "#/ghx/gist/" + id + "/full"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); loaded = false; files.clear(); err = ""; note = ""; host.rebuild(); }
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

        TextView tip = Ui.label(c, th, busy ? "正在取内容…" : (err.length() > 0 ? err
                : (note.length() > 0 ? note : files.size() + " 个文件" + (desc.length() > 0 ? "　·　" + desc : "")
                + (saving ? "　·　正在保存…" : ""))));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        for (final String[] f : files) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            col.addView(GroupCard.section(c, f[0] + (f[3].length() > 0 ? "　·　" + f[3] : "")),
                    new LinearLayout.LayoutParams(-1, -2));
            LinearLayout box = new LinearLayout(c);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackground(Ui.round(th.card(), 8, th.line(), 0.5f, c));
            box.setPadding(Ui.dpi(c, 8), Ui.dpi(c, 8), Ui.dpi(c, 8), Ui.dpi(c, 8));
            if (f[1].length() > 0) {
                box.addView(MarkdownView.of(c, th, "```\n" + f[1] + "\n```", 20000),
                        new LinearLayout.LayoutParams(-1, -2));
            } else {
                TextView t = Ui.label(c, th, "这个文件内容太大，接口没给正文；用系统浏览器看 raw。");
                t.setTextColor(th.faint());
                box.addView(t, new LinearLayout.LayoutParams(-1, -2));
            }
            col.addView(box, new LinearLayout.LayoutParams(-1, -2));

            GroupCard ops = new GroupCard(c);
            ops.title("", -1, false, false);
            ops.head.setVisibility(View.GONE);
            RowItem open = new RowItem(c);
            open.set("", "用系统浏览器打开 raw", f[2]);
            open.setIcon("link");
            open.right = "打开";
            open.subLines(2);
            open.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.openExternal(f[2]); }
            };
            ops.add(open);
            RowItem edit = new RowItem(c);
            edit.set("", "改这个文件的正文", "写操作 · PATCH /gists/{id} · 会整段替换该文件");
            edit.setIcon("edit");
            edit.right = "编辑";
            edit.subLines(2);
            edit.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { askEdit(f[0]); }
            };
            ops.add(edit);
            col.addView(ops, new LinearLayout.LayoutParams(-1, -2));
        }

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard back = new GroupCard(c);
        back.title("", -1, false, false);
        back.head.setVisibility(View.GONE);
        RowItem b = new RowItem(c);
        b.set("", "回到代码片段页", "文件名、大小、评论在那儿");
        b.setIcon("gist");
        b.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new GistPage(host, id), false); }
        };
        back.add(b);
        col.addView(back, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void askEdit(final String name) {
        host.prompt("改 " + name, "整段新正文（单行输入；长文本建议网页端）", "", new NativeActivity.OnText() {
            public void onText(String s) {
                if (s == null || s.length() == 0) { host.toast("内容为空，已取消"); return; }
                host.confirm("替换 " + name + " 的正文？", "提交后原内容被覆盖，不可撤销。", new Runnable() {
                    public void run() { doSave(name, s); }
                });
            }
        });
    }

    private void doSave(String name, String content) {
        saving = true;
        note = "";
        host.rebuild();
        java.util.Map<String, Object> file = new java.util.LinkedHashMap<String, Object>();
        file.put("content", content);
        java.util.Map<String, Object> filesMap = new java.util.LinkedHashMap<String, Object>();
        filesMap.put(name, file);
        final java.util.Map<String, Object> body = new java.util.LinkedHashMap<String, Object>();
        body.put("files", filesMap);
        GhApi.patchGist(id, body, new GhApi.ObjCb() {
            public void ok(Map<String, Object> m, boolean fromCache) {
                saving = false;
                note = "已保存";
                parse(m);
                host.rebuild();
            }

            public void fail(int code, String msg) {
                saving = false;
                note = "保存失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private void parse(Map<String, Object> m) {
        desc = Json.str(m, "description");
        files.clear();
        Object fo = m.get("files");
        if (fo instanceof Map) {
            for (Object k : ((Map<?, ?>) fo).keySet()) {
                Map<String, Object> f = Json.obj(((Map<?, ?>) fo).get(k));
                files.add(new String[]{String.valueOf(k), Json.str(f, "content"),
                        Json.str(f, "raw_url"), Json.str(f, "language")});
            }
        }
    }

    private void load() {
        busy = true;
        err = "";
        GhApi.gist(id, new GhApi.ObjCb() {
            public void ok(Map<String, Object> m, boolean fromCache) {
                busy = false;
                loaded = true;
                parse(m);
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                loaded = true;
                err = "取片段失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
