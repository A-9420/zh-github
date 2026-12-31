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
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 关注的人 / 粉丝列表（原生，v6.12.6）。
 *
 * 定位到的缺陷：UserPage 只有「打开网页版主页」—— 想知道「这人关注了谁」「谁关注他」
 * 必须开网页版。这两个接口只是用户数组（login + 头像地址 + 类型），原生列表完全够用。
 */
public class FollowPage extends Page {

    public static final String MODE_FOLLOWING = "following";
    public static final String MODE_FOLLOWERS = "followers";

    private final String login;
    private final String mode;
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";

    public FollowPage(NativeActivity h, String login, String mode) {
        super(h);
        this.login = login == null ? "" : login;
        this.mode = MODE_FOLLOWERS.equals(mode) ? MODE_FOLLOWERS : MODE_FOLLOWING;
    }

    public String title() { return MODE_FOLLOWERS.equals(mode) ? "粉丝" : "关注的人"; }

    public String subtitle() { return login; }

    public String path() { return "#/ghx/user/" + login + "/" + mode; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); items.clear(); err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, busy ? "正在取列表…" : (err.length() > 0 ? err
                : (items.size() == 0 ? (MODE_FOLLOWERS.equals(mode) ? "还没有人关注他" : "他还没关注别人")
                : items.size() + " 人 · 点一个进他的主页")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard g = new GroupCard(c);
            g.title(title(), items.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : items) {
                final String who = Json.str(m, "login");
                String type = Json.str(m, "type");
                RowItem r = new RowItem(c);
                r.set("", who, ("Bot".equals(type) ? "机器人" : "用户") + "　·　" + who);
                r.setIcon("user");
                r.right = "主页";
                r.subLines(1);
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (who.length() == 0) return;
                        host.open(new UserPage(host, who), false);
                    }
                };
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        if (items.isEmpty() && !busy && autoLoad("b1")) load();
        return sv;
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.ListCb cb = new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取列表失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        };
        if (MODE_FOLLOWERS.equals(mode)) GhApi.followers(login, cb); else GhApi.following(login, cb);
    }
}
