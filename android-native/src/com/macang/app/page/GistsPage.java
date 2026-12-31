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
 * 我的代码片段（Gist，原生，v6.12.3）。
 *
 * 定位到的缺陷：Gist 在原生侧完全没有入口，`GET /gists` 也没封 —— 想在手机上翻一下自己存的片段
 * 必须开网页版。Gist 结构简单（描述 + 文件表 + 是否公开），原生直接列；
 * 新建 / 编辑 / 删除仍留网页版（要按文件逐个提交内容，不合适在原生做半套）。
 */
public class GistsPage extends Page {

    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";

    public GistsPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "代码片段"; }

    public String subtitle() { return "我的 Gist"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public String path() { return "#/ghx/gists"; }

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

        TextView tip = Ui.label(c, th, busy ? "正在取片段…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "还没有存过片段" : items.size() + " 个片段 · 点一个去网页版看内容")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));
        // v6.12.34：首次取数、一条数据都没有时先出骨架，别让整页空着
        if (busy && items.isEmpty()) col.addView(com.macang.app.ui.Skeleton.list(c, th, 5),
                new LinearLayout.LayoutParams(-1, -2));

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard g = new GroupCard(c);
            g.title("片段", items.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (Map<String, Object> m : items) {
                final String id = Json.str(m, "id");
                String desc = Json.str(m, "description");
                boolean pub = Json.bool(m, "public", false);
                String upd = Json.str(m, "updated_at");
                List<Object> files = Json.arr(m.get("files"));
                StringBuilder fn = new StringBuilder();
                for (Object o : files) {
                    String nm = Json.str(Json.obj(o), "filename");
                    if (nm.length() == 0) continue;
                    if (fn.length() > 0) fn.append(" · ");
                    fn.append(nm);
                }
                RowItem r = new RowItem(c);
                r.set("", desc.length() > 0 ? desc : (fn.length() > 0 ? fn.toString() : "（无描述片段）"),
                        (pub ? "公开" : "私密") + "　·　" + files.size() + " 个文件"
                                + (upd.length() >= 10 ? "　·　" + upd.substring(0, 10) : ""));
                r.setIcon(pub ? "globe" : "lock");
                r.right = "看";
                r.subLines(2);
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (id.length() == 0) return;
                        // v6.12.5：详情原生化（多文件切换 + 等宽预览），不再整段甩网页版
                        host.open(new GistPage(host, id), false);
                    }
                };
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
        GhApi.gists(new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取片段失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
