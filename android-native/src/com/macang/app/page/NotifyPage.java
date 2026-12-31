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
 * 通知（原生，v6.12.0）：GET /notifications 只取未读线程。
 * 点一行 = PATCH /notifications/threads/{id} 标已读并就地淡出；顶部可一次性「全部标已读」。
 * 需要时间线式聚合（全部/参与/提及）仍走网页版，这里只做「有没有事要处理」。
 */
public class NotifyPage extends Page {

    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";
    private int done = 0;
    private boolean all = false;          // v6.12.7：true=含已读历史
    // v6.12.8：按仓库分组的展开态（只存内存，默认全展开，不碰用户持久化）
    private final java.util.HashMap<String, Boolean> openRepos = new java.util.HashMap<String, Boolean>();

    public NotifyPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "通知"; }

    public String path() { return "#/ghx/notifications"; }

    public String subtitle() { return items.size() > 0 ? (all ? items.size() + " 条（含已读）" : items.size() + " 条未读") : ""; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { items.clear(); load(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, busy ? "正在取通知…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "没有未读通知" : "点一行看详情，在详情里决定标已读" + (done > 0 ? "（本次已处理 " + done + " 条）" : ""))));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.7：两档 —— 未读 / 全部（含已读历史）。原来只有「未读」，已读掉的线索想再翻一次没门。
        LinearLayout seg = new LinearLayout(c);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(-1, -2);
        segLp.topMargin = Ui.dpi(c, 10);
        TextView unreadBtn = Ui.button(c, th, all ? "未读" : "未读 ✓");
        unreadBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { all = false; items.clear(); err = ""; host.rebuild(); }
        });
        seg.addView(unreadBtn, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView allBtn = Ui.button(c, th, all ? "全部 ✓" : "全部");
        allBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { all = true; items.clear(); err = ""; host.rebuild(); }
        });
        LinearLayout.LayoutParams alp2 = new LinearLayout.LayoutParams(0, -2, 1f);
        alp2.leftMargin = Ui.dpi(c, 8);
        seg.addView(allBtn, alp2);
        col.addView(seg, segLp);

        // v6.12.8：改成「按仓库分组、可折叠」，并且修掉一个硬缺陷 ——
        // 原来整块列表挂在 `items.size() > 0 && !all` 里，切到「全部」档虽然把数据取回来了却一条都不渲染。
        if (items.size() > 0) {
            if (!all) {
                TextView allClear = Ui.button(c, th, "全部标为已读（" + items.size() + "）");
                allClear.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { markAll(); }
                });
                LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
                alp.topMargin = Ui.dpi(c, 10);
                col.addView(allClear, alp);
            }

            // 按仓库分组（LinkedHashMap 保住「最近一条在前」的组序）
            java.util.LinkedHashMap<String, List<Map<String, Object>>> groups =
                    new java.util.LinkedHashMap<String, List<Map<String, Object>>>();
            for (Map<String, Object> m : items) {
                String rn = Json.str(Json.obj(m.get("repository")), "full_name");
                if (rn.length() == 0) rn = "（不属于某个仓库）";
                List<Map<String, Object>> g2 = groups.get(rn);
                if (g2 == null) { g2 = new ArrayList<Map<String, Object>>(); groups.put(rn, g2); }
                g2.add(m);
            }
            col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
            for (final Map.Entry<String, List<Map<String, Object>>> en : groups.entrySet()) {
                final String rn = en.getKey();
                List<Map<String, Object>> list = en.getValue();
                final GroupCard g = new GroupCard(c);
                boolean open = openState(rn);        // 默认展开；用户点过的按记忆来
                g.title(rn, list.size(), true, open);
                g.head.onHead = new GroupCard.OnHead() {
                    public void onHead(int a) {
                        openRepos.put(rn, !openState(rn));
                        g.collapsed(!openState(rn));
                    }
                };
                g.collapsed(!open);
                for (final Map<String, Object> m : list) {
                    Map<String, Object> sub = Json.obj(m.get("subject"));
                    String subTitle = Json.str(sub, "title");
                    String type = Json.str(sub, "type");
                    String reason = reasonOf(Json.str(m, "reason"));
                    RowItem r = new RowItem(c);
                    r.set("", subTitle.length() > 0 ? subTitle : "（这条通知没有标题）",
                            (type.length() > 0 ? type : "通知") + "　·　" + reason);
                    r.setIcon("bell");
                    r.subLines(1);
                    r.right = all && Json.str(m, "last_read_at").length() > 0 ? "已读" : "详情";
                    r.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            // v6.12.6：先看再决定标已读（原来点一下就划过，线索直接没了）
                            String tid = Json.str(m, "id");
                            if (tid.length() == 0) { markOne(tid); return; }
                            host.open(new NotifyDetailPage(host, tid), false);
                        }
                    };
                    g.add(r);
                }
                LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, -2);
                glp.topMargin = Ui.dpi(c, 8);
                col.addView(g, glp);
            }
        }

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        final RowItem web = new RowItem(c);
        web.set("", "打开网页版通知", "全部 / 参与 / 提及 三档聚合在网页版");
        web.setIcon("bell");
        web.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.openWeb("#/ghx/notifications"); }
        };
        GroupCard g2 = new GroupCard(c);
        g2.title("", -1, false, false);
        g2.head.setVisibility(View.GONE);
        g2.add(web);
        col.addView(g2, new LinearLayout.LayoutParams(-1, -2));

        if (items.isEmpty() && !busy && err.length() == 0) load();
        return sv;
    }

    /** v6.12.6：从详情页回来（可能已标已读）重取一次，已读的那条不该还挂在列表里 */
    public void onShown() {
        items.clear();
        done = 0;
        err = "";
        load();
    }

    private boolean openState(String repo) {
        Boolean b = openRepos.get(repo);
        return b == null ? true : b.booleanValue();
    }

    private String reasonOf(String k) {
        if ("mention".equals(k)) return "有人 @ 你";
        if ("review_requested".equals(k)) return "请你 review";
        if ("assign".equals(k)) return "指派给你";
        if ("comment".equals(k)) return "有新评论";
        if ("subscribed".equals(k)) return "你关注的仓库有动静";
        if ("state_change".equals(k)) return "状态变化";
        if ("ci_activity".equals(k)) return "CI 有结果";
        return k.length() > 0 ? k : "通知";
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.notifications(all, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取通知失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private void markOne(String id) {
        if (id.length() == 0) return;
        GhApi.markThreadRead(id, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                if (r.ok()) {
                    done++;
                    load();                     // 重新拉未读，列表自然少一条
                    host.toast("已标已读");
                } else {
                    host.toast("标已读失败：" + GhApi.errText(r.code, r.msg()));
                }
            }
        });
    }

    private void markAll() {
        GhApi.markAllRead(new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                if (r.ok()) {
                    done += items.size();
                    items = new ArrayList<Map<String, Object>>();
                    host.toast("全部已标已读");
                    host.rebuild();
                } else {
                    host.toast("操作失败：" + GhApi.errText(r.code, r.msg()));
                }
            }
        });
    }
}
