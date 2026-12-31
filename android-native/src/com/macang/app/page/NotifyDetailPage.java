package com.macang.app.page;

import android.content.ClipboardManager;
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

import java.util.Map;

/**
 * 通知线程详情（原生，v6.12.6）。
 *
 * 定位到的缺陷：v6.12.0 的 NotifyPage 把「点一行」和「标已读」绑成同一个动作 ——
 * 想先看清是哪条问题被 @ 了，行已经被划掉了，而且通知本身没有落点（要看得回网页版）。
 * 本页把两件事拆开：先看（标题 / 类型 / 仓库 / 原因 / 更新时刻），再决定标已读或进实体页。
 */
public class NotifyDetailPage extends Page {

    private final String id;
    private Map<String, Object> data;
    private boolean busy = false, readBusy = false;
    private String err = "";
    private boolean readDone = false;
    // v6.12.12：GraphQL 标记「已完成」的状态（与已读分开，done 才是真去掉）
    private boolean doneDone = false, doneBusy = false;
    // v6.12.9：线程订阅状态（GET /notifications/threads/{id}/subscription）
    private boolean subKnown = false, subBusy = false, subscribed = false, ignored = false;
    // v6.12.10：仓库级通知（静音整仓 / 退订整仓）—— 单条线程之外的另一层开关
    private boolean rpKnown = false, rpBusy = false, rpSub = false, rpIgnored = false;
    // v6.12.16：单条线程订阅（PUT/DELETE /notifications/threads/{id}/subscription）
    private boolean thBusy = false;
    private String thNote = "";
    // v6.12.20：线程内直接回复（不必先跳实体页再滚到底下的评论框）
    private boolean repBusy = false, replied = false;

    public NotifyDetailPage(NativeActivity h, String id) {
        super(h);
        this.id = id == null ? "" : id;
    }

    public String title() { return "通知详情"; }

    public String subtitle() { return id.length() > 10 ? id.substring(0, 10) : id; }

    public String path() { return "#/ghx/notifications/" + id; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); data = null; err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (data == null) {
            if (!busy && autoLoad("b1")) load();
            TextView tip = Ui.label(c, th, err.length() > 0 ? err : "正在取通知…");
            tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
            col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
            return sv;
        }

        Map<String, Object> sub = Json.obj(data.get("subject"));
        Map<String, Object> rep = Json.obj(data.get("repository"));
        final String full = Json.str(rep, "full_name");
        String title = Json.str(sub, "title");
        String type = Json.str(sub, "type");
        String reason = reasonOf(Json.str(data, "reason"));
        String updated = Json.str(data, "updated_at");
        String lastRead = Json.str(data, "last_read_at");
        final int num = parseNum(Json.str(sub, "url"));

        GroupCard info = new GroupCard(c);
        info.title("", -1, false, false);
        info.head.setVisibility(View.GONE);
        RowItem t = new RowItem(c);
        t.set("", title.length() > 0 ? title : "（无标题通知）",
                full + (type.length() > 0 ? "　·　" + typeCn(type) : "") + (num > 0 ? "　·　#" + num : ""));
        t.setIcon(iconOf(type));
        t.arrow = false;
        t.subLines(2);
        info.add(t);

        RowItem r = new RowItem(c);
        r.set("", "为什么通知你", reason);
        r.setIcon("bell");
        r.arrow = false;
        info.add(r);

