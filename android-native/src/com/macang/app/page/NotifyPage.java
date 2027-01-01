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
    // v6.12.15：只我参与（participating=true 由接口下发；/notifications 没有 assigned 参数）
    private boolean onlyMine = false;
    // v6.12.8：按仓库分组的展开态（只存内存，默认全展开，不碰用户持久化）
    private final java.util.HashMap<String, Boolean> openRepos = new java.util.HashMap<String, Boolean>();
    // v6.12.11：分组里就地展开「整仓开关」，不用为静音一个仓库再进详情页
    private final java.util.HashMap<String, Boolean> actOpen = new java.util.HashMap<String, Boolean>();
    private final java.util.HashMap<String, String> rpState = new java.util.HashMap<String, String>();
    private final java.util.HashSet<String> rpBusy = new java.util.HashSet<String>();

    public NotifyPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "通知"; }

    public String path() { return "#/ghx/notifications"; }

    public String subtitle() {
        if (items.isEmpty()) return "";
        return items.size() + " 条" + (all ? "（含已读）" : "未读") + (onlyMine ? " · 只我参与" : "");
    }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); items.clear(); load(); }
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
        // v6.12.34：首次取数时先出骨架
        if (busy && items.isEmpty()) col.addView(com.macang.app.ui.Skeleton.list(c, th, 5),
                new LinearLayout.LayoutParams(-1, -2));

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
        TextView mineBtn = Ui.button(c, th, onlyMine ? "只我参与 ✓" : "只我参与");
        mineBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onlyMine = !onlyMine;
                items.clear();
                err = "";
                host.rebuild();
            }
        });
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, -2, 1f);
        mlp.leftMargin = Ui.dpi(c, 8);
        seg.addView(mineBtn, mlp);
        col.addView(seg, segLp);

        // v6.12.15：指派档 —— 通知接口没有 assigned 过滤，只能走议题搜索语义，所以这里给入口不给假档位
        RowItem asg = new RowItem(c);
        asg.set("", "指派给我的议题", "/notifications 没有「指派」过滤参数，这档只有议题接口能给（?filter=assigned）");
        asg.setIcon("user");
        asg.right = "去看";
        asg.subLines(2);
        asg.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new MyIssuesPage(host, "assigned"), false); }
        };
        GroupCard asgG = new GroupCard(c);
        asgG.title("", -1, false, false);
        asgG.head.setVisibility(View.GONE);
        asgG.add(asg);
        LinearLayout.LayoutParams asgLp = new LinearLayout.LayoutParams(-1, -2);
        asgLp.topMargin = Ui.dpi(c, 8);
        col.addView(asgG, asgLp);

        // v6.12.8：改成「按仓库分组、可折叠」，并且修掉一个硬缺陷 ——
        // 原来整块列表挂在 `items.size() > 0 && !all` 里，切到「全部」档虽然把数据取回来了却一条都不渲染。
        if (items.size() > 0) {
            if (!all) {
                TextView allClear = Ui.button(c, th, confirmAll
                        ? "再点一次确认全部标已读（" + items.size() + "）· 不可撤销"
                        : "全部标为已读（" + items.size() + "）");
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
                // v6.12.11：整仓开关（分组内展开）。仓库名可能是占位串，那就别给开关
                if (!rn.startsWith("（")) {
                    final RowItem acRow = new RowItem(c);
                    boolean acOn = actOpen.get(rn) != null && actOpen.get(rn).booleanValue();
                    String st = rpState.get(rn);
                    acRow.set("", "这个仓库的通知设置",
                            st == null ? "展开可静音整仓 / 退订整仓" : ("当前：" + st));
                    acRow.setIcon("org");
                    acRow.right = acOn ? "收起" : "整仓";
                    acRow.divider = !acOn;
                    acRow.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            boolean on = actOpen.get(rn) != null && actOpen.get(rn).booleanValue();
                            actOpen.put(rn, !on);
                            if (!on && rpState.get(rn) == null) loadRepoState(rn);
                            host.rebuild();
                        }
                    };
                    g.add(acRow);
                    if (acOn) {
                        RowItem mute = new RowItem(c);
                        mute.set("", "静音整个仓库", "这个仓库的通知都不再推（订阅关系保留）");
                        mute.setIcon("bell");
                        mute.right = rpBusy.contains(rn) ? "处理中" : "静音";
                        mute.subLines(1);
                        mute.onRow = new RowItem.OnRow() {
                            public void onRow(RowItem it) { repoMute(rn, true); }
                        };
                        g.add(mute);
                        RowItem unmute = new RowItem(c);
                        unmute.set("", "取消整仓静音", "恢复这个仓库的通知提醒");
                        unmute.setIcon("bell");
                        unmute.right = rpBusy.contains(rn) ? "处理中" : "恢复";
                        unmute.subLines(1);
                        unmute.onRow = new RowItem.OnRow() {
                            public void onRow(RowItem it) { repoMute(rn, false); }
                        };
                        g.add(unmute);
                        RowItem unsub = new RowItem(c);
                        unsub.set("", "退订整个仓库", "彻底不看这个仓库的动静");
                        unsub.setIcon("close");
                        unsub.danger = true;
                        unsub.right = rpBusy.contains(rn) ? "处理中" : "退订";
                        unsub.subLines(1);
                        unsub.onRow = new RowItem.OnRow() {
                            public void onRow(RowItem it) { repoUnsub(rn); }
                        };
                        g.add(unsub);
                        RowItem redetail = new RowItem(c);
                        redetail.set("", "重新读整仓状态", "刚在别处改过就点这里");
                        redetail.setIcon("refresh");
                        redetail.right = "重读";
                        redetail.subLines(1);
                        redetail.divider = false;
                        redetail.onRow = new RowItem.OnRow() {
                            public void onRow(RowItem it) { rpState.remove(rn); loadRepoState(rn); }
                        };
                        g.add(redetail);
                    }
                }

                LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, -2);
                glp.topMargin = Ui.dpi(c, 8);
                col.addView(g, glp);
            }
        }

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        final RowItem web = new RowItem(c);
        web.set("", "全部 / 仅参与 两档", "原生三档切换：未读 → 全部 → 仅参与");
        web.setIcon("bell");
        web.right = "切换";
        web.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new NotificationsAllPage(host), false); }
        };
        GroupCard g2 = new GroupCard(c);
        g2.title("", -1, false, false);
        g2.head.setVisibility(View.GONE);
        g2.add(web);
        col.addView(g2, new LinearLayout.LayoutParams(-1, -2));

        if (items.isEmpty() && !busy && err.length() == 0 && autoLoad("b1")) load();
        return sv;
    }

    /** v6.12.6：从详情页回来（可能已标已读）重取一次，已读的那条不该还挂在列表里 */
    public void onShown() {
        items.clear();
        done = 0;
        err = "";
        load();
    }

    /** v6.12.11：读整仓订阅状态（200 有对象 / 404 没订阅过），只写一句人话进 rpState */
    private void loadRepoState(final String repo) {
        if (rpBusy.contains(repo)) return;
        rpBusy.add(repo);
        rpState.put(repo, "读取中…");
        host.rebuild();
        GhApi.subscription(repo, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                rpBusy.remove(repo);
                if (r.ok()) {
                    Map<String, Object> o = Json.obj(Json.parse(r.body));
                    boolean sub = Json.bool(o, "subscribed", false);
                    boolean ign = Json.bool(o, "ignored", false);
                    rpState.put(repo, ign ? "已静音" : (sub ? "已订阅" : "未订阅"));
                } else if (r.code == 404) {
                    rpState.put(repo, "未订阅");
                } else {
                    rpState.put(repo, "状态未知（" + GhApi.errText(r.code, r.msg()) + "）");
                }
                host.rebuild();
            }
        });
    }

    /** v6.12.11：整仓静音 / 取消静音 */
    private void repoMute(final String repo, final boolean want) {
        if (rpBusy.contains(repo)) { host.toast("上一请求还在跑"); return; }
        rpBusy.add(repo);
        host.rebuild();
        GhApi.muteRepo(repo, want, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                rpBusy.remove(repo);
                if (r.ok()) {
                    rpState.put(repo, want ? "已静音" : "已订阅");
                    host.toast(want ? "已静音整个仓库" : "已恢复这个仓库的提醒");
                } else {
                    host.toast((want ? "静音失败：" : "恢复失败：") + GhApi.errText(r.code, r.msg()));
                    if (r.code == 404) rpState.put(repo, "未订阅");
                }
                host.rebuild();
            }
        });
    }

    /** v6.12.11：退订整仓（204 / 404 都算成功），成功后顺手把这个仓库的通知从列表拿掉 */
    private void repoUnsub(final String repo) {
        if (rpBusy.contains(repo)) { host.toast("上一请求还在跑"); return; }
        rpBusy.add(repo);
        host.rebuild();
        GhApi.unsubscribeRepo(repo, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                rpBusy.remove(repo);
                if (r.ok() || r.code == 404) {
                    rpState.put(repo, "未订阅");
                    List<Map<String, Object>> keep = new ArrayList<Map<String, Object>>();
                    for (Map<String, Object> m : items) {
                        if (!repo.equals(Json.str(Json.obj(m.get("repository")), "full_name"))) keep.add(m);
                    }
                    items = keep;
                    host.toast("已退订：" + repo);
                } else {
                    host.toast("退订失败：" + GhApi.errText(r.code, r.msg()));
                }
                host.rebuild();
            }
        });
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
        GhApi.notifications(all, onlyMine, new GhApi.ListCb() {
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

    /** v6.12.17：二次确认。全部标已读在 GitHub 侧没有撤销接口，误点只能逐条重开 */
    private boolean confirmAll = false;

    private void markAll() {
        if (!confirmAll) {
            confirmAll = true;
            host.toast("再点一次确认：全部标已读后无法撤销");
            host.rebuild();
            return;
        }
        confirmAll = false;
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
