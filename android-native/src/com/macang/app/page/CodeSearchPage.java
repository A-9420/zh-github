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

        if (kw.length() > 0 && items.isEmpty() && !busy && err.length() == 0) load();
        return sv;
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
