package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.core.Store;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.Map;

/** 我的（原生）：账号、设置、切号/退出、网页版入口、关于。 */
public class MinePage extends Page {

    private Map<String, Object> me;

    public MinePage(NativeActivity h) {
        super(h);
        tabRoot = true;
    }

    public String title() { return "我的"; }

    public String[] actions() { return new String[]{"theme"}; }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        String login = Json.str(me, "login");
        if (login.length() == 0) login = store.user();

        GroupCard acct = new GroupCard(c);
        acct.title("", -1, false, false);
        acct.head.setVisibility(View.GONE);
        RowItem who = new RowItem(c);
        who.set("👤", login.length() > 0 ? "@" + login : "未登录", me == null ? ""
                : (Json.str(me, "name").length() > 0 ? Json.str(me, "name") : "GitHub 账号"));
        who.arrow = false;
        acct.add(who);
        RowItem repoCnt = new RowItem(c);
        repoCnt.set("📚", "公开仓库", me == null ? "" : Json.i(me, "public_repos", 0) + " 个　·　私有 "
                + Json.i(me, "total_private_repos", 0) + " 个");
        repoCnt.arrow = false;
        acct.add(repoCnt);
        col.addView(acct, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "设置"), new LinearLayout.LayoutParams(-1, -2));

        GroupCard set = new GroupCard(c);
        set.title("", -1, false, false);
        set.head.setVisibility(View.GONE);
        RowItem s1 = new RowItem(c);
        s1.set("🎨", "外观与主题", "深色 / 强调色 / 字号 / 密度");
        s1.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new SettingsPage(host), false); }
        };
        set.add(s1);

        RowItem s2 = new RowItem(c);
        s2.set("🧹", "清理缓存", "清掉仓库与发布列表的本地快照（不影响令牌）");
        s2.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                store.clearCache();
                host.toast("缓存已清理");
            }
        };
        set.add(s2);

        RowItem s3 = new RowItem(c);
        s3.set("🌐", "打开网页版（全部功能）", "代码、提交、问题、合并、富文本编辑都在这里");
        s3.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.openWeb("#/"); }
        };
        set.add(s3);
        col.addView(set, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "账号"), new LinearLayout.LayoutParams(-1, -2));

        GroupCard acc = new GroupCard(c);
        acc.title("", -1, false, false);
        acc.head.setVisibility(View.GONE);
        RowItem a1 = new RowItem(c);
        a1.set("🔑", "切换账号 / 重新填令牌", "令牌只进 Android Keystore，不留明文");
        a1.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new LoginPage(host), true); }
        };
        acc.add(a1);
        RowItem a2 = new RowItem(c);
        a2.set("🚪", "退出登录", "清掉本机令牌与账号信息");
        a2.danger = true;
        a2.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { confirmLogout(); }
        };
        acc.add(a2);
        col.addView(acc, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        GroupCard about = new GroupCard(c);
        about.title("", -1, false, false);
        about.head.setVisibility(View.GONE);
        RowItem ab = new RowItem(c);
        ab.set("ℹ", "关于", "码仓 v" + ver() + " · 原生壳 v6 · 无第三方依赖");
        ab.arrow = false;
        about.add(ab);
        col.addView(about, new LinearLayout.LayoutParams(-1, -2));

        loadMe();
        return sv;
    }

    private String ver() {
        try {
            return host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "";
        }
    }

    private void confirmLogout() {
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(host);
        b.setTitle("退出登录？");
        b.setMessage("本机令牌与账号信息会被清除，仓库缓存保留。");
        b.setNegativeButton("取消", null);
        b.setPositiveButton("退出", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                store.logout();
                host.open(new LoginPage(host), true);
            }
        });
        b.show();
    }

    private void loadMe() {
        if (me != null) return;
        GhApi.me(new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                me = item;
                String login = Json.str(item, "login");
                if (login.length() > 0) {
                    store.set(Store.K_USER, login);
                    store.set(Store.K_AVATAR, Json.str(item, "avatar_url"));
                }
                if (!fromCache) host.rebuild();
            }

            public void fail(int code, String msg) { }
        });
    }
}
