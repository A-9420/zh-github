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
 * 在仓库里新建问题（原生，v6.12.5）。
 *
 * 定位到的缺陷：原生只有「看问题」，要提一条必须回网页版，而问题页的入口就在原生列表里 ——
 * 一条链断在最后一步。新建问题的真实载荷只有标题 + 正文（标签/受理人属可选项，先不做半套），
 * 提交后直接进刚建好的原生问题详情，形成闭环。
 */
public class NewIssuePage extends Page {

    private final String full;
    private EditText titleE, bodyE;
    private TextView status, submit;
    private boolean busy = false;

    public NewIssuePage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "新建问题"; }

    public String subtitle() { return full; }

    public String[] actions() { return new String[]{"theme"}; }

    public String path() { return "#/ghx/repo/" + full + "/newissue"; }

    /** v6.12.16：标题+正文存本机草稿，任一为空时只在正文有内容才存，避免攒空记录 */
    private void saveDraft() {
        if (titleE == null || bodyE == null) return;
        com.macang.app.core.Drafts.save(com.macang.app.core.Drafts.ISSUE, full,
                titleE.getText().toString(), bodyE.getText().toString());
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 8), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        col.addView(Ui.label(c, th, "标题（必填）"), new LinearLayout.LayoutParams(-1, -2));
        titleE = Ui.edit(c, th, "一句话说清问题");
        col.addView(titleE, new LinearLayout.LayoutParams(-1, -2));

        col.addView(Ui.label(c, th, "正文（可选，纯文本 / Markdown 源码）"), new LinearLayout.LayoutParams(-1, -2));
        bodyE = Ui.editMulti(c, th, "复现步骤、期望结果、实际结果", 6);
        // v6.12.16：断网 / 切页不丢稿
        com.macang.app.core.Drafts.D d0 =
                com.macang.app.core.Drafts.get(com.macang.app.core.Drafts.ISSUE, full);
        if (d0 != null) { titleE.setText(d0.title); bodyE.setText(d0.body); }
        android.text.TextWatcher dw = new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s2, int a, int b2, int d2) { }
            public void onTextChanged(CharSequence s2, int a, int b2, int d2) { }
            public void afterTextChanged(android.text.Editable e2) { saveDraft(); }
        };
        titleE.addTextChangedListener(dw);
        bodyE.addTextChangedListener(dw);
        col.addView(bodyE, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "提交"), new LinearLayout.LayoutParams(-1, -2));

        GroupCard tipCard = new GroupCard(c);
        tipCard.title("", -1, false, false);
        tipCard.head.setVisibility(View.GONE);
        RowItem t = new RowItem(c);
        t.set("", "提交后直接进问题详情", "标签 / 受理人 / 里程碑仍在网页版设置");
        t.setIcon("issue");
        t.arrow = false;
        tipCard.add(t);
        col.addView(tipCard, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 16), new LinearLayout.LayoutParams(1, Ui.dpi(c, 16)));
        submit = Ui.button(c, th, "创建问题");
        submit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { start(); }
        });
        col.addView(submit, new LinearLayout.LayoutParams(-1, -2));

        status = Ui.label(c, th, busy ? "正在提交…" : "");
        status.setTextColor(th.sub());
        col.addView(status, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void start() {
        if (busy) { host.toast("上一个请求还在跑"); return; }
        String title = titleE.getText().toString().trim();
        String body = bodyE.getText().toString();
        if (title.length() == 0) { host.toast("标题不能为空"); titleE.requestFocus(); return; }
        busy = true;
        submit.setText("提交中…");
        submit.setEnabled(false);
        status.setTextColor(th.sub());
        status.setText("正在创建问题…");
        GhApi.createIssue(full, title, body, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                busy = false;
                int num = Json.i(item, "number", 0);
                host.toast("已创建 #" + num);
                com.macang.app.core.Drafts.remove(com.macang.app.core.Drafts.ISSUE, full);
                host.goBack();
                if (num > 0) host.open(new IssuePage(host, full, num), false);
            }

            public void fail(int code, String msg) {
                busy = false;
                submit.setText("创建问题");
                submit.setEnabled(true);
                String t = "创建失败：" + GhApi.errText(code, msg);
                status.setTextColor(th.danger());
                status.setText(t);
                host.toast(t);
            }
        });
    }
}
