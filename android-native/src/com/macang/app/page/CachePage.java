package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 缓存管理（原生，v6.12.3）。
 *
 * 定位到的缺陷：v6.12.1 只在设置里给了一行「缓存快照 N 条 · X KB」和一个全清按钮 ——
 * 用户既不知道是哪一块占了空间，也不能只清一块：只剩「全清」一个粗动作，
 * 清完所有列表下次进页面都要重新拉，代价过大就不敢点。这里按模块分组（我的仓库 / 热门 / 发布 / 星标…），
 * 逐组给条数与体积，可单清也可全清。
 */
public class CachePage extends Page {

    private String note = "";

    public CachePage(NativeActivity h) {
        super(h);
    }

    public String title() { return "缓存管理"; }

    public String subtitle() { return "按模块清，不用全清"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public String path() { return "#/ghx/cache"; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { note = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        final Map<String, long[]> groups = store.cacheGroups();
        long totalN = 0, totalB = 0;
        for (long[] v : groups.values()) { totalN += v[0]; totalB += v[1]; }

        TextView head = Ui.label(c, th, note.length() > 0 ? note
                : "共 " + totalN + " 条快照 · " + kb(totalB) + "（清掉不会丢账号与令牌）");
        head.setTextColor(note.length() > 0 ? th.ok_() : th.sub());
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        if (groups.isEmpty()) {
            TextView em = Ui.label(c, th, "还没有缓存（进任意列表后会写快照）");
            col.addView(em, new LinearLayout.LayoutParams(-1, -2));
            return sv;
        }

        col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
        GroupCard g = new GroupCard(c);
        g.title("按模块", groups.size(), false, true);
        g.head.setVisibility(View.GONE);
        for (final Map.Entry<String, long[]> e : new LinkedHashMap<String, long[]>(groups).entrySet()) {
            final String name = e.getKey();
            long[] v = e.getValue();
            RowItem r = new RowItem(c);
            // v6.12.14：条数 / 体积 / 占总缓存的比例 / 最后写入时刻（看得出是不是死快照）
            int pct = totalB <= 0 ? 0 : (int) Math.round(v[1] * 100.0 / totalB);
            r.set("", name, v[0] + " 条 · " + kb(v[1]) + " · 占 " + pct + "%"
                    + (v.length > 2 && v[2] > 0 ? " · 最后 " + time(v[2]) : " · 无写入时刻"));
            r.setIcon("broom");
            r.right = "清";
            r.subLines(1);
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    store.clearCacheGroup(name);
                    note = "已清「" + name + "」";
                    host.rebuild();
                }
            };
            g.add(r);
        }
        col.addView(g, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        TextView all = Ui.button(c, th, "全部清空（" + totalN + " 条 / " + kb(totalB) + "）");
        all.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                store.clearCache();
                note = "已清空全部缓存";
                host.rebuild();
                host.toast("缓存已清空");
            }
        });
        col.addView(all, new LinearLayout.LayoutParams(-1, -2));

        TextView hint = Ui.label(c, th, "快照只是列表 JSON（用于秒开），清掉后下次进页面重新拉，不影响登录状态。");
        col.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    /** 体积大的排前面（清理时先看占地方的） */
    private static Map<String, long[]> sortByBytes(Map<String, long[]> in) {
        java.util.List<Map.Entry<String, long[]>> es = new java.util.ArrayList<Map.Entry<String, long[]>>(in.entrySet());
        java.util.Collections.sort(es, new java.util.Comparator<Map.Entry<String, long[]>>() {
            public int compare(Map.Entry<String, long[]> a, Map.Entry<String, long[]> b) {
                return Long.compare(b.getValue()[1], a.getValue()[1]);
            }
        });
        Map<String, long[]> out = new java.util.LinkedHashMap<String, long[]>();
        for (Map.Entry<String, long[]> e : es) out.put(e.getKey(), e.getValue());
        return out;
    }

    private static String time(long ms) {
        try {
            return new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(new java.util.Date(ms));
        } catch (Throwable e) {
            return "—";
        }
    }

    private String kb(long bytes) {
        if (bytes >= 1024 * 1024) return String.format(Locale.US, "%.1f MB", bytes / 1048576.0);
        if (bytes >= 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return bytes + " B";
    }
}
