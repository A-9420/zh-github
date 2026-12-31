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

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 仓库危险区：归档 / 取消归档 / 删除（原生，v6.12.31）。
 *
 * 定位到的缺陷：RepoSettingsPage 的「危险区」一直 openWeb。删除仓库是不可逆写操作，
 * 偏偏又最不该丢去浏览器（手滑就会点错仓库）——这里的做法是：
 * 必须手输完整仓库名（owner/repo）才允许提交，归档/取消归档一次点击 + 确认。
 */
public class RepoDangerPage extends Page {

    private final String full;
    private boolean archived = false, loaded = false, busy = false;
    private String note = "";

    public RepoDangerPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "危险区"; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/danger"; }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (!loaded && !busy && autoLoad("main")) load();

        TextView tip = Ui.label(c, th, note.length() > 0 ? note
                : (busy ? "正在提交…" : "这里的操作会改仓库本身的状态，删除不可撤销"));
        tip.setTextColor(note.startsWith("失败") ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        GroupCard g = new GroupCard(c);
        g.title("", -1, false, false);
        g.head.setVisibility(View.GONE);

        RowItem ar = new RowItem(c);
        ar.set("", archived ? "取消归档" : "归档仓库",
                archived ? "归档后是只读；取消归档恢复可写" : "归档后整个仓库只读，不再接收提交与 Issue");
        ar.setIcon("archive");
        ar.right = archived ? "取消" : "归档";
        ar.subLines(2);
        ar.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { toggleArchive(); }
        };
        g.add(ar);

        RowItem tr = new RowItem(c);
        tr.set("", "转移仓库", "转移涉及两个账号的权限，原生不做，走网页端");
        tr.setIcon("info");
        tr.arrow = false;
        tr.subLines(2);
        g.add(tr);
        col.addView(g, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        col.addView(GroupCard.section(c, "删除这个仓库"), new LinearLayout.LayoutParams(-1, -2));
        GroupCard del = new GroupCard(c);
        del.title("", -1, false, false);
        del.head.setVisibility(View.GONE);
        RowItem d = new RowItem(c);
        d.set("", "删除 " + full, "不可撤销 · 需要手输完整仓库名二次确认 · DELETE /repos/{full}");
        d.setIcon("trash");
        d.danger = true;
        d.right = "删除";
        d.subLines(2);
        d.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { askDelete(); }
        };
        del.add(d);
        col.addView(del, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
        GroupCard back = new GroupCard(c);
        back.title("", -1, false, false);
        back.head.setVisibility(View.GONE);
        RowItem b = new RowItem(c);
        b.set("", "回到仓库设置", "改名、描述、默认分支、功能开关在那一页");
        b.setIcon("settings");
        b.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new RepoSettingsPage(host, full), false); }
        };
        back.add(b);
        col.addView(back, new LinearLayout.LayoutParams(-1, -2));
        return sv;
    }

    private void askDelete() {
        host.prompt("删除仓库（不可撤销）", "请输入完整仓库名：" + full, "", new NativeActivity.OnText() {
            public void onText(String s) {
                if (!full.equalsIgnoreCase(s.trim())) { host.toast("仓库名不一致，已取消"); return; }
                host.confirm("最后确认：删除 " + full + "？", "提交后这个仓库及其 Issue/PR/Releases 全部消失，无法恢复。",
                        new Runnable() {
                            public void run() { doDelete(); }
                        });
            }
        });
    }

    private void doDelete() {
        busy = true;
        note = "";
        host.rebuild();
        GhApi.deleteRepo(full, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                busy = false;
                if (r.ok() || r.code == 204) {
                    note = "已删除，退回我的仓库";
                    host.toast("仓库已删除");
                    host.open(new MinePage(host), true);
                } else {
                    note = "失败：" + GhApi.errText(r.code, r.msg());
                    host.rebuild();
                }
            }
        });
    }

    private void toggleArchive() {
        if (busy) return;
        final boolean target = !archived;
        host.confirm(target ? "归档 " + full + "？" : "取消归档 " + full + "？",
                target ? "归档后仓库只读。" : "恢复为可写仓库。", new Runnable() {
                    public void run() { doArchive(target); }
                });
    }

    private void doArchive(final boolean target) {
        busy = true;
        note = "";
        host.rebuild();
        Map<String, Object> f = new LinkedHashMap<String, Object>();
        f.put("archived", Boolean.valueOf(target));
        GhApi.patchRepo(full, f, new GhApi.ObjCb() {
            public void ok(Map<String, Object> m, boolean fromCache) {
                busy = false;
                archived = Json.bool(m, "archived", target);
                note = archived ? "已归档（只读）" : "已取消归档（可写）";
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                note = "失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private void load() {
        busy = true;
        GhApi.repo(full, new GhApi.ObjCb() {
            public void ok(Map<String, Object> m, boolean fromCache) {
                busy = false;
                loaded = true;
                archived = Json.bool(m, "archived", false);
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                loaded = true;
                note = "读仓库状态失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }
}
