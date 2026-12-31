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
 * SSH / GPG 公钥管理：新增与删除（原生，v6.12.31）。
 *
 * 定位到的缺陷：SshKeysPage 只列公钥，新增与删除都 openWeb。账号安全写操作最不该丢去网页，
 * 正解：`POST /user/keys`（title + key）与 `DELETE /user/keys/{id}`，删除二次确认。
 */
public class SshKeyEditPage extends Page {

    private final List<Map<String, Object>> keys = new ArrayList<Map<String, Object>>();
    private boolean loaded = false, busy = false;
    private String err = "", note = "";

    public SshKeyEditPage(NativeActivity h) {
        super(h);
    }

    public String title() { return "管理公钥"; }

    public String subtitle() { return "新增 / 删除"; }

    public String path() { return "#/settings/keys/edit"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); loaded = false; keys.clear(); err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (!loaded && !busy && autoLoad("main")) load();

        TextView tip = Ui.label(c, th, busy ? "正在取公钥…" : (err.length() > 0 ? err
                : (note.length() > 0 ? note : keys.size() + " 把公钥 · 新增与删除都在本页完成")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        GroupCard g = new GroupCard(c);
        g.title("", -1, false, false);
        g.head.setVisibility(View.GONE);
        if (keys.isEmpty()) {
            RowItem r = new RowItem(c);
            r.set("", busy ? "读取中…" : "还没有公钥", "点下面「新增公钥」贴一把");
            r.setIcon("key");
            r.arrow = false;
            r.subLines(2);
            g.add(r);
        }
        for (final Map<String, Object> m : keys) {
            long id = Json.l(m, "id", 0);
            String title = Json.str(m, "title");
            String key = Json.str(m, "key");
            String fp = key.length() > 60 ? "…" + key.substring(key.length() - 40) : key;
            RowItem r = new RowItem(c);
            r.set("", title.length() > 0 ? title : ("公钥 " + id), fp);
            r.setIcon("key");
            r.danger = true;
            r.right = "删除";
            r.subLines(2);
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { askDelete(Json.l(m, "id", 0), Json.str(m, "title")); }
            };
            g.add(r);
        }
        col.addView(g, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard ops = new GroupCard(c);
        ops.title("", -1, false, false);
        ops.head.setVisibility(View.GONE);
        RowItem add = new RowItem(c);
        add.set("", "新增公钥", "先填标题，再贴 ssh-ed25519 / ssh-rsa 整行");
        add.setIcon("key");
        add.right = "新增";
        add.subLines(2);
        add.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { askAdd(); }
        };
        ops.add(add);
        RowItem back = new RowItem(c);
        back.set("", "回到公钥列表", "指纹与创建时间在那儿");
        back.setIcon("key");
        back.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new SshKeysPage(host), false); }
        };
        ops.add(back);
        col.addView(ops, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void askAdd() {
        host.prompt("新公钥的标题", "例如 笔记本 / 云主机", "新公钥", new NativeActivity.OnText() {
            public void onText(final String title) {
                host.prompt("粘贴公钥", "整行，以 ssh-ed25519 / ssh-rsa / ecdsa- 开头", "", new NativeActivity.OnText() {
                    public void onText(String key) {
                        String k = key == null ? "" : key.trim();
                        if (!(k.startsWith("ssh-") || k.startsWith("ecdsa-"))) {
                            host.toast("看着不像公钥（应以 ssh- / ecdsa- 开头）");
                            return;
                        }
                        doAdd(title, k);
                    }
                });
            }
        });
    }

    private void doAdd(String title, String key) {
        busy = true;
        note = "";
        host.rebuild();
        GhApi.addSshKey(title, key, new GhApi.ObjCb() {
            public void ok(Map<String, Object> m, boolean fromCache) {
                busy = false;
                note = "已新增：" + Json.str(m, "title");
                loaded = false;
                keys.clear();
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                note = "新增失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private void askDelete(final long id, final String title) {
        host.confirm("删除公钥？", (title.length() > 0 ? title : ("#" + id)) + "\n删除后这把它再也登不进来了。",
                new Runnable() {
                    public void run() {
                        busy = true;
                        host.rebuild();
                        GhApi.deleteSshKey(id, new com.macang.app.core.Http.Cb() {
                            public void done(com.macang.app.core.Http.Resp r) {
                                busy = false;
                                if (r.ok() || r.code == 204) {
                                    note = "已删除";
                                    loaded = false;
                                    keys.clear();
                                } else {
                                    note = "删除失败：" + GhApi.errText(r.code, r.msg());
                                }
                                host.rebuild();
                            }
                        });
                    }
                });
    }

    private void load() {
        busy = true;
        err = "";
        GhApi.sshKeys(new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> l, boolean fromCache) {
                busy = false;
                loaded = true;
                keys.clear();
                if (l != null) keys.addAll(l);
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                loaded = true;
                err = "取公钥失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
