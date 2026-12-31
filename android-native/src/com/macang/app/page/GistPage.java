package com.macang.app.page;

import android.content.Context;
import android.graphics.Typeface;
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
 * 单个代码片段详情（原生，v6.12.5）。
 *
 * 定位到的缺陷：v6.12.3 的 GistsPage 只列了个壳，点一条还是 openWeb —— 「看一眼自己存的片段」
 * 仍然要等 WebView。Gist 详情接口本来就带全部文件内容（content 字段是明文的，不是 base64），
 * 原生直接多文件切换 + 等宽预览即可。
 */
public class GistPage extends Page {

    // v6.12.22：就地改描述 / 改这个文件的内容 / 删整个 gist
    private boolean opBusy = false;

    private final String id;
    private Map<String, Object> data;
    private boolean busy = false;
    private String err = "";
    private String sel = "";               // 当前选中的文件名

    public GistPage(NativeActivity h, String id) {
        super(h);
        this.id = id == null ? "" : id;
    }

    public String title() { return "代码片段"; }

    public String subtitle() { return id.length() > 8 ? id.substring(0, 8) : id; }

    public String path() { return "#/ghx/gist/" + id; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); data = null; err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (data == null) {
            if (!busy && autoLoad("b1")) load();
            TextView tip = Ui.label(c, th, err.length() > 0 ? err : "正在取片段…");
            tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
            col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
            return sv;
        }

        String desc = Json.str(data, "description");
        boolean pub = Json.bool(data, "public", false);
        String owner = Json.str(Json.obj(data.get("owner")), "login");
        String upd = Json.str(data, "updated_at");

        GroupCard info = new GroupCard(c);
        info.title("", -1, false, false);
        info.head.setVisibility(View.GONE);
        RowItem d = new RowItem(c);
        d.set("", "描述", desc.length() > 0 ? desc : "（无描述）");
        d.setIcon("book");
        d.arrow = false;
        d.subLines(2);
        info.add(d);
        RowItem meta = new RowItem(c);
        meta.set("", "归属", (owner.length() > 0 ? owner : "我") + "　·　" + (pub ? "公开" : "私密")
                + (upd.length() >= 10 ? "　·　" + upd.substring(0, 10) : ""));
        meta.setIcon(pub ? "globe" : "lock");
        meta.arrow = false;
        info.add(meta);
        col.addView(info, new LinearLayout.LayoutParams(-1, -2));

