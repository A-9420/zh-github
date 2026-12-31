package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.core.Pin;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 仓库目录浏览（原生，v6.12.5）。
 *
 * 定位到的缺陷：仓库页「代码」一直是 openWeb —— 只想确认「某个文件在不在、多大、改没改」
 * 也要整页 WebView 起来。目录结构只是名字 + 类型 + 大小，原生列表就够；
 * 文本内容再做一层原生预览（FilePage），二进制/超大文件回退网页版。
 */
public class FilesPage extends Page {

    private final String full;
    private final String path;                  // 仓库内相对路径，根为 ""
    // v6.12.20：任意 ref（分支 / tag / 提交）。v6.12.19 带 ref 一律交回网页版，这里补成原生
    private final String ref;
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";
    private boolean probed = false;
    // v6.12.14：本地置顶（文件维度，id=仓库内路径）
    private boolean pinMode = false;   // 文件兜底只探一次，避免来回跳

    public FilesPage(NativeActivity h, String full, String path) {
        this(h, full, path, "");
    }

    public FilesPage(NativeActivity h, String full, String path, String ref) {
        super(h);
        this.full = full;
        this.path = path == null ? "" : path.replaceAll("^/+", "");
        this.ref = ref == null ? "" : ref.trim();
    }

    public String title() {
        if (path.length() == 0) return ref.length() > 0 ? "代码 · " + ref : "代码";
        int i = path.lastIndexOf('/');
        return i >= 0 ? path.substring(i + 1) : path;
    }

    public String subtitle() {
        return full + (ref.length() > 0 ? " @" + ref : "") + (path.length() == 0 ? "" : "/" + path);
    }

    public String path() {
        return "#/ghx/repo/" + full + "/code" + (path.length() == 0 ? "" : "/" + path)
                + (ref.length() > 0 ? "?ref=" + android.net.Uri.encode(ref) : "");
    }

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

        TextView tip = Ui.label(c, th, busy ? "正在取目录…" : (err.length() > 0 ? err
                : (items.size() == 0 ? "（空目录或分支还没内容）" : dirCount() + " 个文件夹 · "
                + (items.size() - dirCount()) + " 个文件" + (ref.length() > 0 ? "　·　分支 " + ref : ""))));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (path.length() > 0) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard up = new GroupCard(c);
            up.title("", -1, false, false);
            up.head.setVisibility(View.GONE);
            RowItem b = new RowItem(c);
            b.set("", "返回上级", parent().length() == 0 ? "回到仓库根目录" : parent());
            b.setIcon("door");
            b.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.open(new FilesPage(host, full, parent(), ref), false); }
            };
            up.add(b);
            col.addView(up, new LinearLayout.LayoutParams(-1, -2));
        }

        if (items.size() > 0) {
            GroupCard pinG = new GroupCard(c);
            pinG.title("置顶", -1, false, false);
            pinG.head.setVisibility(View.GONE);
            RowItem pinRow = new RowItem(c);
            pinRow.set("", pinMode ? "退出置顶管理" : "置顶管理",
                    pinMode ? "点文件行 = 置顶或取消置顶（不会打开文件）；只在本机记"
                            : "已置顶 " + Pin.count(Pin.FILE) + " 个文件 · 置顶的排在最前，换目录也认路径");
            pinRow.setIcon("star");
            pinRow.right = pinMode ? "退出" : "管理";
            pinRow.subLines(2);
            pinRow.divider = false;
            pinRow.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { pinMode = !pinMode; host.rebuild(); }
            };
            pinG.add(pinRow);
            col.addView(pinG, new LinearLayout.LayoutParams(-1, -2));
        }

        if (items.size() > 0) {
            List<Map<String, Object>> dirs = new ArrayList<Map<String, Object>>();
            List<Map<String, Object>> files = new ArrayList<Map<String, Object>>();
            for (Map<String, Object> m : items) {
                if ("dir".equals(Json.str(m, "type"))) dirs.add(m); else files.add(m);
            }
            Comparator<Map<String, Object>> byName = new Comparator<Map<String, Object>>() {
                public int compare(Map<String, Object> a, Map<String, Object> b) {
                    return Json.str(a, "name").compareToIgnoreCase(Json.str(b, "name"));
                }
            };
            Collections.sort(dirs, byName);
            Collections.sort(files, byName);
            // v6.12.14：置顶文件排最前（置顶顺序优先，其余保持名字序）
            files = Pin.reorder(Pin.FILE, files, new Pin.IdOf<Map<String, Object>>() {
                public String id(Map<String, Object> m) {
                    String n = Json.str(m, "name");
                    return path.length() == 0 ? n : path + "/" + n;
                }
            });

            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard g = new GroupCard(c);
            g.title(title(), -1, false, false);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : dirs) g.add(rowFor(m, true));
            for (final Map<String, Object> m : files) g.add(rowFor(m, false));
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        if (items.isEmpty() && !busy && autoLoad("b1")) load();
        return sv;
    }

    private int dirCount() {
        int n = 0;
        for (Map<String, Object> m : items) if ("dir".equals(Json.str(m, "type"))) n++;
        return n;
    }

    private String parent() {
        int i = path.lastIndexOf('/');
        return i > 0 ? path.substring(0, i) : "";
    }

    private RowItem rowFor(final Map<String, Object> m, final boolean dir) {
        String name = Json.str(m, "name");
        long size = Json.l(m, "size", 0);
        final String selfPath = path.length() == 0 ? name : path + "/" + name;
        boolean pinned = !dir && Pin.has(Pin.FILE, selfPath);
        RowItem r = new RowItem(host);
        r.set(pinned ? "★" : "", name, dir ? "文件夹" : (sizeText(size) + "　·　" + Json.str(m, "sha").substring(
                0, Math.min(7, Json.str(m, "sha").length())) + (pinned ? "　·　已置顶" : "")));
        r.setIcon(dir ? "folder" : "code");
        r.right = dir ? "进入" : (pinMode ? (pinned ? "取消置顶" : "置顶") : "看");
        r.subLines(1);
        if (pinned) r.emojiColor = th.accent();
        r.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) {
                if (pinMode && !dir) {
                    Pin.toggle(Pin.FILE, selfPath);
                    host.rebuild();
                    return;
                }
                if (dir) host.open(new FilesPage(host, full, selfPath, ref), false);
                else host.open(ref.length() > 0 ? new FilePage(host, full, selfPath, ref)
                        : new FilePage(host, full, selfPath), false);
            }
        };
        return r;
    }

    private static String sizeText(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format("%.1f KB", b / 1024.0);
        return String.format("%.1f MB", b / 1024.0 / 1024.0);
    }

    /** 兜底：空目录结果可能其实是「这个路径就是文件」，问一次详情再决定 */
    private void probeFile() {
        GhApi.contentOf(full, path, ref, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                if ("file".equals(Json.str(item, "type"))) host.open(new FilePage(host, full, path, ref), true);
                else host.rebuild();
            }

            public void fail(int code, String msg) { host.rebuild(); }
        });
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        GhApi.ListCb cb = new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                items = list;
                // 目录接口若指向的是文件，返回的是对象而不是数组 —— 不报错、直接转文件预览
                if (list.isEmpty() && path.length() > 0 && !probed) { probed = true; probeFile(); return; }
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取目录失败" + (ref.length() > 0 ? "（ref " + ref + "）" : "") + "："
                        + GhApi.errText(code, msg);
                host.rebuild();
            }
        };
        if (ref.length() > 0) GhApi.contentsAt(full, path, ref, cb);
        else GhApi.contents(full, path, cb);
    }
}
