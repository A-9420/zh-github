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

    /** v6.12.26：关于行的连点计数（只在本次进页有效，不持久化） */
    private int taps = 0;
    private final com.macang.app.core.Store store =
            com.macang.app.core.Store.get(com.macang.app.core.AppCtx.get());

    private Map<String, Object> me;
    private int unread = -1;          // v6.12.0：未读通知数（-1 未取 / -2 取失败）
    private boolean unreadBusy = false;

    public MinePage(NativeActivity h) {
        super(h);
        tabRoot = true;
    }

    public String title() { return "我的"; }

    public String path() { return "#/ghx/mine"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset();                            // v6.6.0：我的页也能刷新
            me = null;
            unread = -1;
            loadMe();
            loadUnread();
        }
    }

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
        who.set("", login.length() > 0 ? "@" + login : "未登录", me == null ? ""
                : (Json.str(me, "name").length() > 0 ? Json.str(me, "name") : "GitHub 账号"));
        who.setIcon("user");
        who.arrow = false;
        acct.add(who);
        RowItem repoCnt = new RowItem(c);
        repoCnt.set("", "公开仓库", me == null ? "" : Json.i(me, "public_repos", 0) + " 个　·　私有 "
                + Json.i(me, "total_private_repos", 0) + " 个");
        repoCnt.setIcon("book");
        repoCnt.arrow = false;
        acct.add(repoCnt);
        col.addView(acct, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.23：资料一屏（bio / 公司 / 博客 / 所在地 / 注册时间），改资料仍留网页版
        if (me != null) {
            col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
            col.addView(GroupCard.section(c, "资料（只读 · 改资料留网页版）"), new LinearLayout.LayoutParams(-1, -2));
            GroupCard pf = new GroupCard(c);
            pf.title("", -1, false, false);
            pf.head.setVisibility(View.GONE);
            String bio = Json.str(me, "bio");
            if (bio.length() > 0) {
                RowItem b1 = new RowItem(c);
                b1.set("", "简介", bio);
                b1.setIcon("user");
                b1.arrow = false;
                b1.subLines(3);
                pf.add(b1);
            }
            final String blog = Json.str(me, "blog");
            String comp = Json.str(me, "company");
            String loc2 = Json.str(me, "location");
            String mail = Json.str(me, "email");
            if (comp.length() > 0 || loc2.length() > 0) {
                RowItem b2 = new RowItem(c);
                b2.set("", "公司 / 所在地", (comp.length() > 0 ? comp : "—")
                        + "　·　" + (loc2.length() > 0 ? loc2 : "—"));
                b2.setIcon("org");
                b2.arrow = false;
                pf.add(b2);
            }
            if (blog.length() > 0 || mail.length() > 0) {
                RowItem b3 = new RowItem(c);
                b3.set("", "博客 / 邮箱", (blog.length() > 0 ? blog : "—")
                        + "　·　" + (mail.length() > 0 ? mail : "—"));
                b3.setIcon("globe");
                b3.right = "复制";
                b3.subLines(2);
                b3.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (blog.length() == 0) { host.toast("没有填博客"); return; }
                        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                                host.getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-blog", blog));
                        host.toast("博客地址已复制");
                    }
                };
                pf.add(b3);
            }
            String created = Json.str(me, "created_at");
            RowItem b4 = new RowItem(c);
            b4.set("", "加入时间", created.length() >= 10 ? created.substring(0, 10) + "　·　关注 "
                    + Json.i(me, "following", 0) + " / 被关注 " + Json.i(me, "followers", 0) : "—");
            b4.setIcon("info");
            b4.arrow = false;
            b4.divider = false;
            pf.add(b4);
            col.addView(pf, new LinearLayout.LayoutParams(-1, -2));
        }

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "设置"), new LinearLayout.LayoutParams(-1, -2));

        GroupCard relg = new GroupCard(c);
        relg.title("", -1, false, false);
        relg.head.setVisibility(View.GONE);
        RowItem rel = new RowItem(c);
        rel.set("", "发布与安装包", "选仓库看版本与官方 APK，点附件直接装");
        rel.setIcon("tag");
        rel.right = "进入";
        rel.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new ReleasesHubPage(host), false); }
        };
        relg.add(rel);
        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(relg, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        GroupCard set = new GroupCard(c);
        set.title("", -1, false, false);
        set.head.setVisibility(View.GONE);
        final RowItem upd = new RowItem(c);
        upd.set("", "检查更新", "当前 v" + ver() + " · 点一下拉主线清单比对");
        upd.setIcon("download");
        upd.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { checkUpdate(it); }
        };
        set.add(upd);

        // v6.12.0：更新清单全文（version / code / sha256 / 说明 / 与本机是不是同一份）
        RowItem updInfo = new RowItem(c);
        updInfo.set("", "更新清单（version.json）", "看线上写了什么，和本机包逐项比对");
        updInfo.setIcon("info");
        updInfo.right = "查看";
        updInfo.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new UpdateInfoPage(host), false); }
        };
        set.add(updInfo);

        // v6.12.4：跨仓库的问题与 PR 聚合（分派给我 / 我提的 / 提到我）
        RowItem myIss = new RowItem(c);
        myIss.set("", "我的问题", "分派给我 · 我提的 · 提到我（含 PR）");
        myIss.setIcon("issue");
        myIss.right = "查看";
        myIss.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new MyIssuesPage(host), false); }
        };
        set.add(myIss);

        // v6.12.3：代码片段（Gist）
        RowItem gists = new RowItem(c);
        gists.set("", "代码片段", "你存过的 Gist，点开看文件");
        gists.setIcon("zip");
        gists.right = "查看";
        gists.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new GistsPage(host), false); }
        };
        set.add(gists);

        // v6.12.22：包管理（/user/packages，需 read:packages）
        RowItem pkgs = new RowItem(c);
        pkgs.set("", "包管理", "我发布过的包（容器镜像 / npm / Maven 等）");
        pkgs.setIcon("box");
        pkgs.right = "查看";
        pkgs.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new PackagesPage(host), false); }
        };
        set.add(pkgs);

        // v6.12.23：SSH 公钥（只读）
        RowItem keys = new RowItem(c);
        keys.set("", "SSH 公钥", "账号挂了哪些公钥（只读，点行复制）");
        keys.setIcon("key");
        keys.right = "查看";
        keys.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new SshKeysPage(host), false); }
        };
        set.add(keys);

        // v6.12.1：星标列表（v6.12.0 只能点星标，看不到星到哪了）
        RowItem stars = new RowItem(c);
        stars.set("", "我的星标", "星标过的仓库，点进去可取消");
        stars.setIcon("star");
        stars.right = "查看";
        stars.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new StarredPage(host), false); }
        };
        set.add(stars);

        // v6.12.0：原生通知
        RowItem notify = new RowItem(c);
        notify.set("", "通知", unread > 0 ? ("有 " + unread + " 条未读，点进去逐条标已读")
                : (unread == 0 ? "没有未读通知" : (unread == -2 ? "取未读数失败（点进去重试）" : "正在取未读数…")));
        notify.setIcon("bell");
        notify.right = unread > 0 ? String.valueOf(unread) : "进入";
        notify.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new NotifyPage(host), false); }
        };
        set.add(notify);

        // v6.12.0：接口额度（每次请求自动记录 x-ratelimit-*）
        RowItem rate = new RowItem(c);
        rate.set("", "接口额度", GhApi.rateText());
        rate.setIcon("server");
        rate.arrow = false;
        set.add(rate);

        RowItem s1 = new RowItem(c);
        s1.set("", "外观与主题", "深色 / 强调色 / 字号 / 密度");
        s1.setIcon("palette");
        s1.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new SettingsPage(host), false); }
        };
        set.add(s1);

        RowItem s2 = new RowItem(c);
        s2.set("", "清理缓存", "清掉仓库与发布列表的本地快照（不影响令牌）");
        s2.setIcon("broom");
        s2.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                store.clearCache();
                host.toast("缓存已清理");
            }
        };
        set.add(s2);

        // v6.12.31：这里原来是「打开网页版（全部功能）」。30 个域已全部原生化，
        // 这一行改成原生能力自查 —— 想知道哪些还只在系统浏览器里做，看这里
        RowItem s3 = new RowItem(c);
        s3.set("", "原生能力与兜底说明", "哪些在本机做、哪些只能交给系统浏览器");
        s3.setIcon("info");
        s3.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                host.open(new LinkPage(host, "原生能力说明",
                        "30 个原网页跳转点已全部改原生；仅「仓库转移 / 组织计费」类管理操作仍交系统浏览器",
                        "https://github.com/settings/profile"), false);
            }
        };
        set.add(s3);
        col.addView(set, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "账号"), new LinearLayout.LayoutParams(-1, -2));

        GroupCard acc = new GroupCard(c);
        acc.title("", -1, false, false);
        acc.head.setVisibility(View.GONE);
        RowItem a1 = new RowItem(c);
        a1.set("", "切换账号 / 重新填令牌", "令牌只进 Android Keystore，不留明文");
        a1.setIcon("key");
        a1.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new LoginPage(host), true); }
        };
        acc.add(a1);
        RowItem a2 = new RowItem(c);
        a2.set("", "退出登录", "清掉本机令牌与账号信息");
        a2.setIcon("door");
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
        ab.set("ℹ", "关于", "码仓 v" + ver() + " · 原生壳 v6 · 无第三方依赖"
                + (store.b("macang-dev-unlocked", false) ? "　·　调试开关已开" : ""));
        ab.setRole("info");
        // v6.12.26：连点 5 次解锁调试项（模拟额度耗尽等）。默认不出现，避免普通用户误触。
        ab.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                taps++;
                if (taps == 3) host.toast("再点 2 次打开调试开关");
                if (taps >= 5) {
                    taps = 0;
                    store.setB("macang-dev-unlocked", true);
                    host.toast("调试开关已开（设置页底部可见）");
                    host.rebuild();
                }
            }
        };
        about.add(ab);
        col.addView(about, new LinearLayout.LayoutParams(-1, -2));

        if (autoLoad("me")) loadMe();
        if (unread == -1 && !unreadBusy && autoLoad("unread")) loadUnread();
        return sv;
    }

    /** v6.12.0：未读通知数（进页面取一次；右上 ⟳ 会清缓存重取） */
    private void loadUnread() {
        unreadBusy = true;
        GhApi.notifications(new GhApi.ListCb() {
            public void ok(java.util.List<Map<String, Object>> list, boolean fromCache) {
                unreadBusy = false;
                unread = list.size();
                host.rebuild();
            }

            public void fail(int code, String msg) {
                unreadBusy = false;
                unread = -2;
                host.rebuild();
            }
        });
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

    /** 自更新：拉 version.json → 比 versionCode → 下载 → sha256 → 交系统安装器 */
    private void checkUpdate(final RowItem row) {
        row.right = "检查中…";
        row.invalidate();
        com.macang.app.core.Updater.check(host, new com.macang.app.core.Updater.CheckCb() {
            public void done(com.macang.app.core.Updater.Info info) {
                row.right = info.hasNew ? ("新 " + info.ver) : "已最新";
                row.invalidate();
                if (!info.hasNew) {
                    host.toast("已是最新 v" + ver() + "（清单 " + info.ver + "）");
                    return;
                }
                android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(host);
                b.setTitle("发现新版本 v" + info.ver);
                StringBuilder m = new StringBuilder();
                m.append("当前安装 v").append(ver()).append("，清单 v").append(info.ver)
                        .append("（code ").append(info.code).append("）");
                if (info.size > 0) m.append("\n安装包 ").append(String.format(java.util.Locale.US, "%.0f KB", info.size / 1024.0));
                if (info.note != null && info.note.length() > 0) m.append("\n\n").append(info.note);
                b.setMessage(m.toString());
                b.setNegativeButton("以后再说", null);
                b.setPositiveButton("下载并安装", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) { doDownload(info, row); }
                });
                b.show();
            }

            public void fail(String msg) {
                row.right = "检查失败";
                row.invalidate();
                host.toast("检查更新失败：" + msg);
            }
        });
    }

    private void doDownload(final com.macang.app.core.Updater.Info info, final RowItem row) {
        row.right = "下载中…";
        row.invalidate();
        com.macang.app.core.Updater.download(host, info, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                if (!r.ok() || r.body == null || r.body.length() == 0) {
                    row.right = "下载失败";
                    row.invalidate();
                    host.toast("下载失败：" + (r.err.length() > 0 ? r.err : ("HTTP " + r.code)));
                    return;
                }
                java.io.File f = new java.io.File(r.body);
                if (!com.macang.app.core.Updater.shaOk(f, info.sha256)) {
                    f.delete();
                    row.right = "校验失败";
                    row.invalidate();
                    host.toast("sha256 校验不通过，已删除下载的包");
                    return;
                }
                row.right = "待安装";
                row.invalidate();
                host.toast("已下载，正在打开安装器");
                try {
                    com.macang.app.core.Updater.install(host, f);
                } catch (Throwable e) {
                    host.toast("打开安装器失败：" + e + "（请到系统设置允许本应用安装未知应用）");
                }
            }
        });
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
