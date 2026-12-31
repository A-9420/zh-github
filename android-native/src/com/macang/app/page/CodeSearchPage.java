package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.EditText;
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
 * 仓库内代码搜索（原生，v6.12.3）。
 *
 * 定位到的缺陷：仓库页搜索只能去网页版；`/search/code?q=kw+repo:{full}` 明确支持按仓库限定，
 * 返回的就是文件路径 + 命中文件名，原生列得出来，点一条再进网页版看具体行（代码着色与上下文留 H5）。
 * 注意：代码搜索对未索引的小仓库可能返回 0 条，这是 GitHub 侧限制，不是本 App 的错——提示里说清楚。
 */
public class CodeSearchPage extends Page {

    private final String full;
    private String kw = "";
    // v6.12.10：路径过滤（对应网页版搜索框里的 path: 限定）
    private String pathFilter = "";
    private EditText pathE;
    // v6.12.11：目录选择器（不用手打路径；点目录逐级进去，选定只取这一层）
    private boolean dirOpen = false;
    private String dirPath = "";
    private List<Map<String, Object>> dirItems = new ArrayList<Map<String, Object>>();
    private boolean dirBusy = false;
    private String dirErr = "";
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";
    private EditText input;

    public CodeSearchPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "仓库内搜索"; }

    public String subtitle() { return full; }

    public String[] actions() { return new String[]{"theme"}; }

    public String path() { return "#/ghx/repo/" + full + "/search"; }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 8), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        input = Ui.edit(c, th, "关键词（文件名或内容）");
        input.setText(kw);
        bar.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView go = Ui.button(c, th, "搜");
        LinearLayout prow = new LinearLayout(c);
        prow.setOrientation(LinearLayout.HORIZONTAL);
        pathE = Ui.edit(c, th, "只看某个目录（可留空），如 src/com/macang/app/page");
        pathE.setText(pathFilter);
        prow.addView(pathE, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView pgo = Ui.button(c, th, "限定");
        pgo.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pathFilter = pathE.getText().toString().trim();
                kw = input.getText().toString().trim();
                items.clear();
                err = "";
                host.rebuild();
            }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(Ui.dpi(c, 64), -2);
        plp.leftMargin = Ui.dpi(c, 8);
        prow.addView(pgo, plp);
        LinearLayout.LayoutParams ptop = new LinearLayout.LayoutParams(-1, -2);
        ptop.topMargin = Ui.dpi(c, 6);
        col.addView(prow, ptop);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                kw = input.getText().toString().trim();
                if (pathE != null) pathFilter = pathE.getText().toString().trim();
                items.clear();
                err = "";
                host.rebuild();
            }
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(Ui.dpi(c, 64), -2);
        glp.leftMargin = Ui.dpi(c, 8);
        bar.addView(go, glp);
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, busy ? "正在搜…" : (err.length() > 0 ? err
                : (kw.length() == 0 ? "在这个仓库里找代码：输关键词后点「搜」"
                : (items.size() == 0 ? "没搜到（小仓库可能未被索引，可去网页版试）"
                : items.size() + " 个文件命中 · 点一条直接看全文（带行号）"))));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        if (pathFilter.length() > 0) {
            TextView pt = Ui.label(c, th, "已限定路径：" + pathFilter + "（按路径前缀匹配，不是通配符）");
            pt.setTextColor(th.faint());
            pt.setPadding(0, Ui.dpi(c, 6), 0, 0);
            col.addView(pt, new LinearLayout.LayoutParams(-1, -2));
        }

        // v6.12.11：目录选择器。手打路径容易拼错，这里按仓库真实目录逐级点
        col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
        GroupCard dg = new GroupCard(c);
        dg.title("按目录限定", -1, false, false);
        dg.head.setVisibility(View.GONE);
        RowItem dOpen = new RowItem(c);
        dOpen.set("", dirOpen ? "正在选目录：" + (dirPath.length() == 0 ? "仓库根" : dirPath) : "选一个目录",
                dirOpen ? "点目录进去，或点「用这个目录」直接限定" : "不用手打路径，按仓库真实目录一步步点");
        dOpen.setIcon("folder");
        dOpen.right = dirOpen ? "收起" : "选目录";
        dOpen.divider = true;
        dOpen.subLines(2);
        dOpen.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                dirOpen = !dirOpen;
                if (dirOpen && dirItems.isEmpty() && !dirBusy && autoLoad("dirs")) loadDirs();
                host.rebuild();
            }
        };
        dg.add(dOpen);
        if (dirOpen) {
            if (dirErr.length() > 0) {
                RowItem er = new RowItem(c);
                er.set("", dirErr, "点一下重试");
                er.setIcon("info");
                er.right = "重试";
                er.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { loadDirs(); }
                };
                dg.add(er);
            }
            if (dirPath.length() > 0) {
                RowItem up = new RowItem(c);
                int i = dirPath.lastIndexOf('/');
                final String parent = i > 0 ? dirPath.substring(0, i) : "";
                up.set("", "返回上级", parent.length() == 0 ? "回到仓库根" : "到 " + parent);
                up.setIcon("refresh");
                up.right = "上级";
                up.subLines(1);
                up.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { dirPath = parent; dirItems = new ArrayList<Map<String, Object>>(); loadDirs(); }
                };
                dg.add(up);
            }
            RowItem use = new RowItem(c);
            use.set("", dirPath.length() == 0 ? "用仓库根（不限路径）" : "用这个目录：" + dirPath,
                    "只搜这一层以下（path: 前缀匹配）");
            use.setIcon("check");
            use.right = "采用";
            use.subLines(2);
            use.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    pathFilter = dirPath;
                    if (pathE != null) pathE.setText(pathFilter);
                    dirOpen = false;
                    kw = input.getText().toString().trim();
                    items.clear();
                    err = "";
                    host.rebuild();
                }
            };
            dg.add(use);

            int dirs = 0;
            for (Map<String, Object> m : dirItems) {
                if (!"dir".equals(Json.str(m, "type"))) continue;
                dirs++;
                final String p2 = Json.str(m, "path");
                RowItem r = new RowItem(c);
                r.set("", Json.str(m, "name"), p2);
                r.setIcon("folder");
                r.right = "进入";
                r.subLines(1);
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { dirPath = p2; dirItems = new ArrayList<Map<String, Object>>(); loadDirs(); }
                };
                dg.add(r);
            }
            if (dirs == 0 && !dirBusy && dirErr.length() == 0 && !dirItems.isEmpty()) {
                RowItem none = new RowItem(c);
                none.set("", "这一层没有子目录", "可以直接「用这个目录」");
                none.setIcon("info");
                none.arrow = false;
                none.divider = false;
                dg.add(none);
            }
            if (dirBusy) {
                RowItem lb = new RowItem(c);
                lb.set("", "正在取目录…", "");
                lb.setIcon("refresh");
                lb.arrow = false;
                lb.divider = false;
                dg.add(lb);
            }
        }
        col.addView(dg, new LinearLayout.LayoutParams(-1, -2));
        tip.setPadding(0, Ui.dpi(c, 10), 0, 0);
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard g = new GroupCard(c);
            g.title("命中文件", items.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (Map<String, Object> m : items) {
                final String path2 = Json.str(m, "path");
                String name = Json.str(m, "name");
                RowItem r = new RowItem(c);
                r.set("", name.length() > 0 ? name : path2, path2);
                r.setIcon("code");
                r.right = "看";
                r.subLines(2);
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        // v6.12.6：命中文件直开原生预览（带行号），不再等 WebView
                        host.open(new FilePage(host, full, path2), false);
                    }
                };
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        if (kw.length() > 0 && items.isEmpty() && !busy && err.length() == 0 && autoLoad("b1")) load();
        return sv;
    }

    /** v6.12.11：取当前目录的子目录（/contents/{path}；409/404 多为空仓库或路径不存在） */
    private void loadDirs() {
        if (dirBusy) return;
        dirBusy = true;
        dirErr = "";
        host.rebuild();
        GhApi.contents(full, dirPath, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                dirBusy = false;
                dirItems = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                dirBusy = false;
                dirItems = new ArrayList<Map<String, Object>>();
                dirErr = "取目录失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.codeSearch(kw, full, pathFilter, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "仓库内搜索失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
