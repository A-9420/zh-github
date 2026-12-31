package com.macang.app.page;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.InputType;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.core.Secret;
import com.macang.app.core.Store;
import com.macang.app.net.GhApi;
import com.macang.app.ui.Ui;

import java.util.Map;

/** 登录（原生）：粘贴 GitHub PAT → 校验 /user → 存入 Android Keystore。 */
public class LoginPage extends Page {

    private EditText input;
    /** v6.12.28：令牌默认掩码显示，可临时切明文；掩码只影响显示，不影响实际取值 */
    private boolean masked = true;

    public LoginPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "登录"; }

    public boolean showBack() { return false; }

    public boolean isTabRoot() { return true; }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 20), Ui.dpi(c, 26), Ui.dpi(c, 20), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        TextView t = new TextView(c);
        t.setText("码仓 v" + ver());
        t.setTextSize(th.fontSp() + 8);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextColor(th.text());
        col.addView(t, new LinearLayout.LayoutParams(-1, -2));

        TextView s = new TextView(c);
        s.setText("用一个 GitHub 个人访问令牌登录。令牌只进 Android Keystore（AES-256-GCM），不落明文、不进日志。");
        s.setTextSize(th.fontSp() - 2);
        s.setTextColor(th.sub());
        s.setPadding(0, Ui.dpi(c, 8), 0, Ui.dpi(c, 18));
        col.addView(s, new LinearLayout.LayoutParams(-1, -2));

        input = new EditText(c);
        input.setHint("ghp_… 或 github_pat_…");
        input.setTextSize(th.fontSp());
        input.setTextColor(th.text());
        input.setHintTextColor(th.faint());
        // 令牌框输入类型仍按普通文本（不要用密码 inputType：安全键盘会挡住粘贴）；
        // v6.12.28 起显示层用 PasswordTransformationMethod 掩码，可一键切明文，与输入类型无关
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSingleLine(true);
        input.setBackground(Ui.round(th.card(), 10, th.line(), 0.8f, c));
        input.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 10));
        input.setTransformationMethod(PasswordTransformationMethod.getInstance());
        col.addView(input, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.28：一行两个工具键 —— 粘贴（读剪贴板，省掉手工两段拼接）、掩码/明文（核对令牌用）
        LinearLayout tools = new LinearLayout(c);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setPadding(0, Ui.dpi(c, 8), 0, 0);

        TextView paste = new TextView(c);
        paste.setText("粘贴");
        paste.setGravity(Gravity.CENTER);
        paste.setTextSize(th.fontSp() - 2);
        paste.setTextColor(th.accent());
        paste.setBackground(Ui.round(th.card(), 8, th.line(), 0.8f, c));
        paste.setPadding(Ui.dpi(c, 10), Ui.dpi(c, 8), Ui.dpi(c, 10), Ui.dpi(c, 8));
        paste.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { doPaste(); }
        });
        tools.addView(paste, new LinearLayout.LayoutParams(-2, -2));

        final TextView eye = new TextView(c);
        eye.setText(masked ? "显示明文" : "改为掩码");
        eye.setGravity(Gravity.CENTER);
        eye.setTextSize(th.fontSp() - 2);
        eye.setTextColor(th.sub());
        eye.setBackground(Ui.round(th.card(), 8, th.line(), 0.8f, c));
        eye.setPadding(Ui.dpi(c, 10), Ui.dpi(c, 8), Ui.dpi(c, 10), Ui.dpi(c, 8));
        LinearLayout.LayoutParams eyeLp = new LinearLayout.LayoutParams(-2, -2);
        eyeLp.leftMargin = Ui.dpi(c, 10);
        eye.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                masked = !masked;
                input.setTransformationMethod(masked
                        ? PasswordTransformationMethod.getInstance()
                        : HideReturnsTransformationMethod.getInstance());
                eye.setText(masked ? "显示明文" : "改为掩码");
                try { input.setSelection(input.getText().length()); } catch (Throwable ignored) { }
            }
        });
        tools.addView(eye, eyeLp);
        col.addView(tools, new LinearLayout.LayoutParams(-1, -2));

        TextView btn = new TextView(c);
        btn.setText("登录");
        btn.setGravity(Gravity.CENTER);
        btn.setTextSize(th.fontSp());
        btn.setTextColor(0xFFFFFFFF);
        btn.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        btn.setBackground(Ui.round(th.accent(), 10, c));
        btn.setPadding(0, Ui.dpi(c, 13), 0, Ui.dpi(c, 13));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.topMargin = Ui.dpi(c, 16);
        btn.setLayoutParams(bl);
        btn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { doLogin(); }
        });
        col.addView(btn, bl);

        TextView tip = new TextView(c);
        tip.setText("需要哪些权限：repo（读写仓库）、read:user（读取账号信息）。不想给这么多，只读浏览也可以。");
        tip.setTextSize(th.fontSp() - 3);
        tip.setTextColor(th.faint());
        tip.setPadding(0, Ui.dpi(c, 18), 0, 0);
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (store.logged()) {
            input.setText("");
            input.setHint("已登录，粘贴新令牌可切换账号");
            TextView cur = new TextView(c);
            cur.setText("当前账号：" + (store.user().length() > 0 ? "@" + store.user() : "（已登录）"));
            cur.setTextSize(th.fontSp() - 2);
            cur.setTextColor(th.accent());
            cur.setPadding(0, Ui.dpi(c, 12), 0, 0);
            col.addView(cur, new LinearLayout.LayoutParams(-1, -2));
        }
        return sv;
    }

    /** v6.12.28：从剪贴板取令牌；只读一次、不做任何持久化，粘贴后仍可切掩码核对 */
    private void doPaste() {
        try {
            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) { host.toast("剪贴板是空的"); return; }
            ClipData cd = cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) { host.toast("剪贴板是空的"); return; }
            CharSequence cs = cd.getItemAt(0).coerceToText(host);
            String s = cs == null ? "" : cs.toString().trim();
            if (s.length() == 0) { host.toast("剪贴板是空的"); return; }
            // 令牌里不会出现空白，复制时带的换行/空格先清掉
            s = s.replaceAll("\\s+", "");
            input.setText(s);
            try { input.setSelection(input.getText().length()); } catch (Throwable ignored) { }
            host.toast("已粘贴 " + s.length() + " 个字符");
        } catch (Throwable e) {
            host.toast("读取剪贴板失败：" + e);
        }
    }

    private String ver() {
        try {
            return host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "";
        }
    }

    private void doLogin() {
        final String tk = input.getText().toString().trim();
        if (tk.length() < 8) {
            host.toast("令牌看起来不完整");
            return;
        }
        host.toast("校验中…");
        // 校验：直接用这个令牌打 /user（不能先存再用，避免存错令牌）
        com.macang.app.core.Http.get(GhApi.API + "/user", tk, 20000, new com.macang.app.core.Http.Cb() {
            public void done(final com.macang.app.core.Http.Resp r) {
                if (!r.ok()) {
                    host.runOnUiThread(new Runnable() {
                        public void run() {
                            host.toast(r.code == 401 ? "令牌无效或已过期" : "校验失败：" + r.msg());
                        }
                    });
                    return;
                }
                Map<String, Object> u = Json.obj(Json.parse(r.body));
                final String login = Json.str(u, "login");
                Secret.put("gh_token", tk);
                store.set(Store.K_USER, login);
                store.set(Store.K_AVATAR, Json.str(u, "avatar_url"));
                store.clearCache();
                host.runOnUiThread(new Runnable() {
                    public void run() {
                        host.toast("已登录 @" + login);
                        host.switchTab(0);
                    }
                });
            }
        });
    }
}
