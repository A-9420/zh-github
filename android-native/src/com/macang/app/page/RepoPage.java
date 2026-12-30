package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.List;
import java.util.Map;

/**
 * 仓库详情（原生）：概览 + 快捷入口。
 * 代码 / 提交 / 问题 / 合并 / 富文本说明 → 交回 H5（这些域需要 Markdown、diff、WebView，永久留 H5）；
 * 发布 → 原生 ReleasesPage。
 */
public class RepoPage extends Page {

    private final String full;
    private Map<String, Object> data;

    public RepoPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return full.indexOf('/') >= 0 ? full.substring(full.indexOf('/') + 1) : full; }

    public String subtitle() { return full; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { store.clearCache(); load(); }   // v6.5.0：详情页刷新也先清快照
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 8), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        GroupCard info = new GroupCard(c);
        info.title(full, -1, false, false);
        info.head.setVisibility(View.GONE);

        GhApi.Repo r = data == null ? null : GhApi.repoOf(data);
        String desc = r == null || r.desc == null || r.desc.length() == 0 ? "（无简介）" : r.desc;
        RowItem d = new RowItem(c);
        d.set("", "简介", desc);
        d.setIcon("book");
        d.arrow = false;
        d.subLines(2);
        info.add(d);

        RowItem stat = new RowItem(c);
        stat.set("", "统计", (r == null ? "" : "★" + Ui.num(r.stars) + "   ⑂" + Ui.num(r.forks)
                + "   " + (r.lang.length() > 0 ? r.lang : "未标注语言")
                + (r.private_ ? "   · 私有" : "") + (r.archived ? "   · 已归档" : "")));
        stat.setIcon(r == null ? "star" : (r.archived ? "archive" : (r.private_ ? "lock" : (r.fork ? "fork" : "star"))));
        stat.arrow = false;
        info.add(stat);

        RowItem upd = new RowItem(c);
        upd.set("", "最近更新", r == null ? "" : (r.rel() + "　·　默认分支 " + r.defaultBranch));
        upd.setIcon("refresh");
        upd.arrow = false;
        info.add(upd);
        col.addView(info, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        col.addView(GroupCard.section(c, "动作"), new LinearLayout.LayoutParams(-1, -2));

        GroupCard ops = new GroupCard(c);
        ops.title("", -1, false, false);
        ops.head.setVisibility(View.GONE);
        final String hx = "#/ghx/" + full;
        ops.add(go("star", "星标 / 取消星标", "在网页版完成（需星标列表联动）", hx));
        ops.add(go("fork", "复刻", "创建复刻仓库", hx));
        ops.add(go("link", "分享", "复制或分享仓库链接", hx));
        col.addView(ops, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "分区（未原生化域交回网页版）"), new LinearLayout.LayoutParams(-1, -2));

        GroupCard tabs = new GroupCard(c);
        tabs.title("", -1, false, false);
        tabs.head.setVisibility(View.GONE);
        final RowItem rel = new RowItem(c);
        rel.set("", "发布", "版本与安装包（原生页）");
        rel.setIcon("tag");
        rel.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new ReleasesPage(host, full), false); }
        };
        tabs.add(rel);
        for (String[] t : new String[][]{{"code", "代码", "code"}, {"commit", "提交", "commits"}, {"issue", "问题", "issues"},
                {"pull", "合并", "pulls"}, {"bolt", "Actions", "actions"}, {"gear", "设置", "settings"}}) {
            tabs.add(go(t[0], t[1], "在网页版打开", hx + "/" + t[2]));
        }
        col.addView(tabs, new LinearLayout.LayoutParams(-1, -2));

        if (data == null) load();
        return sv;
    }

    private RowItem go(String icon, String title, String sub, final String hash) {
        RowItem r = new RowItem(host);
        r.set("", title, sub);
        r.setIcon(icon);
        r.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.openWeb(hash); }
        };
        return r;
    }

    private void load() {
        GhApi.repo(full, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                data = item;
                if (!fromCache) host.rebuild();
            }

            public void fail(int code, String msg) {
                host.toast(code == 404 ? "仓库不存在或无权访问" : "加载失败：" + msg);
            }
        });
    }

    public void onShown() {
        host.refreshChrome();
    }
}