        RowItem tm = new RowItem(c);
        tm.set("", "时间", (updated.length() >= 16 ? updated.substring(0, 16).replace('T', ' ') : "")
                + (lastRead.length() >= 10 ? "　·　上次读 " + lastRead.substring(0, 10) : ""));
        tm.setIcon("info");
        tm.arrow = false;
        tm.divider = false;
        info.add(tm);
        col.addView(info, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "动作"), new LinearLayout.LayoutParams(-1, -2));
        GroupCard ops = new GroupCard(c);
        ops.title("", -1, false, false);
        ops.head.setVisibility(View.GONE);

        // 进实体页：按 subject.url 的形状分流到已有原生页，不硬跳网页版
        String kindPath = entityPath(Json.str(sub, "url"), full, num, Json.str(sub, "latest_comment_url"));
        if (kindPath.length() > 0) {
            RowItem open = new RowItem(c);
            open.set("", "打开这条" + typeCn(type), "原生页面，评论与正文都能看");
            open.setIcon(iconOf(type));
            open.right = "进入";
            final String hp = kindPath;
            open.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.openHash(hp); }   // v6.12.31：走单点路由，命中就是原生页
            };
            ops.add(open);
        }

        // v6.12.20：通知来自 issue / PR 时，允许就在这条线程里回一句
        // （PR 的评论也走 /issues/{n}/comments —— GitHub 里 PR 就是 issue）
        if (full.length() > 0 && num > 0 && ("Issue".equals(type) || "PullRequest".equals(type))) {
            RowItem rep2 = new RowItem(c);
            rep2.set("", repBusy ? "发送中…" : (replied ? "已在这条线程里回复" : "在这条线程里回复"),
                    (replied ? "回复已发出 · 点这里可以再发一条"
                            : "直接回这条 " + typeCn(type) + "，不用先跳进去再滚到底")
                            + "　·　#" + num + "　·　" + full);
            rep2.setIcon("issue");
            rep2.right = replied ? "再回" : "回复";
            rep2.subLines(2);
            rep2.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { replyHere(full, num); }
            };
            ops.add(rep2);
        }

        RowItem read = new RowItem(c);
        read.set("", readDone ? "已标为已读" : (readBusy ? "正在标记…" : "标为已读"),
                readDone ? "这条通知已从列表里消失" : "处理完再标，别把线索提前清掉");
        read.setIcon("check");
        read.right = readDone ? "已读" : "";
        read.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { markRead(); }
        };
        ops.add(read);

        // v6.12.9：单条线程的订阅 / 静音（原来只有「标已读」一条路：不想被这条吵，只能把整仓退了）
        RowItem subInfo = new RowItem(c);
        subInfo.set("", subKnown ? (subscribed ? (ignored ? "已订阅 · 已静音" : "正在订阅这条") : "未订阅这条")
                        : (subBusy ? "正在读订阅状态…" : "订阅状态未知"),
                subKnown ? (ignored ? "静音后不再推这一条的更新" : (subscribed ? "有新动静会提醒你" : "不会单独提醒你"))
                        : "点一下重读订阅状态");
        subInfo.setIcon("bell");
        subInfo.arrow = false;
        subInfo.right = subKnown ? (ignored ? "静音" : (subscribed ? "订阅中" : "未订阅")) : "";
        subInfo.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                if (subBusy) return;
                if (autoLoad("sub")) loadSub();
                host.toast("重新读订阅状态");
            }
        };
        ops.add(subInfo);

        if (subKnown && subscribed) {
            RowItem unsub = new RowItem(c);
            unsub.set("", "取消订阅这条", "删掉这层订阅：以后这条的动静不再推给你");
            unsub.setIcon("close");
            unsub.right = subBusy ? "处理中" : "退订";
            unsub.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { doUnsub(); }
            };
            ops.add(unsub);
        }

        if (subKnown && !ignored) {
            RowItem mute = new RowItem(c);
            mute.set("", "静音（不再提醒）", "保留订阅但不再推这一条");
            mute.setIcon("bell");
            mute.right = subBusy ? "处理中" : "静音";
            mute.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { doMute(true); }
            };
            ops.add(mute);
        } else if (subKnown && ignored) {
            RowItem un = new RowItem(c);
            un.set("", "恢复提醒", "把这条的静音取消掉");
            un.setIcon("bell");
            un.right = subBusy ? "处理中" : "恢复";
            un.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { doMute(false); }
            };
            ops.add(un);
        }

        // v6.12.10：仓库级开关。单条静音只挡这一条，同一个仓库天天推时得逐个静音 —— 这层管整仓
        RowItem rpInfo = new RowItem(c);
        rpInfo.set("", "这个仓库的通知：" + (rpKnown ? (rpIgnored ? "已静音" : (rpSub ? "已订阅" : "未订阅"))
                        : (rpBusy ? "正在读…" : "未知")),
                rpKnown ? (rpIgnored ? "整仓不推，但订阅关系还在" : "有新动静按你的订阅设置提醒")
                        : "点一下重读仓库级设置");
        rpInfo.setIcon("org");
        rpInfo.arrow = false;
        rpInfo.right = rpKnown ? (rpIgnored ? "静音" : (rpSub ? "订阅中" : "未订阅")) : "";
        rpInfo.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                if (rpBusy) return;
                loadRepoSub(full);
                host.toast("重新读仓库级设置");
            }
        };
        ops.add(rpInfo);

        if (rpKnown && rpIgnored) {
            RowItem rpUn = new RowItem(c);
            rpUn.set("", "取消整仓静音", "恢复这个仓库的通知提醒");
            rpUn.setIcon("bell");
            rpUn.right = rpBusy ? "处理中" : "恢复";
            rpUn.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { doRepoMute(full, false); }
            };
            ops.add(rpUn);
        } else if (rpKnown) {
            RowItem rpMute = new RowItem(c);
            rpMute.set("", "静音整个仓库", "这个仓库的所有通知都不再推（订阅关系保留，可随时恢复）");
            rpMute.setIcon("bell");
            rpMute.right = rpBusy ? "处理中" : "静音";
            rpMute.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { doRepoMute(full, true); }
            };
            ops.add(rpMute);
        }

        if (rpKnown && (rpSub || rpIgnored)) {
            RowItem rpUnsub = new RowItem(c);
            rpUnsub.set("", "退订整个仓库", "彻底不看这个仓库的动静（之后想看得去仓库页重新订阅）");
            rpUnsub.setIcon("close");
            rpUnsub.danger = true;
            rpUnsub.right = rpBusy ? "处理中" : "退订";
            rpUnsub.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { doRepoUnsub(full); }
            };
            ops.add(rpUnsub);
        }

        // v6.12.12：「标记已完成」走 GraphQL（REST 没有 done 这个概念）；失败就如实退回已读
        RowItem doneRow = new RowItem(c);
        doneRow.set("", doneDone ? "已标记为已完成" : (doneBusy ? "正在标记…" : "标记为已完成"),
                doneDone ? "这条通知已从待办里去掉（done，比已读更彻底）"
                        : "GraphQL markNotificationAsDone；这接口社区通行做法，失败会退回「标已读」");
        doneRow.setIcon("check");
        doneRow.right = doneDone ? "已完成" : (doneBusy ? "处理中" : "做掉");
        doneRow.subLines(2);
        doneRow.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { markDone(); }
        };
        ops.add(doneRow);

        RowItem copy = new RowItem(c);
        copy.set("", "复制通知链接", "分享给别人或留档");
        copy.setIcon("link");
        copy.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                String u = Json.str(sub, "url");
                copyText(u.length() > 0 ? u : full);
                host.toast("已复制");
            }
        };
        ops.add(copy);
        col.addView(ops, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.16：单条线程订阅（与「整仓静音」不同层：这条只管这一个线程）
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "这条线程的订阅"), new LinearLayout.LayoutParams(-1, -2));
        GroupCard tg = new GroupCard(c);
        tg.title("", -1, false, false);
        tg.head.setVisibility(android.view.View.GONE);
        if (thNote.length() > 0) {
            RowItem nt = new RowItem(c);
            nt.set("", "结果", thNote);
            nt.setIcon("info");
            nt.arrow = false;
            nt.subLines(2);
            nt.divider = true;
            tg.add(nt);
        }
        RowItem subOn = new RowItem(c);
        subOn.set("", thBusy ? "处理中…" : "订阅这条线程", "之后这条有新评论会推给你（不等同于整仓订阅）");
        subOn.setIcon("bell");
        subOn.right = thBusy ? "…" : "订阅";
        subOn.subLines(2);
        if (!thBusy) {
            subOn.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { threadSub(true); }
            };
        }
        tg.add(subOn);
        RowItem subOff = new RowItem(c);
        subOff.set("", thBusy ? "处理中…" : "不再订阅这条线程", "DELETE 订阅关系；这条线程的提醒到此为止");
        subOff.setIcon("close");
        subOff.right = thBusy ? "…" : "退订";
        subOff.subLines(2);
        subOff.divider = false;
        if (!thBusy) {
            subOff.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { threadSub(false); }
            };
        }
        tg.add(subOff);
        col.addView(tg, new LinearLayout.LayoutParams(-1, -2));

        return sv;
    }

    /** v6.12.16：单条线程订阅开关。204 = 成功；404 = 这条线程已经不存在（或 id 失效） */
    private void threadSub(final boolean on) {
        if (thBusy) return;
        thBusy = true;
        host.rebuild();
        GhApi.threadSubscription(id, on, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                thBusy = false;
                if (r.ok()) {
                    thNote = on ? "已订阅这条线程" : "已退订这条线程";
                    host.toast(thNote);
                } else {
                    thNote = "失败：" + r.code + " · " + GhApi.errText(r.code, r.msg())
                            + (r.code == 404 ? "（这条线程可能已经不在通知里了）" : "");
                }
                host.rebuild();
            }
        });
    }

    /** subject.url 的形状决定去哪个原生页：#/ghx/repo/{o}/{n}/issue|pull/{no} */
    private static String entityPath(String subUrl, String full, int num, String lastCmt) {
        if (full.length() == 0 || num <= 0) return "";
        String u = subUrl.toLowerCase();
        if (u.indexOf("/pulls/") >= 0) return "#/ghx/repo/" + full + "/pull/" + num;
        if (u.indexOf("/issues/") >= 0) return "#/ghx/repo/" + full + "/issue/" + num;
        if (u.indexOf("/commits/") >= 0) {
            int i = subUrl.lastIndexOf('/');
            String sha = i >= 0 ? subUrl.substring(i + 1) : "";
            if (sha.length() >= 7) return "#/ghx/repo/" + full + "/commit/" + sha;
        }
        if (u.indexOf("/releases/") >= 0) return "#/ghx/repo/" + full + "/releases";
        return "";
    }

    private static int parseNum(String url) {
        if (url == null || url.length() == 0) return 0;
        int i = url.lastIndexOf('/');
        if (i < 0 || i + 1 >= url.length()) return 0;
        try { return Integer.parseInt(url.substring(i + 1)); } catch (Throwable e) { return 0; }
    }

    private static String typeCn(String t) {
        if ("Issue".equals(t)) return "问题";
        if ("PullRequest".equals(t)) return "合并请求";
        if ("Release".equals(t)) return "发布";
        if ("Commit".equals(t)) return "提交";
        if ("Discussion".equals(t)) return "讨论";
        return t == null ? "" : t;
    }

    private static String iconOf(String t) {
        if ("PullRequest".equals(t)) return "pull";
        if ("Issue".equals(t)) return "issue";
        if ("Release".equals(t)) return "tag";
        if ("Commit".equals(t)) return "commit";
        return "bell";
    }

    /** v6.12.20：线程内回复 —— 弹一个多行输入框，发完刷新本页（不跳走） */
    private void replyHere(final String full, final int num) {
        if (repBusy) { host.toast("上一条还在发"); return; }
        final android.widget.EditText e = Ui.editMulti(host, th, "回这条线程（纯文本 / Markdown 源码）", 4);
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(host);
        b.setTitle("回复 #" + num);
        b.setView(e);
        b.setNegativeButton("取消", null);
        b.setPositiveButton("发送", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                String body = e.getText().toString().trim();
                if (body.length() == 0) { host.toast("回复不能为空"); return; }
                repBusy = true;
                host.rebuild();
                GhApi.addComment(full, num, body, new GhApi.ObjCb() {
                    public void ok(Map<String, Object> item, boolean fromCache) {
                        repBusy = false;
                        replied = true;
                        host.toast("回复已发出");
                        host.rebuild();
                    }

                    public void fail(int code, String msg) {
                        repBusy = false;
                        host.toast("发送失败：" + GhApi.errText(code, msg));
                        host.rebuild();
                    }
                });
            }
        });
        b.show();
    }

    private static String reasonOf(String k) {
        if ("mention".equals(k)) return "有人 @ 你";
        if ("review_requested".equals(k)) return "请你 review";
        if ("assign".equals(k)) return "指派给你";
        if ("comment".equals(k)) return "有新评论";
        if ("subscribed".equals(k)) return "你关注的仓库有动静";
        if ("state_change".equals(k)) return "状态变了";
        if ("ci_activity".equals(k)) return "CI 有结果";
        if ("team_mention".equals(k)) return "你的团队被 @ 了";
        return k == null || k.length() == 0 ? "（无说明）" : k;
    }

    private void copyText(String s) {
        try {
            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("macang", s));
        } catch (Throwable e) { host.toast("复制失败"); }
    }

    private void markRead() {
        if (readBusy || readDone) return;
        readBusy = true;
        GhApi.markThreadRead(id, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                readBusy = false;
                if (r.ok()) { readDone = true; host.toast("已标为已读"); }
                else host.toast("标记失败：" + GhApi.errText(r.code, r.msg()));
                host.rebuild();
            }
        });
    }

    /**
     * v6.12.12：标「已完成」（GraphQL markNotificationAsDone）。
     * 成功 → done 状态；失败（node id 算错 / 令牌不支持 GraphQL）→ 自动退回 REST 标已读，并如实说明，
     * 不做「点了没反应」的按钮。
     */
    private void markDone() {
        if (doneBusy || doneDone) return;
        doneBusy = true;
        host.rebuild();
        GhApi.markThreadDone(id, new com.macang.app.core.Http.Cb() {
            public void done(final com.macang.app.core.Http.Resp r) {
                doneBusy = false;
                if (r.ok()) {
                    doneDone = true;
                    readDone = true;
                    host.toast("已标记为已完成");
                    // v6.12.13：done 之后这条就不该还留在列表里，直接退回通知页（列表 onShown 会重取）
                    if (!host.goBack()) host.rebuild();
                    return;
                }
                // 兜底：GraphQL 这条路不通就把能做的做掉（标已读），并说清为什么
                String why = r.err == null || r.err.length() == 0 ? GhApi.errText(r.code, r.msg()) : r.err;
                GhApi.markThreadRead(id, new com.macang.app.core.Http.Cb() {
                    public void done(com.macang.app.core.Http.Resp r2) {
                        if (r2.ok()) {
                            readDone = true;
                            host.toast("已完成不可用（" + why + "），已改为标已读");
                        } else {
                            host.toast("标记失败：" + why);
                        }
                        host.rebuild();
                    }
                });
            }
        });
    }

    /** v6.12.9：读订阅状态（404 表示没有这层订阅，按「未订阅」处理） */
    private void loadSub() {
        if (subBusy) return;
        subBusy = true;
        GhApi.threadSubscription(id, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                subBusy = false;
                if (r.ok()) {
                    Map<String, Object> o = Json.obj(Json.parse(r.body));
                    subscribed = Json.bool(o, "subscribed", false);
                    ignored = Json.bool(o, "ignored", false);
                    subKnown = true;
                } else if (r.code == 404) {
                    subscribed = false;
                    ignored = false;
                    subKnown = true;
                }
                host.rebuild();
            }
        });
    }

    /** v6.12.9：取消订阅这条线程 */
    private void doUnsub() {
        if (subBusy) return;
        subBusy = true;
        host.rebuild();
        GhApi.deleteThreadSubscription(id, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                subBusy = false;
                if (r.ok() || r.code == 404) {
                    subscribed = false;
                    host.toast("已取消这条的订阅");
                } else {
                    host.toast("退订失败：" + GhApi.errText(r.code, r.msg()));
                }
                host.rebuild();
            }
        });
    }

    /** v6.12.9：静音 / 恢复提醒（PUT subscription，只动 ignored，不动 subscribed） */
    private void doMute(final boolean want) {
        if (subBusy) return;
        subBusy = true;
        host.rebuild();
        GhApi.setThreadSubscription(id, want, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                subBusy = false;
                if (r.ok()) {
                    ignored = want;
                    subscribed = true;      // 有 ignored 字段就一定存在订阅层
                    subKnown = true;
                    host.toast(want ? "已静音这一条" : "已恢复提醒");
                } else {
                    host.toast((want ? "静音失败：" : "恢复失败：") + GhApi.errText(r.code, r.msg()));
                }
                host.rebuild();
            }
        });
    }

    /** v6.12.10：读仓库级订阅（200 有对象；404 = 没订阅过这个仓库） */
    private void loadRepoSub(final String full) {
        if (repBusy || full.length() == 0) return;
        repBusy = true;
        host.rebuild();
        GhApi.subscription(full, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                repBusy = false;
                if (r.ok()) {
                    Map<String, Object> o = Json.obj(Json.parse(r.body));
                    rpSub = Json.bool(o, "subscribed", false);
                    rpIgnored = Json.bool(o, "ignored", false);
                    rpKnown = true;
                } else if (r.code == 404) {
                    rpSub = false;
                    rpIgnored = false;
                    rpKnown = true;
                } else {
                    rpKnown = false;         // 限流/未授权：保持未知，不谎报状态
                    if (r.code != 0) host.toast("读仓库设置失败：" + GhApi.errText(r.code, r.msg()));
                }
                host.rebuild();
            }
        });
    }

    /** v6.12.10：静音 / 取消静音整个仓库（PUT /repos/{full}/subscription, ignored） */
    private void doRepoMute(final String full, final boolean want) {
        if (repBusy) return;
        repBusy = true;
        host.rebuild();
        GhApi.muteRepo(full, want, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                repBusy = false;
                if (r.ok()) {
                    rpIgnored = want;
                    rpSub = true;                 // 能写 ignored 就说明订阅层存在
                    rpKnown = true;
                    host.toast(want ? "已静音整个仓库" : "已恢复这个仓库的提醒");
                } else {
                    host.toast((want ? "静音失败：" : "恢复失败：") + GhApi.errText(r.code, r.msg()));
                }
                host.rebuild();
            }
        });
    }

    /** v6.12.10：退订整个仓库（204 成功 / 404 本来就没订阅，都算成功） */
    private void doRepoUnsub(final String full) {
        if (repBusy) return;
        repBusy = true;
        host.rebuild();
        GhApi.unsubscribeRepo(full, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                repBusy = false;
                if (r.ok() || r.code == 404) {
                    rpSub = false;
                    rpIgnored = false;
                    rpKnown = true;
                    host.toast("已退订整个仓库");
                } else {
                    host.toast("退订失败：" + GhApi.errText(r.code, r.msg()));
                }
                host.rebuild();
            }
        });
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        if (!subKnown && !subBusy) loadSub();
        GhApi.thread(id, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                busy = false;
                data = item;
                String f2 = Json.str(Json.obj(item.get("repository")), "full_name");
                if (!rpKnown && !repBusy && f2.length() > 0) loadRepoSub(f2);
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取通知失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
