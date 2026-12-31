package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Theme;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.Map;

/** 设置（原生）：主题、强调色、字号、密度、单色字体、换行。改完即时生效并回写。 */
public class SettingsPage extends Page {

    public SettingsPage(NativeActivity h) {
        super(h);
    }

    // v6.12.12：额度三桶（core / search / graphql），/rate_limit 本身不消耗额度
    private Map<String, Object> buckets = null;
    private boolean rateBusy = false;
    private String rateErr = "";
    // v6.12.15：令牌自检（login + x-oauth-scopes 头）
    private Map<String, Object> tokenInfo = null;
    private boolean tokenBusy = false;
    private String tokenErr = "";
    // v6.12.20：本机包信息 —— 装机排障第一步是确认「装的是哪个包、多大、摘要对不对」
    private String pkgPath = "";
    private String pkgSha = "";
    private long pkgSize = -1;
    private boolean pkgBusy = false;

    public String title() { return "外观与主题"; }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        GroupCard mode = new GroupCard(c);
        mode.title("配色模式", -1, false, false);
        RowItem light = new RowItem(c);
        light.set("", "浅色", th.dark() ? "点此切到浅色" : "当前使用");
        light.setIcon("sun");
        light.right = th.dark() ? "" : "✓";
        light.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                th.setMode("light");
                th.bump();
                host.rebuild();
            }
        };
        mode.add(light);
        RowItem dark = new RowItem(c);
        dark.set("", "深色", th.dark() ? "当前使用" : "点此切到深色");
        dark.setIcon("moon");
        dark.right = th.dark() ? "✓" : "";
        dark.divider = false;
        dark.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                th.setMode("dark");
                th.bump();
                host.rebuild();
            }
        };
        mode.add(dark);
        RowItem auto = new RowItem(c);
        auto.set("", "跟随系统", "系统开夜间模式就深色，白天自动浅色（" + th.modeLabel() + "）");
        auto.setIcon("gear");
        auto.right = "auto".equals(th.mode()) ? "✓" : "";
        auto.subLines(2);
        auto.divider = false;
        auto.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                th.setMode("auto");
                th.bump();
                host.rebuild();
            }
        };
        mode.add(auto);
        col.addView(mode, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "强调色（全应用生效）· 当前 " + Theme.ACCENT_NAMES[th.accentIdx()]
                + " " + th.accentHex() + " · " + th.modeLabel()), new LinearLayout.LayoutParams(-1, -2));

        GroupCard accent = new GroupCard(c);
        accent.title("", -1, false, false);
        accent.head.setVisibility(View.GONE);
        int n = Theme.ACCENT_NAMES.length;
        for (int i = 0; i < n; i++) {
            final int idx = i;
            RowItem r = new RowItem(c);
            r.set("●", Theme.ACCENT_NAMES[i], "强调色 · " + Theme.ACCENT_NAMES[i]);
            r.emojiColor = Theme.accentColorOf(i);
            r.right = th.accentIdx() == i ? "✓" : "";
            r.divider = i < n - 1;
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    th.setAccentIdx(idx);
                    th.bump();
                    host.rebuild();
                }
            };
            accent.add(r);
        }
        col.addView(accent, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "字号"), new LinearLayout.LayoutParams(-1, -2));

        String[] fs = {"小 13sp", "标准 15sp", "大 17sp"};
        GroupCard font = new GroupCard(c);
        font.title("", -1, false, false);
        font.head.setVisibility(View.GONE);
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            RowItem r = new RowItem(c);
            r.set("", fs[i], "");
            r.right = th.fontIdx() == i ? "✓" : "";
            r.divider = i < 2;
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    th.setFontIdx(idx);
                    th.bump();
                    host.rebuild();
                }
            };
            font.add(r);
        }
        col.addView(font, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "行高密度"), new LinearLayout.LayoutParams(-1, -2));

        String[] dn = {"紧凑 44dp", "标准 52dp", "宽松 60dp"};
        GroupCard den = new GroupCard(c);
        den.title("", -1, false, false);
        den.head.setVisibility(View.GONE);
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            RowItem r = new RowItem(c);
            r.set("", dn[i], "");
            r.right = th.density() == i ? "✓" : "";
            r.divider = i < 2;
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    th.setDensity(idx);
                    th.bump();
                    host.rebuild();
                }
            };
            den.add(r);
        }
        col.addView(den, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "其他"), new LinearLayout.LayoutParams(-1, -2));

        GroupCard other = new GroupCard(c);
        other.title("", -1, false, false);
        other.head.setVisibility(View.GONE);
        RowItem m1 = new RowItem(c);
        m1.set("", "等宽字体", "");
        m1.right = th.mono() ? "开" : "关";
        m1.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                th.setMono(!th.mono());
                th.bump();
                host.rebuild();
            }
        };
        other.add(m1);
        RowItem m2 = new RowItem(c);
        m2.set("", "长文自动换行", "");
        m2.right = th.wrap() ? "开" : "关";
        m2.divider = false;
        m2.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                th.setWrap(!th.wrap());
                th.bump();
                host.rebuild();
            }
        };
        other.add(m2);
        col.addView(other, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.16：离线草稿箱入口（写了一半的评论 / 议题不会因为切页或断网丢掉）
        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "草稿"), new LinearLayout.LayoutParams(-1, -2));
        GroupCard dg = new GroupCard(c);
        dg.title("", -1, false, false);
        dg.head.setVisibility(View.GONE);
        RowItem dr = new RowItem(c);
        int dcount = com.macang.app.core.Drafts.count();
        dr.set("", "离线草稿箱", dcount == 0 ? "还没有草稿；写评论、建议题时自动存本机"
                : dcount + " 条待续写，只在本机，不上传");
        dr.setIcon("box");
        dr.right = "打开";
        dr.subLines(2);
        dr.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new DraftsPage(host), false); }
        };
        dg.add(dr);
        col.addView(dg, new LinearLayout.LayoutParams(-1, -2));

        RowItem note = new RowItem(c);
        note.set("", "说明", "以上开关同时写入与网页版相同的存储键，两端口径一致；展开态不做持久化，始终保持默认收起。");
        note.arrow = false;
        note.subLines(2);
        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        GroupCard nc = new GroupCard(c);
        nc.title("", -1, false, false);
        nc.head.setVisibility(View.GONE);
        nc.add(note);
        col.addView(nc, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.1：运行状态——线程池 / 缓存 / 额度 / 令牌，一眼能判「是网慢、是限流、还是本机问题」
        GroupCard run = new GroupCard(c);
        run.title("运行状态", -1, false, false);
        run.head.setVisibility(View.GONE);
        RowItem r1 = new RowItem(c);
        r1.set("", "线程池", com.macang.app.core.Http.poolInfo());
        r1.setIcon("server");
        r1.arrow = false;
        r1.subLines(2);
        run.add(r1);

        RowItem r0 = new RowItem(c);            // v6.12.7：一屏总览（额度/缓存分组/线程池/版本）
        r0.set("", "缓存与额度总览", "额度剩余与重置、缓存分组、线程池、版本一屏看完");
        r0.setIcon("bolt");
        r0.right = "查看";
        r0.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new StatusPage(host), false); }
        };
        run.add(r0);
        RowItem r2 = new RowItem(c);            // v6.12.3：点进去按模块清，不再只有一个全清
        r2.set("", "缓存快照", store.cacheStat() + "　·　点进去按模块清");
        r2.setIcon("broom");
        r2.right = "管理";
        r2.subLines(2);
        r2.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new CachePage(host), false); }
        };
        run.add(r2);

        // v6.12.11：缓存与请求面板（请求几次、失败几次、平均/最慢多久、最近一条是什么）
        RowItem q1 = new RowItem(c);
        q1.set("", "请求统计", com.macang.app.core.Http.reqStats());
        q1.setIcon("trend");
        q1.arrow = false;
        q1.subLines(2);
        run.add(q1);

        RowItem q2 = new RowItem(c);
        q2.set("", "最近一次请求", com.macang.app.core.Http.reqLast());
        q2.setIcon("server");
        q2.arrow = false;
        q2.subLines(2);
        run.add(q2);

        RowItem q3 = new RowItem(c);
        q3.set("", "清零请求统计", "只清计数，不动缓存与登录态");
        q3.setIcon("broom");
        q3.right = "清零";
        q3.subLines(1);
        q3.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                com.macang.app.core.Http.resetStats();
                host.toast("请求统计已清零");
                host.rebuild();
            }
        };
        run.add(q3);

        RowItem q4 = new RowItem(c);
        q4.set("", "清空全部缓存", store.cacheStat() + "　·　清完要重新联网取");
        q4.setIcon("broom");
        q4.danger = true;
        q4.right = "全清";
        q4.subLines(2);
        q4.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                store.clearCache();
                host.toast("缓存已清空");
                host.rebuild();
            }
        };
        run.add(q4);

        RowItem r3 = new RowItem(c);
        r3.set("", "接口额度", com.macang.app.net.GhApi.rateText());
        r3.setIcon("bolt");
        r3.arrow = false;
        r3.subLines(2);
        run.add(r3);

        RowItem r4 = new RowItem(c);
        r4.set("", "令牌", store.logged() ? "已保存（Keystore 加密）· 账号 @" + store.user() : "未登录");
        r4.setIcon("key");
        r4.arrow = false;
        r4.subLines(2);
        run.add(r4);

        RowItem r5 = new RowItem(c);
        r5.set("", "本机版本", "v" + ver() + "（code " + com.macang.app.core.Updater.verCode(host) + "）· 包名 " + host.getPackageName());
        r5.setIcon("info");
        r5.arrow = false;
        r5.subLines(2);
        r5.divider = false;
        run.add(r5);

        LinearLayout.LayoutParams runLp = new LinearLayout.LayoutParams(-1, -2);
        runLp.topMargin = Ui.dpi(c, 14);
        col.addView(run, runLp);

        // v6.12.20：本机包信息
        if (pkgSha.length() == 0 && !pkgBusy && autoLoad("pkg")) loadPkg();
        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "本机包信息（装的是哪个包、对不对得上）"),
                new LinearLayout.LayoutParams(-1, -2));
        GroupCard pkg = new GroupCard(c);
        pkg.title("", -1, false, false);
        pkg.head.setVisibility(View.GONE);

        RowItem k1 = new RowItem(c);
        k1.set("", "版本 / 包名", "v" + ver() + "（code " + com.macang.app.core.Updater.verCode(host)
                + "）· " + host.getPackageName());
        k1.setIcon("info");
        k1.arrow = false;
        k1.subLines(2);
        pkg.add(k1);

        RowItem k2 = new RowItem(c);
        k2.set("", "安装包路径", pkgPath.length() > 0 ? pkgPath : "读取中…");
        k2.setIcon("folder");
        k2.right = "复制";
        k2.subLines(2);
        k2.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                if (pkgPath.length() == 0) { host.toast("路径还没读到"); return; }
                copyText(pkgPath);
                host.toast("安装包路径已复制");
            }
        };
        pkg.add(k2);

        RowItem k3 = new RowItem(c);
        String szTx = pkgSize < 0 ? "计算中…" : kbText(pkgSize);
        k3.set("", "大小 / SHA-256 摘要",
                szTx + "　·　" + (pkgSha.length() > 0 ? pkgSha.substring(0, 16) + "…（点右复制完整）"
                        : (pkgBusy ? "正在算摘要…" : "未算出")));
        k3.setIcon("key");
        k3.right = "复制";
        k3.divider = false;
        k3.subLines(2);
        k3.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                if (pkgSha.length() == 0) { host.toast("摘要还没算出来"); return; }
                copyText(pkgSha + "  " + (pkgPath.length() > 0 ? pkgPath : ""));
                host.toast("SHA-256 已复制");
            }
        };
        pkg.add(k3);
        LinearLayout.LayoutParams pkgLp = new LinearLayout.LayoutParams(-1, -2);
        pkgLp.topMargin = Ui.dpi(c, 10);
        col.addView(pkg, pkgLp);

        // v6.12.12：三桶额度独立卡（core 与 search 分开计费，混着看会误判限流来源）
        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "接口额度与重置"), new LinearLayout.LayoutParams(-1, -2));
        GroupCard rk = new GroupCard(c);
        rk.title("", -1, false, false);
        rk.head.setVisibility(View.GONE);
        if (rateErr.length() > 0) {
            RowItem er = new RowItem(c);
            er.set("", rateErr, "点一下重取");
            er.setIcon("info");
            er.right = "重试";
            er.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { rateErr = ""; buckets = null; loadRates(); }
            };
            rk.add(er);
        } else if (buckets == null) {
            RowItem lb = new RowItem(c);
            lb.set("", rateBusy ? "正在取额度…" : "还没取额度",
                    "/rate_limit 本身不消耗额度，进页面自动取一次");
            lb.setIcon("refresh");
            lb.arrow = false;
            rk.add(lb);
            if (!rateBusy && autoLoad("rates")) loadRates();
        } else {
            Map<String, Object> res = com.macang.app.core.Json.obj(buckets.get("resources"));
            rk.add(rateRow(c, "核心接口（REST）", com.macang.app.core.Json.obj(res.get("core"))));
            rk.add(rateRow(c, "搜索接口", com.macang.app.core.Json.obj(res.get("search"))));
            rk.add(rateRow(c, "GraphQL", com.macang.app.core.Json.obj(res.get("graphql"))));
        }
        RowItem rr = new RowItem(c);
        rr.set("", "重新取额度", "被限流过就点一下刷新");
        rr.setIcon("refresh");
        rr.right = rateBusy ? "取中" : "刷新";
        rr.subLines(1);
        rr.divider = false;
        rr.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { buckets = null; rateErr = ""; loadRates(); }
        };
        rk.add(rr);
        col.addView(rk, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.15：令牌权限自检（scope 来自响应头，不是猜的）
        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "令牌权限自检"), new LinearLayout.LayoutParams(-1, -2));
        GroupCard tk = new GroupCard(c);
        tk.title("", -1, false, false);
        tk.head.setVisibility(View.GONE);
        if (tokenErr.length() > 0) {
            RowItem te = new RowItem(c);
            te.set("", tokenErr, "点一下重查");
            te.setIcon("info");
            te.iconColor = th.danger();
            te.right = "重试";
            te.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { tokenErr = ""; tokenInfo = null; loadToken(); }
            };
            tk.add(te);
        } else if (tokenInfo == null) {
            RowItem tb = new RowItem(c);
            tb.set("", tokenBusy ? "正在核对…" : "还没核对", "读 /user 与响应头里的授权范围，不消耗额度感知不到");
            tb.setIcon("key");
            tb.arrow = false;
            tk.add(tb);
            if (!tokenBusy && autoLoad("token")) loadToken();
        } else {
            String login = com.macang.app.core.Json.str(tokenInfo, "login");
            String scopes = com.macang.app.core.Json.str(tokenInfo, "_scopes", "");
            RowItem who = new RowItem(c);
            who.set("", "@" + (login.length() > 0 ? login : "?"),
                    "令牌识别到的账号 · 仓库数 " + com.macang.app.core.Json.i(tokenInfo, "public_repos", 0)
                            + " 公开 / " + com.macang.app.core.Json.i(tokenInfo, "total_private_repos", 0) + " 私有");
            who.setIcon("user");
            who.arrow = false;
            who.subLines(2);
            tk.add(who);
            if (scopes.trim().length() == 0) {
                RowItem ns = new RowItem(c);
                ns.set("", "读不到授权范围", "细粒度令牌不返回 x-oauth-scopes；这不等于没有权限，只是无法自查");
                ns.setIcon("info");
                ns.arrow = false;
                ns.subLines(2);
                tk.add(ns);
            } else {
                String[] arr = scopes.split(",");
                for (int i = 0; i < arr.length; i++) {
                    final String sc = arr[i].trim();
                    if (sc.length() == 0) continue;
                    RowItem sr = new RowItem(c);
                    boolean risky = "repo".equals(sc) || "delete_repo".equals(sc) || "admin:org".equals(sc)
                            || "write:org".equals(sc) || "admin:public_key".equals(sc);
                    sr.set(risky ? "!" : "●", scopeName(sc), scopeUse(sc) + (risky ? "　·　范围偏大" : ""));
                    sr.setIcon("key");
                    if (risky) sr.iconColor = th.danger();
                    sr.right = sc;
                    sr.subLines(2);
                    sr.arrow = false;
                    sr.divider = i < arr.length - 1;
                    tk.add(sr);
                }
                // 缺哪些常用 scope
                StringBuilder miss = new StringBuilder();
                if (scopes.indexOf("repo") < 0) miss.append("repo（私有仓读写）");
                if (scopes.indexOf("gist") < 0) miss.append(miss.length() > 0 ? "、" : "").append("gist（代码片段）");
                if (scopes.indexOf("read:org") < 0) miss.append(miss.length() > 0 ? "、" : "").append("read:org（组织与团队）");
                if (scopes.indexOf("notifications") < 0) miss.append(miss.length() > 0 ? "、" : "").append("notifications（通知读取）");
                RowItem mrow = new RowItem(c);
                mrow.set("", miss.length() == 0 ? "常用权限齐全" : "缺少的常用权限",
                        miss.length() == 0 ? "私有仓、片段、组织、通知都能用" : miss + " —— 对应功能会 404/403");
                mrow.setIcon(miss.length() == 0 ? "check" : "info");
                if (miss.length() > 0) mrow.iconColor = th.danger();
                mrow.arrow = false;
                mrow.subLines(3);
                mrow.divider = false;
                tk.add(mrow);
            }
        }
        RowItem tkR = new RowItem(c);
        tkR.set("", "重新核对", "换了令牌之后点一下");
        tkR.setIcon("refresh");
        tkR.right = tokenBusy ? "查中" : "刷新";
        tkR.subLines(1);
        tkR.divider = false;
        tkR.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { tokenInfo = null; tokenErr = ""; loadToken(); }
        };
        tk.add(tkR);
        col.addView(tk, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.2：接口日志入口（失败请求的环形记录，出问题不必靠复现）
        GroupCard logCard = new GroupCard(c);
        logCard.title("", -1, false, false);
        logCard.head.setVisibility(View.GONE);
        RowItem logRow = new RowItem(c);
        logRow.set("", "接口日志", com.macang.app.core.ApiLog.count() + " 条失败记录 · 可看可复制可清空");
        logRow.setIcon("issue");
        logRow.right = "查看";
        logRow.divider = false;
        logRow.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new LogsPage(host), false); }
        };
        logCard.add(logRow);
        LinearLayout.LayoutParams logLp = new LinearLayout.LayoutParams(-1, -2);
        logLp.topMargin = Ui.dpi(c, 12);
        col.addView(logCard, logLp);

        // ===== v6.12.26 调试区（「我的 → 关于」连点 5 次才出现，默认不显示） =====
        final com.macang.app.core.Store dst = com.macang.app.core.Store.get(host);
        if (dst.b("macang-dev-unlocked", false)) {
            col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
            GroupCard dev = new GroupCard(c);
            dev.title("调试（连点「关于」5 次解锁）", -1, false, false);

            boolean mock = com.macang.app.net.GhApi.mockRate();
            RowItem dm1 = new RowItem(c);
            dm1.set("", "模拟额度耗尽", "打开后按「剩余 0」处理：列表页直接给恢复时刻、不再空发请求。只影响本机判断，不动真实额度");
            dm1.setIcon("bolt");
            dm1.setRole("toggle");
            dm1.setToggle(mock);
            dm1.right = mock ? "已开" : "已关";
            dm1.subLines(2);
            dm1.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    com.macang.app.core.Store s2 = com.macang.app.core.Store.get(host);
                    boolean next = !com.macang.app.net.GhApi.mockRate();
                    s2.setB("macang-mock-rate", next);
                    host.toast(next ? "已开：列表页将按额度耗尽处理" : "已关：恢复正常请求");
                    host.rebuild();
                }
            };
            dev.add(dm1);

            long csz = com.macang.app.core.CrashLog.size(host);
            RowItem dm2 = new RowItem(c);
            dm2.set("", "崩溃日志", csz == 0 ? "还没有崩溃记录"
                    : "crash.log " + csz + " 字节，点行看全文（时间 / 版本+code / 机型 / 系统 / 线程 / 路由·页面·最近请求 / 堆栈）");
            dm2.setIcon("info");
            dm2.right = csz == 0 ? "" : "查看";
            dm2.subLines(2);
            dm2.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    // v6.12.27（D9/T25）：点行进详情页看全文（以前只能复制，手机上读不到内容）
                    host.open(new com.macang.app.page.CrashLogPage(host), false);
                }
            };
            dev.add(dm2);

            // v6.12.27（T22）：造一次可控崩溃，让崩溃头六要素真的被写出来（以前只验到入口）
            RowItem dm4 = new RowItem(c);
            dm4.set("", "故意崩一次", "在后台线程抛一个异常，写完崩溃日志后 App 会退出。重进「外观与主题」即可读崩溃日志；只用于核对崩溃头字段");
            dm4.setIcon("bolt");
            dm4.right = "执行";
            dm4.subLines(2);
            dm4.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    host.toast("3 秒后崩，重进「外观与主题」看崩溃日志");
                    new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                        public void run() {
                            Thread t = new Thread(new Runnable() {
                                public void run() {
                                    throw new IllegalStateException("[v6.12.27 调试] 故意崩一次：用于核对崩溃头六要素");
                                }
                            }, "macang-dev-crash");
                            t.start();
                        }
                    }, 3000);
                }
            };
            dev.add(dm4);

            // v6.12.27（T21）：网页壳白屏守卫的「真触发」开关
            boolean brk = dst.b(com.macang.app.MainActivity.BREAK_KEY, false);
            RowItem dm5 = new RowItem(c);
            dm5.set("", "打断网页壳服务", brk ? "已打断：进网页壳应看到原生兜底页，点「重试网页壳」会恢复"
                    : "打开后重进网页壳拿不到页面，用来验白屏守卫真的会兜底（只影响内置静态服务）");
            dm5.setIcon("info");
            dm5.setRole("toggle");
            dm5.setToggle(brk);
            dm5.right = brk ? "已开" : "已关";
            dm5.subLines(2);
            dm5.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    com.macang.app.core.Store s5 = com.macang.app.core.Store.get(host);
                    boolean next = !com.macang.app.core.Store.get(host).b(com.macang.app.MainActivity.BREAK_KEY, false);
                    s5.setB(com.macang.app.MainActivity.BREAK_KEY, next);
                    host.toast(next ? "已开：重进网页壳会白屏，守卫应兜住" : "已关：网页壳恢复正常");
                    host.rebuild();
                }
            };
            dev.add(dm5);

            RowItem dm3 = new RowItem(c);
            dm3.set("", "关闭调试开关", "隐藏这一组，需要时再连点「关于」5 次");
            dm3.setIcon("broom");
            dm3.right = "关闭";
            dm3.subLines(2);
            dm3.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    com.macang.app.core.Store s3 = com.macang.app.core.Store.get(host);
                    s3.setB("macang-dev-unlocked", false);
                    s3.setB("macang-mock-rate", false);
                    s3.setB(com.macang.app.MainActivity.BREAK_KEY, false);   // 别把「打断网页壳」留给人
                    host.toast("调试开关已关");
                    host.rebuild();
                }
            };
            dev.add(dm3);

            col.addView(dev, new LinearLayout.LayoutParams(-1, -2));
        }
        return sv;
    }

    public void onShown() { host.refreshChrome(); }

    private void loadToken() {
        tokenBusy = true;
        com.macang.app.net.GhApi.tokenCheck(new com.macang.app.net.GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                tokenBusy = false;
                tokenInfo = item;
                host.rebuild();
            }
            public void fail(int code, String msg) {
                tokenBusy = false;
                tokenErr = "自检失败：" + com.macang.app.net.GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private static String scopeName(String sc) {
        if ("repo".equals(sc)) return "仓库读写（含私有）";
        if (sc.startsWith("read:org")) return "读组织与团队";
        if (sc.startsWith("write:org")) return "写组织";
        if (sc.startsWith("admin:org")) return "组织管理";
        if ("gist".equals(sc)) return "代码片段";
        if ("notifications".equals(sc)) return "通知读取";
        if ("user".equals(sc)) return "读个人资料";
        if (sc.startsWith("delete_repo")) return "删除仓库";
        if (sc.startsWith("workflow")) return "改工作流文件";
        if (sc.startsWith("read:packages") || sc.startsWith("write:packages")) return "包管理";
        return sc;
    }

    private static String scopeUse(String sc) {
        if ("repo".equals(sc)) return "私有仓/议题/PR/发布全都能用；范围最大，泄漏后果也最大";
        if (sc.startsWith("read:org")) return "组织成员、团队列表";
        if (sc.startsWith("write:org")) return "改组织成员关系";
        if (sc.startsWith("admin:org")) return "组织级管理，一般不需要";
        if ("gist".equals(sc)) return "代码片段列表与详情";
        if ("notifications".equals(sc)) return "通知列表与已读/已完成";
        if ("user".equals(sc)) return "读你本人的资料（登录名、头像）";
        if (sc.startsWith("delete_repo")) return "删仓库；不给也能正常用";
        if (sc.startsWith("workflow")) return "推送 .github/workflows";
        return "按 GitHub 文档定义";
    }

    /** v6.12.12：一行额度（剩余 / 上限 / 重置时刻），重置按本地时间显示 */
    private RowItem rateRow(Context c, String label, Map<String, Object> o) {
        long limit = com.macang.app.core.Json.l(o, "limit", 0);
        long remain = com.macang.app.core.Json.l(o, "remaining", 0);
        long reset = com.macang.app.core.Json.l(o, "reset", 0) * 1000L;
        String when = "重置时间未知";
        if (reset > 0) {
            long d = reset - System.currentTimeMillis();
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm");
            when = "重置 " + f.format(new java.util.Date(reset))
                    + (d > 0 ? "（" + (d / 60000 + 1) + " 分钟后）" : "（已过，等涨回）");
        }
        RowItem r = new RowItem(c);
        r.set("", label, limit == 0 ? "这个令牌没有这桶额度" : (remain + " / " + limit + "　·　" + when));
        r.setIcon("bolt");
        r.arrow = false;
        r.subLines(2);
        if (limit > 0 && remain * 10 <= limit) r.iconColor = th.danger();
        return r;
    }

    private void loadRates() {
        if (rateBusy) return;
        rateBusy = true;
        host.rebuild();
        com.macang.app.net.GhApi.rateBuckets(new com.macang.app.net.GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                rateBusy = false;
                buckets = item;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                rateBusy = false;
                rateErr = "取额度失败：" + com.macang.app.net.GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    /** v6.12.20：读安装包真实路径并在统一线程池里算 SHA-256（不裸起线程） */
    private void loadPkg() {
        pkgBusy = true;
        try {
            pkgPath = host.getApplicationInfo().sourceDir;
        } catch (Throwable e) {
            pkgPath = "";
        }
        final String path = pkgPath;
        com.macang.app.core.Http.pool().execute(new Runnable() {
            public void run() {
                String sha = "";
                long size = -1;
                try {
                    java.io.File f = new java.io.File(path);
                    size = f.length();
                    java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                    java.io.FileInputStream in = new java.io.FileInputStream(f);
                    try {
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
                    } finally {
                        in.close();
                    }
                    byte[] d = md.digest();
                    StringBuilder b = new StringBuilder();
                    for (byte x : d) b.append(String.format("%02x", x));
                    sha = b.toString();
                } catch (Throwable ignored) { }
                final String fsha = sha;
                final long fsz = size;
                new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                    public void run() {
                        pkgSha = fsha;
                        pkgSize = fsz;
                        pkgBusy = false;
                        host.rebuild();
                    }
                });
            }
        });
    }

    private static String kbText(long b) {
        if (b < 0) return "未知";
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(java.util.Locale.US, "%.1f KB", b / 1024.0);
        return String.format(java.util.Locale.US, "%.2f MB", b / 1048576.0);
    }

    private void copyText(String s) {
        android.content.ClipboardManager cm =
                (android.content.ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-pkg", s));
    }

    private String ver() {
        try {
            return host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "";
        }
    }
}