        Map<String, Object> files = Json.obj(data.get("files"));
        List<String> names = new ArrayList<String>(files.keySet());
        if (names.isEmpty()) {
            TextView t = Ui.label(c, th, "这个片段没有文件");
            t.setTextColor(th.sub());
            col.addView(t, new LinearLayout.LayoutParams(-1, -2));
            return sv;
        }
        if (sel.length() == 0 || !files.containsKey(sel)) sel = names.get(0);

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard list = new GroupCard(c);
        list.title("文件", names.size(), false, true);
        list.head.setVisibility(names.size() > 1 ? View.VISIBLE : View.GONE);
        for (final String nm : names) {
            Map<String, Object> f = Json.obj(files.get(nm));
            long size = Json.l(f, "size", 0);
            RowItem r = new RowItem(c);
            r.set("", nm, sizeText(size));
            r.setIcon("code");
            r.right = nm.equals(sel) ? "正在看" : "看";
            r.subLines(1);
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    sel = nm;
                    host.rebuild();
                }
            };
            list.add(r);
        }
        col.addView(list, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.19：两个复制入口 —— gist 主页给人和工具，raw 给 curl/wget
        GroupCard cp = new GroupCard(c);
        cp.title("", -1, false, false);
        cp.head.setVisibility(View.GONE);
        RowItem g1 = new RowItem(c);
        g1.set("", "复制 gist 链接", "https://gist.github.com/" + id);
        g1.setIcon("link");
        g1.right = "复制";
        g1.subLines(2);
        g1.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                android.content.ClipboardManager cm =
                        (android.content.ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-gist", "https://gist.github.com/" + id));
                host.toast("gist 链接已复制");
            }
        };
        cp.add(g1);
        RowItem g2 = new RowItem(c);
        final String rawUrl = "https://gist.githubusercontent.com/" + id + "/raw/" + android.net.Uri.encode(sel);
        g2.set("", "复制这个文件的 raw 链接", rawUrl);
        g2.setIcon("download");
        g2.right = "复制";
        g2.subLines(2);
        g2.divider = false;
        g2.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                android.content.ClipboardManager cm =
                        (android.content.ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-raw", rawUrl));
                host.toast("raw 链接已复制");
            }
        };
        cp.add(g2);
        col.addView(cp, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.22：编辑入口（PATCH /gists/{id} 与 DELETE /gists/{id}）
        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        GroupCard edit = new GroupCard(c);
        edit.title("", -1, false, false);
        edit.head.setVisibility(View.GONE);
        RowItem e1 = new RowItem(c);
        e1.set("", "改描述", desc.length() > 0 ? desc : "（现在没有描述）");
        e1.setIcon("book");
        e1.right = "改";
        e1.subLines(2);
        e1.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { editDesc(desc.length() > 0 ? desc : ""); }
        };
        edit.add(e1);
        RowItem e2 = new RowItem(c);
        e2.set("", "改这个文件的内容", sel + "　·　整份替换（不是逐行补丁）");
        e2.setIcon("code");
        e2.right = "改";
        e2.subLines(2);
        e2.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                Map<String, Object> f0 = Json.obj(files.get(sel));
                editFile(sel, Json.str(f0, "content"));
            }
        };
        edit.add(e2);
        RowItem e3 = new RowItem(c);
        e3.set("", "删除这个 gist", "删了就没了，本机也会重新拉列表；需要 gist 范围权限");
        e3.setIcon("close");
        e3.right = "删除";
        e3.danger = true;
        e3.divider = false;
        e3.subLines(2);
        e3.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { confirmDelete(); }
        };
        edit.add(e3);
        col.addView(edit, new LinearLayout.LayoutParams(-1, -2));

        Map<String, Object> cur = Json.obj(files.get(sel));
        String content = Json.str(cur, "content");
        if (content.length() == 0) {
            TextView w = Ui.label(c, th, "这个文件取不到内容（可能被截断），用网页版看");
            w.setTextColor(th.sub());
            col.addView(w, new LinearLayout.LayoutParams(-1, -2));
            col.addView(webRow(), new LinearLayout.LayoutParams(-1, Ui.dpi(c, 52)));
            return sv;
        }

        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        TextView body = new TextView(c);
        body.setText(content);
        body.setTextSize(th.fontSp() - 3);
        body.setTextColor(th.text());
        body.setTypeface(Typeface.MONOSPACE);
        body.setLineSpacing(Ui.dp(c, 2), 1f);
        body.setTextIsSelectable(true);
        body.setBackground(Ui.round(th.card(), 12, th.line(), 0.8f, c));
        body.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 12), Ui.dpi(c, 12), Ui.dpi(c, 12));
        col.addView(body, new LinearLayout.LayoutParams(-1, -2));

        boolean trunc = Json.bool(cur, "truncated", false);
        if (trunc) {
            TextView w = Ui.label(c, th, "内容被截断（文件较大），完整内容用网页版看");
            w.setTextColor(th.sub());
            col.addView(w, new LinearLayout.LayoutParams(-1, -2));
            col.addView(webRow(), new LinearLayout.LayoutParams(-1, Ui.dpi(c, 52)));
        }
        return sv;
    }

    /** v6.12.22：改描述（PATCH description） */
    private void editDesc(final String now) {
        final android.widget.EditText e = Ui.edit(host, th, "gist 描述");
        e.setText(now);
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(host);
        b.setTitle("改描述");
        b.setView(e);
        b.setNegativeButton("取消", null);
        b.setPositiveButton("保存", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                String v2 = e.getText().toString().trim();
                if (opBusy) { host.toast("上一次还在提交"); return; }
                opBusy = true;
                GhApi.patchGist(id, v2, null, null, null, new GhApi.ObjCb() {
                    public void ok(Map<String, Object> item, boolean fromCache) {
                        opBusy = false;
                        data = null;                       // 重新拉一次，显示以服务端为准
                        host.toast("描述已更新");
                        host.rebuild();
                    }

                    public void fail(int code, String msg) {
                        opBusy = false;
                        host.toast("改失败：" + GhApi.errText(code, msg));
                    }
                });
            }
        });
        b.show();
    }

    /** v6.12.22：整份替换某个文件的内容（PATCH files.{name}.content） */
    private void editFile(final String name, final String now) {
        final android.widget.EditText e = Ui.editMulti(host, th, "文件内容（整份替换）", 8);
        e.setText(now);
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(host);
        b.setTitle("改文件：" + name);
        b.setView(e);
        b.setNegativeButton("取消", null);
        b.setPositiveButton("提交", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                String v2 = e.getText().toString();
                if (opBusy) { host.toast("上一次还在提交"); return; }
                opBusy = true;
                GhApi.patchGist(id, null, null, name, v2, new GhApi.ObjCb() {
                    public void ok(Map<String, Object> item, boolean fromCache) {
                        opBusy = false;
                        data = null;
                        sel = name;
                        host.toast("文件已更新");
                        host.rebuild();
                    }

                    public void fail(int code, String msg) {
                        opBusy = false;
                        host.toast("提交失败：" + GhApi.errText(code, msg));
                    }
                });
            }
        });
        b.show();
    }

    /** v6.12.22：删 gist —— 二次确认，204 才算成功 */
    private void confirmDelete() {
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(host);
        b.setTitle("删除这个 gist？");
        b.setMessage("删除后无法恢复。链接：https://gist.github.com/" + id);
        b.setNegativeButton("取消", null);
        b.setPositiveButton("确认删除", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                if (opBusy) { host.toast("上一次还在提交"); return; }
                opBusy = true;
                GhApi.deleteGist(id, new com.macang.app.core.Http.Cb() {
                    public void done(com.macang.app.core.Http.Resp resp) {
                        opBusy = false;
                        if (resp.code == 204 || resp.ok() || resp.code == 404) {
                            host.toast("gist 已删除");
                            host.goBack();
                        } else {
                            host.toast("删除失败：" + GhApi.errText(resp.code, resp.msg()));
                        }
                    }
                });
            }
        });
        b.show();
    }

    private RowItem webRow() {
        RowItem r = new RowItem(host);
        r.set("", "看完整内容", "原生全文渲染 + 改正文 + 原始文件入口");
        r.setIcon("file");
        r.right = "全文";
        r.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new GistFullPage(host, id), false); }
        };
        return r;
    }

    private static String sizeText(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format("%.1f KB", b / 1024.0);
        return String.format("%.1f MB", b / 1024.0 / 1024.0);
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.gist(id, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                busy = false;
                data = item;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取片段失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
