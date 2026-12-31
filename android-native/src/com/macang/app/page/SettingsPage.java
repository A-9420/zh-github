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

/** 设置（原生）：主题、强调色、字号、密度、单色字体、换行。改完即时生效并回写。 */
public class SettingsPage extends Page {

    public SettingsPage(NativeActivity h) {
        super(h);
    }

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
        col.addView(mode, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "强调色（全应用生效）"), new LinearLayout.LayoutParams(-1, -2));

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

        return sv;
    }

    public void onShown() { host.refreshChrome(); }

    private String ver() {
        try {
            return host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "";
        }
    }
}
