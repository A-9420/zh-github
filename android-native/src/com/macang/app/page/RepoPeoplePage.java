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
 * 仓库收藏者 / 关注者列表（原生，v6.12.8）。
 *
 * 定位到的缺陷：仓库页只有一个「★N」数字，想知道「都是谁点的星、谁在 watch」
 * 只能去网页版；而这两个接口只是用户数组（login + 类型），原生列表完全够用。
 */
public class RepoPeoplePage extends Page {

    public static final String MODE_STARS = "stargazers";     // GET /repos/{full}/stargazers
    public static final String MODE_WATCH = "watchers";       // GET /repos/{full}/subscribers

    private final String full;
    private final String mode;
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";

    public RepoPeoplePage(NativeActivity h, String full, String mode) {
        super(h);
        this.full = full;
        this.mode = MODE_WATCH.equals(mode) ? MODE_WATCH : MODE_STARS;
    }

    public String title() { return MODE_WATCH.equals(mode) ? "关注者" : "收藏者"; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/" + mode; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); items.clear(); err = ""; load(); }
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
                : (items.size() == 0 ? (MODE_WATCH.equals(mode) ? "还没有人关注这个仓库的动态" : "还没有人星标")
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
                r.set("", who, ("Bot".equals(type) ? "机器人" : "用户")
                        + (MODE_WATCH.equals(mode) ? "　·　订阅了这个仓库的动态" : "　·　点了星标"));
                r.setIcon(MODE_WATCH.equals(mode) ? "bell" : "star");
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

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        GroupCard g2 = new GroupCard(c);
        g2.title("", -1, false, false);
        g2.head.setVisibility(View.GONE);
        RowItem web = new RowItem(c);
        web.set("", title() + "（全部，分页）", "每页 100 人，原生自己翻页，超过 100 人也能看全");
        web.setIcon("user");
        web.right = "全部";
        web.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new PeopleAllPage(host, "repo", full), false); }
        };
        g2.add(web);
        col.addView(g2, new LinearLayout.LayoutParams(-1, -2));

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
                err = "取" + title() + "失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        };
        if (MODE_WATCH.equals(mode)) GhApi.watchers(full, 1, cb); else GhApi.stargazers(full, 1, cb);
    }
}
