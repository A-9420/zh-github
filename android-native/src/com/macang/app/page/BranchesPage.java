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
 * 仓库分支列表（原生，v6.12.4）。
 *
 * 定位到的缺陷：想确认「这条分支还在不在、哪条是默认、受不受保护」只能开网页版；
 * `/repos/{full}/branches` 返回的就是一份分支表（名字 / 保护位 / 最新提交 sha），原生直列。
 * 切分支 / 建分支会直接改变仓库状态，不在原生做，仍留网页版。
 */
public class BranchesPage extends Page {

    private final String full;
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";
    private String defBranch = "";

    public BranchesPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "分支"; }

    public String subtitle() { return full; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public String path() { return "#/ghx/repo/" + full + "/branches"; }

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

        TextView tip = Ui.label(c, th, busy ? "正在取分支…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "还没有分支" : items.size() + " 条分支")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard g = new GroupCard(c);
            g.title("分支", items.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (Map<String, Object> m : items) {
                final String name = Json.str(m, "name");
                boolean prot = Json.bool(m, "protected", false);
                String sha = Json.str(Json.obj(m.get("commit")), "sha");
                boolean isDef = name.length() > 0 && name.equals(defBranch);
                RowItem r = new RowItem(c);
                r.set("", name, (sha.length() >= 7 ? sha.substring(0, 7) : sha)
                        + (prot ? "　·　受保护" : "") + (isDef ? "　·　默认分支" : ""));
                r.setIcon(isDef ? "check" : "fork");
                r.right = "复制";
                r.subLines(1);
                // v6.12.19：点行 = 复制分支名；v6.12.31 长按 = 以该分支为 ref 进代码树（不再走网页版）
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        android.content.ClipboardManager cm =
                                (android.content.ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-branch", name));
                        host.toast("已复制分支名：" + name);
                    }
                };
                r.setOnLongClickListener(new View.OnLongClickListener() {
                    public boolean onLongClick(View v) {
                        // v6.12.31：长按 = 用这个分支当 ref 打开代码树（原生 FilesPage 已支持任意 ref）
                        host.open(new FilesPage(host, full, "", name), false);
                        return true;
                    }
                });
                g.add(r);

            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        if (items.isEmpty() && !busy && autoLoad("b1")) load();
        return sv;
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        // 默认分支：先拿仓库详情（有缓存，秒回），再取分支表
        GhApi.repo(full, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                defBranch = Json.str(item, "default_branch", "main");
                fetchBranches();
            }

            public void fail(int code, String msg) { fetchBranches(); }
        });
    }

    private void fetchBranches() {
        GhApi.branches(full, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取分支失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
