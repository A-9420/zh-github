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
 * 通知三档：未读 / 全部 / 仅参与（原生，v6.12.31）。
 *
 * 定位到的缺陷：通知页只有「未读」一档，想看全部或只看参与的，就得 openWeb。
 * 正解：`GET /notifications?all=true` 与 `?participating=true` 两个参数本来就是现成的开关，
 * 这里做成页内三档切换，点哪档取哪档，行直达原生详情页。
 */
public class NotificationsAllPage extends Page {

    private static final int MODE_UNREAD = 0, MODE_ALL = 1, MODE_PART = 2;

    private int mode = MODE_UNREAD;
    private final List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean loaded = false, busy = false;
    private String err = "";

    public NotificationsAllPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "通知"; }

    public String subtitle() { return mode == MODE_UNREAD ? "未读" : (mode == MODE_ALL ? "全部" : "仅参与"); }

    public String path() { return "#/ghx/notifications/all"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); loaded = false; items.clear(); err = ""; host.rebuild(); }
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

        RowItem bar = new RowItem(c);
        bar.set("", "档位：" + (mode == MODE_UNREAD ? "未读" : (mode == MODE_ALL ? "全部" : "仅参与")),
                "点这里在 未读 → 全部 → 仅参与 之间切");
        bar.setIcon("bell");
        bar.right = "切换";
        bar.subLines(2);
        bar.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                mode = (mode + 1) % 3;
                loaded = false;
                items.clear();
                host.rebuild();
            }
        };
        GroupCard gb = new GroupCard(c);
        gb.title("", -1, false, false);
        gb.head.setVisibility(View.GONE);
        gb.add(bar);
        col.addView(gb, new LinearLayout.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, busy ? "正在取通知…" : (err.length() > 0 ? err
                : (items.size() + " 条" + (mode == MODE_UNREAD ? "未读" : "") + "通知")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        GroupCard g = new GroupCard(c);
        g.title("", -1, false, false);
        g.head.setVisibility(View.GONE);
        if (items.isEmpty()) {
            RowItem r = new RowItem(c);
            r.set("", busy ? "读取中…" : "这一档没有通知", mode == MODE_UNREAD ? "都读完了" : "接口返回空");
            r.setIcon("bell");
            r.arrow = false;
            r.subLines(2);
            g.add(r);
        }
        for (Map<String, Object> m : items) {
            final String id = Json.str(m, "id");
            String reason = Json.str(m, "reason");
            String subjectTitle = Json.str(Json.obj(m.get("subject")), "title");
            String subUrl = Json.str(Json.obj(m.get("subject")), "url");
            String repo = Json.str(Json.obj(m.get("repository")), "full_name");
            boolean unread = Json.bool(m, "unread", true);
            RowItem r = new RowItem(c);
            r.set("", (unread ? "● " : "") + subjectTitle, reason + (repo.length() > 0 ? "　·　" + repo : ""));
            r.setIcon("bell");
            r.right = "详情";
            r.subLines(2);
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.open(new NotifyDetailPage(host, id), false); }
            };
            g.add(r);
        }
        col.addView(g, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard ops = new GroupCard(c);
        ops.title("", -1, false, false);
        ops.head.setVisibility(View.GONE);
        RowItem all = new RowItem(c);
        all.set("", "全部标为已读", "POST /notifications 一次清零（未读档才有意义）");
        all.setIcon("check");
        all.right = "清零";
        all.subLines(2);
        all.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                host.confirm("全部标为已读？", "会把这个账号所有未读通知标为已读。", new Runnable() {
                    public void run() {
                        GhApi.markAllRead(new com.macang.app.core.Http.Cb() {
                            public void done(com.macang.app.core.Http.Resp r) {
                                host.toast(r.ok() ? "已全部标为已读" : "失败：" + GhApi.errText(r.code, r.msg()));
                                loaded = false;
                                host.rebuild();
                            }
                        });
                    }
                });
            }
        };
        ops.add(all);
        RowItem back = new RowItem(c);
        back.set("", "回到通知首页", "分组与按仓库聚合在那一页");
        back.setIcon("bell");
        back.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new NotifyPage(host), false); }
        };
        ops.add(back);
        col.addView(ops, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void load() {
        busy = true;
        err = "";
        boolean all = mode != MODE_UNREAD;
        boolean part = mode == MODE_PART;
        GhApi.notifications(all, part, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> l, boolean fromCache) {
                busy = false;
                loaded = true;
                items.clear();
                if (l != null) items.addAll(l);
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                loaded = true;
                err = "取通知失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
