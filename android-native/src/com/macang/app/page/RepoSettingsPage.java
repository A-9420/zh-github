package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.EditText;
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
import java.util.Map;

/**
 * 仓库设置（原生，v6.12.3）。
 *
 * 定位到的缺陷：仓库页「设置」行一直 openWeb —— 想改个简介、切成公开、换默认分支、归档旧仓库，
 * 都得等 WebView 起来进 H5 设置页。而 GitHub 的 PATCH /repos/{full} 就是四个字段，
 * 原生表单完全够：描述、可见性、默认分支、归档（危险操作单独一块，不跟保存按钮挤一起）。
 * 删除仓库这种不可逆动作不在这里做（永久留网页版，避免误触）。
 */
public class RepoSettingsPage extends Page {

    private final String full;
    private Map<String, Object> repo;
    private EditText descE, branchE;
    private TextView status, save;
    private boolean priv = false, archived = false;
    private boolean busy = false;
    private String err = "";
    private String note = "";        // 保存结果提示（rebuild 后仍要显示，所以存字段而不是写控件）

    public RepoSettingsPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "仓库设置"; }

    public String subtitle() { return full; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public String path() { return "#/ghx/repo/" + full + "/settings"; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); repo = null; err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 8), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (repo == null) {
            if (err.length() == 0 && !busy && autoLoad("b1")) load();
            TextView tip = Ui.label(c, th, err.length() > 0 ? err : "正在取仓库设置…");
            tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
            col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
            if (err.length() > 0) {
                TextView b = Ui.button(c, th, "再试一次");
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { repo = null; err = ""; host.rebuild(); }
                });
                col.addView(b, new LinearLayout.LayoutParams(-1, Ui.dpi(c, 52)));
            }
            return sv;
        }

        priv = Json.bool(repo, "private", false);
        archived = Json.bool(repo, "archived", false);

        col.addView(Ui.label(c, th, "简介"), new LinearLayout.LayoutParams(-1, -2));
        descE = Ui.editMulti(c, th, "一句话说明这个仓库做什么", 2);
        descE.setText(Json.str(repo, "description"));
        col.addView(descE, new LinearLayout.LayoutParams(-1, -2));

        col.addView(Ui.label(c, th, "默认分支"), new LinearLayout.LayoutParams(-1, -2));
        branchE = Ui.edit(c, th, "例如 main");
        branchE.setText(Json.str(repo, "default_branch", "main"));
        col.addView(branchE, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard opts = new GroupCard(c);
        opts.title("可见性", -1, false, false);
        opts.head.setVisibility(View.GONE);

        final RowItem rPriv = new RowItem(c);
        rPriv.set("", "私有仓库", priv ? "现在是私有：只有你和协作者能看到" : "现在公开：所有人都能看到");
        rPriv.setIcon(priv ? "lock" : "globe");
        rPriv.right = priv ? "开" : "关";
        rPriv.divider = false;
        rPriv.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                priv = !priv;
                it.right = priv ? "开" : "关";
                it.setIcon(priv ? "lock" : "globe");
                it.title = "私有仓库";
                it.sub = priv ? "现在是私有：只有你和协作者能看到" : "现在公开：所有人都能看到";
                it.invalidate();
            }
        };
        opts.add(rPriv);
        col.addView(opts, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 16), new LinearLayout.LayoutParams(1, Ui.dpi(c, 16)));
        save = Ui.button(c, th, busy ? "提交中…" : "保存设置");
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { doSave(false); }
        });
        col.addView(save, new LinearLayout.LayoutParams(-1, -2));

        status = Ui.label(c, th, note.length() > 0 ? note
                : "保存只改你动过的字段：描述、默认分支、可见性。");
        status.setTextColor(note.startsWith("保存失败") ? th.danger() : th.sub());
        col.addView(status, new LinearLayout.LayoutParams(-1, -2));

        // 危险区：归档（不可逆的操作不放在保存按钮附近）
        col.addView(GroupCard.spacer(c, 20), new LinearLayout.LayoutParams(1, Ui.dpi(c, 20)));
        col.addView(GroupCard.section(c, "危险区"), new LinearLayout.LayoutParams(-1, -2));
        GroupCard danger = new GroupCard(c);
        danger.title("", -1, false, false);
        danger.head.setVisibility(View.GONE);
        final RowItem arch = new RowItem(c);
        arch.set("", archived ? "取消归档" : "归档仓库",
                archived ? "仓库现在是只读，取消归档后才能提交" : "归档后整个仓库变只读（可再取消）");
        arch.setIcon("archive");
        arch.right = archived ? "取消" : "归档";
        arch.divider = false;
        arch.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { doSave(true); }
        };
        danger.add(arch);
        col.addView(danger, new LinearLayout.LayoutParams(-1, -2));

        RowItem del = new RowItem(c);
        del.set("", "删除仓库（危险区）", "不可恢复 · 原生实现，需手输完整仓库名二次确认");
        del.setIcon("close");
        del.danger = true;
        del.arrow = true;
        del.subLines(1);
        del.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new RepoDangerPage(host, full), false); }
        };
        GroupCard delCard = new GroupCard(c);
        delCard.title("", -1, false, false);
        delCard.head.setVisibility(View.GONE);
        delCard.add(del);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.topMargin = Ui.dpi(c, 12);
        col.addView(delCard, dlp);
        return sv;
    }

    private void load() {
        busy = true;
        GhApi.repo(full, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                busy = false;
                repo = item;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取仓库设置失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    /** archiveOnly=true 时只翻 archived 一位，不顺手把描述/分支一起提交 */
    private void doSave(final boolean archiveOnly) {
        if (busy) return;
        Map<String, Object> f = new LinkedHashMap<String, Object>();
        if (archiveOnly) {
            f.put("archived", !archived);
        } else {
            String desc = descE.getText().toString().trim();
            String br = branchE.getText().toString().trim();
            if (br.length() == 0) { toast("默认分支不能为空"); return; }
            f.put("description", desc);
            f.put("default_branch", br);
            f.put("private", priv);
        }
        busy = true;
        note = "正在向 GitHub 提交…";
        host.rebuild();
        GhApi.patchRepo(full, f, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                busy = false;
                repo = item;
                note = archiveOnly ? "归档状态已更新" : "设置已保存";
                host.rebuild();
                host.toast(note);
            }

            public void fail(int code, String msg) {
                busy = false;
                note = "保存失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private void toast(String s) { host.toast(s); }
}
