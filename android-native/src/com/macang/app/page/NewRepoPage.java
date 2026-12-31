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

import java.util.Map;

/**
 * 新建仓库（原生）：名称 / 简介 / 私有 / 初始化 README → POST /user/repos。
 * 这是顶栏「＋新建」的原生落点（v6.0.x 之前只能跳网页版）。
 * 失败信息原样回显 GitHub 的 message（例如名字重复、令牌权限不足），不吞错。
 */
public class NewRepoPage extends Page {

    private EditText nameE, descE;
    private TextView status, submit;
    private boolean priv = true, autoInit = true;
    private boolean busy = false;

    public NewRepoPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "新建仓库"; }

    public String subtitle() { return "建在云端，随时同步"; }

    public String[] actions() { return new String[]{"theme"}; }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 8), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        col.addView(Ui.label(c, th, "仓库名（只允许字母、数字、- _ .）"), new LinearLayout.LayoutParams(-1, -2));
        nameE = Ui.edit(c, th, "例如 macang-demo");
        col.addView(nameE, new LinearLayout.LayoutParams(-1, -2));

        col.addView(Ui.label(c, th, "简介（可选）"), new LinearLayout.LayoutParams(-1, -2));
        descE = Ui.editMulti(c, th, "一句话说明这个仓库做什么", 2);
        col.addView(descE, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));

        GroupCard opts = new GroupCard(c);
        opts.title("选项", -1, false, false);
        opts.head.setVisibility(View.GONE);

        final RowItem rPriv = new RowItem(c);
        rPriv.set("", "私有仓库", "只有你能看到（团队协作请先建组织仓库）");
        rPriv.setIcon("lock");
        rPriv.right = "开";
        rPriv.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                priv = !priv;
                it.right = priv ? "开" : "关";
                it.setIcon(priv ? "lock" : "folder");
                it.invalidate();
            }
        };
        opts.add(rPriv);

        final RowItem rInit = new RowItem(c);
        rInit.set("", "初始化 README", "建仓同时生成 README，省一次首次提交");
        rInit.setIcon("check");
        rInit.right = "开";
        rInit.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                autoInit = !autoInit;
                it.right = autoInit ? "开" : "关";
                it.setIcon(autoInit ? "check" : "close");
                it.invalidate();
            }
        };
        opts.add(rInit);
        col.addView(opts, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 16), new LinearLayout.LayoutParams(1, Ui.dpi(c, 16)));
        submit = Ui.button(c, th, "创建仓库");
        submit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { doCreate(); }
        });
        col.addView(submit, new LinearLayout.LayoutParams(-1, -2));

        status = Ui.label(c, th, "");
        status.setTextColor(th.sub());
        col.addView(status, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void doCreate() {
        if (busy) return;
        final String name = nameE.getText().toString().trim();
        final String desc = descE.getText().toString().trim();
        if (name.length() == 0) { toast("先填仓库名"); return; }
        if (!name.matches("[A-Za-z0-9._-]+")) {
            toast("仓库名只能是字母、数字、- _ .");
            return;
        }
        busy = true;
        submit.setText("创建中…");
        status.setText("正在向 GitHub 发送请求…");
        GhApi.createRepo(name, desc, priv, autoInit, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                busy = false;
                submit.setText("创建仓库");
                String full = Json.str(item, "full_name");
                if (full.length() == 0) full = (store.user().length() > 0 ? store.user() : "?") + "/" + name;
                status.setText("已创建 " + full);
                host.toast("已创建 " + full);
                store.clearCache();                    // 仓库列表快照作废，回首页立即能看到新仓
                host.open(new RepoPage(host, full), false);
            }

            public void fail(int code, String msg) {
                busy = false;
                submit.setText("创建仓库");
                String m = (msg != null && msg.length() > 0) ? msg : ("HTTP " + code);
                status.setText("创建失败：" + m);
                host.toast("创建失败：" + m);
            }
        });
    }

    private void toast(String s) { host.toast(s); }
}
