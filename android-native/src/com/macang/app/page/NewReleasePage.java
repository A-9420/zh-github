package com.macang.app.page;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.core.Updater;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 新建发布（原生）：tag / 标题 / 说明 + 选择本地文件 → 建 Release → 逐个上传附件。
 * 这是发布页「上传安装包」的原生落点（v6.0.x 之前只能跳网页版）。
 * 上传走 uploads.github.com，请求体是文件本体（流式，不整包进内存）。
 */
public class NewReleasePage extends Page {

    private static final int REQ_PICK = 4101;

    private final String full;
    private EditText tagE, titleE, bodyE;
    private TextView status, submit;
    private LinearLayout fileCol;
    private final List<File> files = new ArrayList<File>();
    private boolean busy = false;

    public NewReleasePage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "上传安装包"; }

    public String subtitle() { return full; }

    public String[] actions() { return new String[]{"theme"}; }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 8), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        col.addView(Ui.label(c, th, "版本标签（tag，例如 v6.1.0）"), new LinearLayout.LayoutParams(-1, -2));
        tagE = Ui.edit(c, th, "v" + Updater.verName(c));
        tagE.setText("v" + Updater.verName(c));
        col.addView(tagE, new LinearLayout.LayoutParams(-1, -2));

        col.addView(Ui.label(c, th, "发布标题（可选，留空用 tag）"), new LinearLayout.LayoutParams(-1, -2));
        titleE = Ui.edit(c, th, "码仓 v" + Updater.verName(c));
        col.addView(titleE, new LinearLayout.LayoutParams(-1, -2));

        col.addView(Ui.label(c, th, "发布说明（可选，支持 Markdown 文本）"), new LinearLayout.LayoutParams(-1, -2));
        bodyE = Ui.editMulti(c, th, "这一版改了什么", 3);
        col.addView(bodyE, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));

        GroupCard pick = new GroupCard(c);
        pick.title("附件", -1, false, false);
        pick.head.setVisibility(View.GONE);
        RowItem add = new RowItem(c);
        add.set("", "选择本地文件", "APK / zip / 任意附件，可重复添加多个");
        add.setIcon("plus");
        add.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.pickFile("*/*"); }
        };
        pick.add(add);
        col.addView(pick, new LinearLayout.LayoutParams(-1, -2));

        fileCol = new LinearLayout(c);
        fileCol.setOrientation(LinearLayout.VERTICAL);
        col.addView(fileCol, new LinearLayout.LayoutParams(-1, -2));
        renderFiles();

        col.addView(GroupCard.spacer(c, 16), new LinearLayout.LayoutParams(1, Ui.dpi(c, 16)));
        submit = Ui.button(c, th, "创建发布并上传");
        submit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { start(); }
        });
        col.addView(submit, new LinearLayout.LayoutParams(-1, -2));

        status = Ui.label(c, th, "");
        status.setTextColor(th.sub());
        col.addView(status, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void renderFiles() {
        if (fileCol == null) return;
        fileCol.removeAllViews();
        if (files.isEmpty()) return;
        GroupCard card = new GroupCard(host);
        card.title("已选 " + files.size() + " 个", -1, false, false);
        card.head.setVisibility(View.GONE);
        for (int i = 0; i < files.size(); i++) {
            final int idx = i;
            final File f = files.get(i);
            RowItem r = new RowItem(host);
            r.set("", f.getName(), kb(f.length()));
            r.setIcon("zip");
            r.right = "移除";
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    files.remove(idx);
                    renderFiles();
                }
            };
            card.add(r);
        }
        fileCol.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }

    @Override
    public void onActivityResult(int req, int res, Intent data) {
        if (req != REQ_PICK || res != android.app.Activity.RESULT_OK || data == null) return;
        Uri u = data.getData();
        if (u == null) return;
        try {
            String name = displayName(u);
            File dir = new File(host.getCacheDir(), "upload");
            if (!dir.exists()) dir.mkdirs();
            File out = new File(dir, name);
            InputStream in = host.getContentResolver().openInputStream(u);
            FileOutputStream fo = new FileOutputStream(out);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
            fo.flush();
            fo.close();
            in.close();
            files.add(out);
            renderFiles();
            if (status != null) status.setText("已添加 " + name + "（" + kb(out.length()) + "）");
        } catch (Throwable e) {
            host.toast("读取文件失败：" + e);
        }
    }

    private String displayName(Uri u) {
        String name = "";
        try {
            Cursor cur = host.getContentResolver().query(u, null, null, null, null);
            if (cur != null) {
                int ci = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (cur.moveToFirst() && ci >= 0) name = cur.getString(ci);
                cur.close();
            }
        } catch (Throwable ignored) { }
        if (name == null || name.length() == 0) name = u.getLastPathSegment();
        if (name == null || name.length() == 0) name = "attachment.bin";
        int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        return name;
    }

    private void start() {
        if (busy) return;
        final String tag = tagE.getText().toString().trim();
        if (tag.length() == 0) { host.toast("先填版本标签"); return; }
        if (!tag.matches("[A-Za-z0-9._-]+")) { host.toast("标签只能字母、数字、- _ ."); return; }
        busy = true;
        submit.setText("创建 Release…");
        status.setText("正在建 Release " + tag + " …");
        GhApi.createRelease(full, tag, titleE.getText().toString().trim(), bodyE.getText().toString().trim(),
                new GhApi.ObjCb() {
                    public void ok(Map<String, Object> item, boolean fromCache) {
                        long id = Json.l(item, "id", 0);
                        if (id == 0) {
                            busy = false;
                            submit.setText("创建发布并上传");
                            status.setText("Release 创建返回异常：没有 id");
                            return;
                        }
                        uploadAll(id, 0);
                    }

                    public void fail(int code, String msg) {
                        if (code == 422) {
                            status.setText("tag " + tag + " 已存在，改为向已有发布追加附件 …");
                            GhApi.getReleaseByTag(full, tag, new GhApi.ObjCb() {
                                public void ok(Map<String, Object> item, boolean fromCache) {
                                    long id = Json.l(item, "id", 0);
                                    if (id == 0) {
                                        busy = false;
                                        submit.setText("创建发布并上传");
                                        status.setText("没查到 tag " + tag + " 对应的发布");
                                        return;
                                    }
                                    uploadAll(id, 0);
                                }

                                public void fail(int c2, String m2) {
                                    busy = false;
                                    submit.setText("创建发布并上传");
                                    status.setText("按 tag 查发布失败：" + m2);
                                }
                            });
                            return;
                        }
                        busy = false;
                        submit.setText("创建发布并上传");
                        String m = msg != null && msg.length() > 0 ? msg : ("HTTP " + code);
                        status.setText("建 Release 失败：" + m);
                        host.toast("建 Release 失败：" + m);
                    }
                });
    }

    private void uploadAll(final long releaseId, final int i) {
        if (i >= files.size()) {
            busy = false;
            submit.setText("创建发布并上传");
            status.setText("发布完成 · 附件 " + files.size() + " 个 · 回发布页可复制直链/直接安装");
            host.toast("发布完成");
            host.goBack();
            host.rebuild();
            return;
        }
        final File f = files.get(i);
        final int order = i + 1, count = files.size();
        final String head = "上传 " + order + "/" + count;
        submit.setText(head + "…");
        status.setText("正在上传 " + f.getName() + "（" + kb(f.length()) + "）…");
        GhApi.uploadAsset(full, releaseId, f, "", new com.macang.app.core.Http.Prog() {
            public void p(final long sent, final long total) {
                host.runOnUiThread(new Runnable() {
                    public void run() {
                        int pct = total > 0 ? (int) (sent * 100 / total) : 0;
                        submit.setText(head + " " + pct + "%");
                        status.setText("正在上传 " + f.getName() + "（" + kb(total) + "）· "
                                + pct + "% · 已送 " + kb(sent));
                    }
                });
            }
        }, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                if (r.ok()) {
                    uploadAll(releaseId, i + 1);
                } else {
                    busy = false;
                    submit.setText("创建发布并上传");
                    final String m0 = r.err.length() > 0 ? r.err : r.msg();
                    final String m = (m0 == null || m0.length() == 0) ? ("HTTP " + r.code) : m0;
                    final String hint = r.code == 422 ? "（同名附件已存在，换个文件名或删掉旧附件）" : "";
                    if (i == 0) {
                        // 一个附件都没传成：自动删掉刚建的空 Release，避免留下没有产物的 tag
                        status.setText("上传 " + f.getName() + " 失败：" + m + hint + "　·　正在回滚空发布…");
                        GhApi.deleteRelease(full, releaseId, new com.macang.app.core.Http.Cb() {
                            public void done(com.macang.app.core.Http.Resp r2) {
                                if (r2.ok()) {
                                    status.setText("上传失败：" + m + hint + "\n已回滚：刚建的空发布 " + releaseId + " 已删除，改好文件重新提交即可。");
                                    host.toast("上传失败，已回滚空发布");
                                } else {
                                    status.setText("上传失败：" + m + hint + "\n回滚没成功（HTTP " + r2.code
                                            + "），发布 " + releaseId + " 还挂在仓库里，需要手动删或重传。");
                                    host.toast("上传失败，回滚也未完成");
                                }
                            }
                        });
                    } else {
                        status.setText("第 " + order + " 个附件 " + f.getName() + " 失败：" + m + hint
                                + "\n前 " + i + " 个已上传成功，这一版没回滚；换文件名后重新提交会追加到同一发布。");
                        host.toast("上传失败：" + m);
                    }
                }
            }
        });
    }

    private static String kb(long b) {
        if (b <= 0) return "0 B";
        if (b < 1024) return b + " B";
        if (b < 1048576) return String.format(java.util.Locale.US, "%.1f KB", b / 1024.0);
        return String.format(java.util.Locale.US, "%.2f MB", b / 1048576.0);
    }
}
