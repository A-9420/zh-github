package com.macang.app.page;

import android.content.ClipboardManager;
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
 * SSH 公钥（原生只读，v6.12.23）。
 *
 * 定位到的缺陷：想知道「这台机器/这个账号挂了哪些公钥」只能开网页版。
 * `GET /user/keys` 给 id / title / key / created_at，读出来核对指纹就够了。
 *
 * 边界：新增与删除公钥是**账号安全写操作**，一律留网页版 —— 原生不做。
 */
public class SshKeysPage extends Page {

    private final List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";

    public SshKeysPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "SSH 公钥"; }

    public String subtitle() { return items.isEmpty() ? "只读" : items.size() + " 把（只读）"; }

    public String path() { return "#/ghx/keys"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); items.clear(); err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (items.isEmpty() && !busy && err.length() == 0 && autoLoad("b1")) load();

        TextView tip = Ui.label(c, th, busy ? "正在取公钥…" : (err.length() > 0 ? err
                : (items.isEmpty() ? "没挂公钥" : items.size() + " 把 · 点一行复制该公钥")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (!items.isEmpty()) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard g = new GroupCard(c);
            g.title("", -1, false, false);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : items) {
                String title = Json.str(m, "title");
                String key = Json.str(m, "key");
                String at = Json.str(m, "created_at");
                RowItem r = new RowItem(c);
                r.set("", title.length() > 0 ? title : "（没有标题的公钥）",
                        shortKey(key) + (at.length() >= 10 ? "　·　建于 " + at.substring(0, 10) : ""));
                r.setIcon("key");
                r.right = "复制";
                r.subLines(2);
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("macang-ssh",
                                Json.str(m, "key")));
                        host.toast("公钥已复制");
                    }
                };
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard note = new GroupCard(c);
        note.title("", -1, false, false);
        note.head.setVisibility(View.GONE);
        RowItem n = new RowItem(c);
        n.set("", "新增 / 删除公钥", "原生写操作：POST /user/keys 与 DELETE /user/keys/{id}，删除二次确认");
        n.setIcon("plus");
        n.right = "管理";
        n.subLines(2);
        n.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new SshKeyEditPage(host), false); }
        };
        note.add(n);
        col.addView(note, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    /** ssh-rsa AAAA…xz user@host → 只留算法与首尾，中间省略 */
    private static String shortKey(String key) {
        if (key == null || key.length() == 0) return "（空公钥）";
        String[] p = key.split(" ");
        String alg = p.length > 0 ? p[0] : "ssh";
        String body = p.length > 1 ? p[1] : "";
        String tail = body.length() > 12 ? body.substring(body.length() - 8) : body;
        String head = body.length() > 16 ? body.substring(0, 8) : body;
        return alg + " " + head + "…" + tail;
    }

    private void load() {
        busy = true;
        err = "";
        GhApi.sshKeys(new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items.clear();
                if (list != null) items.addAll(list);
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取公钥失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
