package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.ApiLog;
import com.macang.app.core.Http;
import com.macang.app.core.Updater;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.Map;

/**
 * 缓存与额度总览（原生，v6.12.7）。
 *
 * 定位到的缺陷：这些数字散在「设置 → 运行状态」一行里、缓存分组在 CachePage、接口日志在 LogsPage，
 * 出问题时要在三个页面之间来回跳。本页把「本机状态一屏看完」：
 * 缓存总量与各模块、接口额度剩余与重置时刻、线程池规模、令牌、版本与构建号。
 */
public class StatusPage extends Page {

    private boolean busy = false;

    public StatusPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "缓存与额度"; }

    public String subtitle() { return "本机运行状态一屏"; }

    public String path() { return "#/ghx/status"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        // 接口额度
        GroupCard quota = new GroupCard(c);
        quota.title("接口额度", -1, false, false);
        quota.head.setVisibility(View.GONE);
        int remain = GhApi.rateRemain, limit = GhApi.rateLimit;
        RowItem q1 = new RowItem(c);
        q1.set("", "剩余 / 上限", remain < 0 ? "还没取到（先刷新任意页面）"
                : (Ui.num(remain) + " / " + Ui.num(limit)));
        q1.setIcon("bolt");
        q1.arrow = false;
        quota.add(q1);
        RowItem q2 = new RowItem(c);
        String resetTxt = "";
        if (GhApi.rateResetAt > 0) {
            // v6.12.24：rateResetAt 是毫秒（GhApi 里把 x-ratelimit-reset 的秒 ×1000 存下来），
            // 这里原来又按「秒」减一次 System.currentTimeMillis()/1000，差值成了 1.79e12，
            // 真机显示成「29948641490 分钟后重置」。统一用毫秒算。
            long left = GhApi.rateResetAt - System.currentTimeMillis();
            resetTxt = left > 0 ? (left / 60000L + 1) + " 分钟后重置（" + hhmm(GhApi.rateResetAt) + "）"
                    : "已过重置时刻，刷新即可";
        }
        q2.set("", "重置", resetTxt.length() > 0 ? resetTxt : "还没取到");
        q2.setIcon("refresh");
        q2.arrow = false;
        q2.divider = false;
        quota.add(q2);
        // v6.12.34：退避中的接口（连续失败进入 2s/5s/15s 退避，状态一目了然）
        String bo = GhApi.backoffSummary();
        RowItem q3 = new RowItem(c);
        q3.set("", "退避中", bo.length() == 0 ? "没有（所有接口正常）" : ("\n" + bo));
        q3.setIcon("server");
        q3.arrow = false;
        q3.divider = false;
        quota.add(q3);
        col.addView(quota, new LinearLayout.LayoutParams(-1, -2));

        // 缓存
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard cache = new GroupCard(c);
        cache.title("缓存", -1, false, false);
        cache.head.setVisibility(View.GONE);
        RowItem c1 = new RowItem(c);
        c1.set("", "总量", store.cacheStat());
        c1.setIcon("box");
        c1.arrow = false;
        cache.add(c1);
        try {
            Map<String, long[]> groups = store.cacheGroups();
            int i = 0;
            for (Map.Entry<String, long[]> e : groups.entrySet()) {
                long[] v = e.getValue();
                RowItem r = new RowItem(c);
                r.set("", e.getKey(), (v == null ? 0 : v[0]) + " 条 · " + kb(v == null ? 0 : v[1]));
                r.setIcon("zip");
                r.arrow = false;
                r.subLines(1);
                i++;
                if (i == groups.size()) r.divider = false;
                cache.add(r);
            }
        } catch (Throwable ignore) { }
        col.addView(cache, new LinearLayout.LayoutParams(-1, -2));

        // 本机
        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard local = new GroupCard(c);
        local.title("本机", -1, false, false);
        local.head.setVisibility(View.GONE);
        RowItem l1 = new RowItem(c);
        l1.set("", "线程池", Http.poolInfo());
        l1.setIcon("server");
        l1.arrow = false;
        l1.subLines(2);
        local.add(l1);
        RowItem l2 = new RowItem(c);
        l2.set("", "令牌", store.logged() ? ("已存（@" + (store.user().length() > 0 ? store.user() : "未知") + "）")
                : "未登录");
        l2.setIcon("key");
        l2.arrow = false;
        local.add(l2);
        RowItem l3 = new RowItem(c);
        l3.set("", "版本", Updater.verName(c) + " / code " + Updater.verCode(c));
        l3.setIcon("info");
        l3.arrow = false;
        l3.divider = false;
        local.add(l3);
        col.addView(local, new LinearLayout.LayoutParams(-1, -2));

        // 入口
        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        GroupCard ops = new GroupCard(c);
        ops.title("", -1, false, false);
        ops.head.setVisibility(View.GONE);
        RowItem clear = new RowItem(c);
        clear.set("", "按模块清缓存", "分组明细与单清都在里面");
        clear.setIcon("broom");
        clear.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new CachePage(host), false); }
        };
        ops.add(clear);
        RowItem logs = new RowItem(c);
        logs.set("", "接口日志", "最近 " + ApiLog.count() + " 条请求（失败会自动入库）");
        logs.setIcon("info");
        logs.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new LogsPage(host), false); }
        };
        ops.add(logs);
        col.addView(ops, new LinearLayout.LayoutParams(-1, -2));

        // 额度可能还没抓过：进来就顺手打一次 /rate_limit 由 GhApi 记录（懒取，失败不打扰）
        if (GhApi.rateRemain < 0 && !busy && autoLoad("quota")) fetchQuota();
        return sv;
    }

    private void fetchQuota() {
        busy = true;
        Http.get("https://api.github.com/rate_limit", store.token(), 15000, new Http.Cb() {
            public void done(Http.Resp r) {
                busy = false;
                if (r.ok()) host.rebuild();
            }
        });
    }

    private static String kb(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format("%.1f KB", b / 1024.0);
        return String.format("%.1f MB", b / 1024.0 / 1024.0);
    }

    /** v6.12.24：入参统一为毫秒（以前传的是秒，乘 1000 后时间戳被放大成 1.79e12 年） */
    private static String hhmm(long ms) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA);
        return f.format(new java.util.Date(ms));
    }

}
