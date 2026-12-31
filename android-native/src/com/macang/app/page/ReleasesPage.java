package com.macang.app.page;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.core.Store;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.List;
import java.util.Map;

/**
 * 发布页（原生）：Release 列表 + 附件。
 * 每条显示版本 / 时间 / 附件数 / 总大小；附件行右侧「复制直链」。
 * 「最新」「正在用」角标用右侧文本表示，不额外造图形。
 */
public class ReleasesPage extends Page {

    private final String full;
    private List<Map<String, Object>> list;
    private boolean loading = false;
    // v6.12.9：发布分页（原来 per_page=30 且无 page，第 31 条之后翻不到）
    private int page = 1;
    private boolean more = true, loadingMore = false;
    private final java.util.HashSet<String> seenTags = new java.util.HashSet<String>();

    /** v6.10.0：apk 名 → 同版本 `.apk.sha256` 附件里读到的指纹，进页面就补，附件行直接显示短码 */
    private static final java.util.HashMap<String, String> shaOfApk = new java.util.HashMap<String, String>();
    private static boolean shaLoaded = false;

    public ReleasesPage(NativeActivity h, String full) {
        super(h);
        this.full = full;
    }

    public String title() { return "发布"; }

    public String subtitle() { return full; }

    public String path() { return "#/ghx/repo/" + full + "/releases"; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { autoLoadReset(); load(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 8), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        RowItem up = new RowItem(c);
        up.set("", "上传安装包到发布", "原生表单：tag / 标题 / 说明 + 选文件，建 Release 并上传");
        up.setIcon("upload");
        up.danger = false;
        up.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new NewReleasePage(host, full), false); }
        };
        GroupCard upCard = new GroupCard(c);
        upCard.title("", -1, false, false);
        upCard.head.setVisibility(View.GONE);
        upCard.add(up);
        col.addView(upCard, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));

        RowItem st = new RowItem(c);
        st.set("", statusText(), "");
        st.arrow = false;
        st.divider = true;
        GroupCard stCard = new GroupCard(c);
        stCard.title("", -1, false, false);
        stCard.head.setVisibility(View.GONE);
        stCard.add(st);
        col.addView(stCard, new LinearLayout.LayoutParams(-1, -2));

        // v6.8.0：把本页所有附件导成一行一条的清单，贴到钥匙箱「粘贴清单批量登记」即可锁进私钥
        RowItem cp = new RowItem(c);
        cp.set("", "复制发布清单（贴到钥匙箱）", "名称 | 字节数 | SHA-256 | 下载地址　一行一个");
        cp.setIcon("zip");
        cp.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { copyInventory(); }
        };
        GroupCard cpCard = new GroupCard(c);
        cpCard.title("", -1, false, false);
        cpCard.head.setVisibility(View.GONE);
        cpCard.add(cp);
        col.addView(cpCard, new LinearLayout.LayoutParams(-1, -2));

        if (list != null) {
            String curVer = appVer();
            int latestIdx = -1;
            for (int i = 0; i < list.size(); i++) {
                Map<String, Object> rr = list.get(i);
                if (Json.bool(rr, "prerelease", false) || Json.bool(rr, "draft", false)) continue;
                latestIdx = i;
                break;
            }
            for (int i = 0; i < list.size(); i++) {
                Map<String, Object> rel = list.get(i);
                col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
                GroupCard card = new GroupCard(c);
                String tag = Json.str(rel, "tag_name");
                String name = Json.str(rel, "name");
                String at = Json.str(rel, "published_at");
                List<Object> assets = Json.arr(rel.get("assets"));
                long total = 0;
                for (Object a : assets) total += Json.l(a, "size", 0);

                card.title(tag, -1, false, false);
                card.head.setVisibility(View.GONE);

                RowItem hd = new RowItem(c);
                String badge = "";
                String tagVer = tag.replaceAll("^v", "");
                boolean same = curVer.length() > 0 && tagVer.equals(curVer);
                boolean newer = curVer.length() > 0 && cmpVer(tagVer, curVer) > 0;
                // v6.12.9：预发布 / 草稿单独标；「最新」只认第一条正式版（原来写死 i==0，
                // 一旦仓库最新那条是预发布，正式版就永远拿不到「最新」角标）
                boolean pre = Json.bool(rel, "prerelease", false);
                boolean draft = Json.bool(rel, "draft", false);
                boolean isLatest = i == latestIdx;
                if (draft) badge = "草稿 · 未发布";
                else if (pre) badge = "预发布";
                else if (same) badge = isLatest ? "最新 · 正在用" : "正在用";
                else if (isLatest) badge = newer ? "最新 · 可升级" : "最新";
                else if (newer) badge = "比本机新";
                hd.set("", (name != null && name.length() > 0 ? name : tag), shortTime(at) + "　·　" + assets.size() + " 个附件　·　共 " + kb(total));
                hd.right = badge;
                hd.arrow = false;
                final String body = Json.str(rel, "body");
                final String tagF = tag;
                hd.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { showNotes(tagF, body); }
                };
                hd.setIcon("tag");
                final String tagForCopy = Json.str(rel, "tag_name");
                hd.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        String u = "https://github.com/" + full + "/releases/tag/" + tagForCopy;
                        copy(u);
                        host.toast("这条 Release 的链接已复制");
                    }
                };
                card.add(hd);

                // v6.12.22：编辑这条发布（PATCH /releases/{id}）—— 标题 / 说明 / 预发布
                final long relId = Json.l(rel, "id", 0);
                final String relName = Json.str(rel, "name");
                final String relBody = Json.str(rel, "body");
                final boolean relPre = "true".equals(String.valueOf(rel.get("prerelease")));
                RowItem ed = new RowItem(c);
                ed.set("", "编辑这条发布", "改标题与说明（tag 不动，改 tag 会动到引用）· "
                        + (relPre ? "当前是预发布" : "当前是正式发布"));
                ed.setIcon("gear");
                ed.right = "改";
                ed.subLines(2);
                ed.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { editRelease(relId, relName, relBody); }
                };
                card.add(ed);
                RowItem preRow = new RowItem(c);
                preRow.set("", relPre ? "改为正式发布" : "改为预发布", "预发布不会出现在仓库首页的「最新发布」");
                preRow.setIcon("tag");
                preRow.right = "切换";
                preRow.subLines(2);
                preRow.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { togglePre(relId, !relPre); }
                };
                card.add(preRow);

                for (Object a : assets) {
                    final String nm = Json.str(a, "name");
                    final String url = Json.str(a, "browser_download_url");
                    RowItem ar = new RowItem(c);
                    boolean apk = nm.toLowerCase().endsWith(".apk");
                    String sub = kb(Json.l(a, "size", 0));
                    if (apk) {
                        String sh = shaOfApk.get(nm);
                        if (sh != null && sh.length() >= 8) sub += " · sha " + sh.substring(0, 8);
                    }
                    ar.set("", nm, sub);
                    ar.setIcon(apk ? "box" : "zip");
                    boolean using = apk && nm.toLowerCase().endsWith("v" + curVer + ".apk") && curVer.length() > 0;
                    ar.right = !apk ? "复制" : (using ? "正在用" : "安装");
                    final long size = Json.l(a, "size", 0);
                    ar.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            if (!apk) {
                                copy(url);
                                host.toast("已复制：" + nm);
                                return;
                            }
                            apkMenu(nm, url, size, it);
                        }
                    };
                    // v6.12.6：长按附件行 = 删除该附件（DELETE /releases/assets/{id}），点按行为保持不变
                    final long assetId = Json.l(a, "id", 0);
                    ar.setOnLongClickListener(new View.OnLongClickListener() {
                        public boolean onLongClick(View v) {
                            if (assetId <= 0) { host.toast("这个附件没有 id，无法删除"); return true; }
                            confirmDeleteAsset(nm, assetId);
                            return true;
                        }
                    });
                    card.add(ar);
                }
                col.addView(card, new LinearLayout.LayoutParams(-1, -2));
            }

            // v6.12.9：续页行（滚到底自动、也可手点）
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard pgc = new GroupCard(c);
            pgc.title("", -1, false, false);
            pgc.head.setVisibility(View.GONE);
            RowItem moreRow = new RowItem(c);
            moreRow.setIcon("refresh");
            if (loadingMore) {
                moreRow.set("", "正在取下一页…", "第 " + (page + 1) + " 页");
                moreRow.right = "取中";
            } else if (!more) {
                moreRow.set("", "已经到底了", "共 " + list.size() + " 条发布记录");
                moreRow.right = "完";
                moreRow.arrow = false;
            } else {
                moreRow.set("", "加载下一页发布", "滚到底自动加载 · 也可点这里");
                moreRow.right = "下一页";
                moreRow.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { loadMore(); }
                };
            }
            pgc.add(moreRow);
            col.addView(pgc, new LinearLayout.LayoutParams(-1, -2));

            // v6.12.18：0 条时别让人对着空列表猜 —— 说清为什么空、怎么补第一条
            if (list.isEmpty()) {
                GroupCard e0 = new GroupCard(c);
                e0.title("", -1, false, false);
                e0.head.setVisibility(View.GONE);
                RowItem why0 = new RowItem(c);
                why0.set("", "为什么是空的", "不是加载失败：GitHub 上这个仓库确实一条 Release 也没有（接口返回空数组）。");
                why0.setIcon("info");
                why0.arrow = false;
                why0.subLines(3);
                e0.add(why0);
                RowItem how0 = new RowItem(c);
                how0.set("", "怎么发第一条", "「发布」页 → 上传安装包到发布：填 tag / 标题 / 说明并选文件，建 Release 并上传。");
                how0.setIcon("upload");
                how0.right = "去发布";
                how0.subLines(3);
                how0.divider = false;
                how0.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { host.switchTab(3); }
                };
                e0.add(how0);
                LinearLayout.LayoutParams e0lp = new LinearLayout.LayoutParams(-1, -2);
                e0lp.topMargin = Ui.dpi(c, 8);
                col.addView(e0, e0lp);
            }

            sv.getViewTreeObserver().addOnScrollChangedListener(
                    new android.view.ViewTreeObserver.OnScrollChangedListener() {
                public void onScrollChanged() {
                    if (!more || loadingMore || loading) return;
                    View ch = sv.getChildCount() > 0 ? sv.getChildAt(0) : null;
                    if (ch == null) return;
                    if (ch.getHeight() <= sv.getHeight() + Ui.dpi(host, 8)) return;
                    if (sv.getScrollY() + sv.getHeight() >= ch.getHeight() - Ui.dpi(host, 240)) loadMore();
                }
            });
        }
        if (list == null && !loading && autoLoad("b1")) load();
        return sv;
    }

    /** v6.12.6：删除 Release 附件（不可撤销，先确认；删完重取列表，不留幽灵行） */
    private void confirmDeleteAsset(final String nm, final long assetId) {
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(host);
        b.setTitle("删除附件");
        b.setMessage("将从这条 Release 上永久删除：" + nm + "\n下载统计与链接一起消失，不可撤销。");
        b.setNegativeButton("取消", null);
        b.setPositiveButton("删除", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                GhApi.deleteAsset(ReleasesPage.this.full, assetId, new com.macang.app.core.Http.Cb() {
                    public void done(com.macang.app.core.Http.Resp r) {
                        if (r.code == 204 || r.ok()) {
                            shaOfApk.remove(nm);
                            host.toast("已删除：" + nm);
                            list = null;
                            loading = false;
                            host.rebuild();
                        } else {
                            host.toast("删除失败：" + GhApi.errText(r.code, r.msg()));
                        }
                    }
                });
            }
        });
        b.show();
    }

    private String statusText() {
        if (list == null) return "加载中…";
        if (list.isEmpty()) return "该仓库还没有发布版本";
        String tag = Json.str(list.get(0), "tag_name");
        String cur = appVer();
        if (cur.length() > 0 && tag.replaceAll("^v", "").startsWith(cur)) {
            return "清单 " + tag + " · 与当前安装一致" + shaCoverage() + " · 可直接装";
        }
        String tagVer = tag.replaceAll("^v", "");
        String tail = cur.length() > 0 && cmpVer(tagVer, cur) > 0 ? " · 建议升级" : "";
        return "最新 " + tag + "（装 " + (cur.length() > 0 ? "v" + cur : "未知") + "）" + shaCoverage() + tail;
    }

    /** v6.11.0：头部显示「指纹 N/M」，缺的包一眼可见 */
    private String shaCoverage() {
        if (list == null || shaOfApk.isEmpty()) return "";
        int total = 0, got = 0;
        for (Map<String, Object> rel : list) {
            for (Object a : Json.arr(rel.get("assets"))) {
                String nm = Json.str(a, "name");
                if (nm == null || !nm.toLowerCase().endsWith(".apk")) continue;
                total++;
                if (shaOfApk.containsKey(nm)) got++;
            }
        }
        return total == 0 ? "" : " · 指纹 " + got + "/" + total;
    }

    /** v6.11.0：本机装的那份 APK 现算 SHA-256，正在用的包不再空着指纹 */
    private void fillOwnSha() {
        try {
            android.content.pm.ApplicationInfo ai = host.getPackageManager()
                    .getApplicationInfo(host.getPackageName(), 0);
            if (ai == null || ai.sourceDir == null) return;
            String ver = appVer();
            if (ver.length() == 0) return;
            String want = null;
            for (Map<String, Object> rel : list) {
                for (Object a : Json.arr(rel.get("assets"))) {
                    String nm = Json.str(a, "name");
                    if (nm == null) continue;
                    if (nm.toLowerCase().endsWith(".apk") && nm.toLowerCase().contains("v" + ver + ".apk")) want = nm;
                }
            }
            if (want == null || shaOfApk.containsKey(want)) return;
            String sh = shaFile(new java.io.File(ai.sourceDir));
            if (sh != null && sh.length() == 64) { shaOfApk.put(want, sh); host.rebuild(); }
        } catch (Throwable ignored) {
        }
    }

    private static String shaFile(java.io.File f) {
        java.io.InputStream in = null;
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            in = new java.io.FileInputStream(f);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            byte[] d = md.digest();
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
        }
    }

    /** 语义化版本比较：a>b 返回 1，相等 0，小于 -1；非数字段按 0 处理 */
    static int cmpVer(String a, String b) {
        String[] x = (a == null ? "" : a).split("[^0-9]+");
        String[] y = (b == null ? "" : b).split("[^0-9]+");
        int n = Math.max(x.length, y.length);
        for (int i = 0; i < n; i++) {
            int xi = 0, yi = 0;
            try { xi = i < x.length && x[i].length() > 0 ? Integer.parseInt(x[i]) : 0; } catch (Throwable ignored) { }
            try { yi = i < y.length && y[i].length() > 0 ? Integer.parseInt(y[i]) : 0; } catch (Throwable ignored) { }
            if (xi != yi) return xi > yi ? 1 : -1;
        }
        return 0;
    }

    /** v6.5.0：点发布卡片先看更新说明，不必跳浏览器 */
    private void showNotes(final String tag, final String body) {
        String text = body == null ? "" : body.trim();
        if (text.length() == 0) text = "这个版本没有填写更新说明。";
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(host);
        b.setTitle(tag + " 更新说明");
        b.setMessage(text);
        b.setNegativeButton("复制说明", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                copy(tag + "\n" + body);
                host.toast("更新说明已复制");
            }
        });
        b.setPositiveButton("知道了", null);
        b.show();
    }

    /** v6.12.22：编辑发布（标题 + 说明，两个输入框一次提交） */
    private void editRelease(final long rid, String name, String body) {
        if (rid <= 0) { host.toast("这条发布没有 id，无法编辑"); return; }
        android.widget.LinearLayout box = new android.widget.LinearLayout(host);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding(Ui.dpi(host, 16), Ui.dpi(host, 8), Ui.dpi(host, 16), 0);
        android.widget.EditText eN = Ui.edit(host, th, "发布标题");
        eN.setText(name);
        box.addView(eN, new android.widget.LinearLayout.LayoutParams(-1, -2));
        final android.widget.EditText eB = Ui.editMulti(host, th, "更新说明（Markdown 源码）", 6);
        eB.setText(body);
        box.addView(eB, new android.widget.LinearLayout.LayoutParams(-1, -2));
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(host);
        b.setTitle("编辑发布");
        b.setView(box);
        b.setNegativeButton("取消", null);
        b.setPositiveButton("提交", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                GhApi.patchRelease(full, rid, eN.getText().toString().trim(),
                        eB.getText().toString(), null, new GhApi.ObjCb() {
                    public void ok(java.util.Map<String, Object> item, boolean fromCache) {
                        list = null;
                        host.toast("发布已更新");
                        host.rebuild();
                    }

                    public void fail(int code, String msg) {
                        host.toast("改失败：" + GhApi.errText(code, msg));
                    }
                });
            }
        });
        b.show();
    }

    /** v6.12.22：预发布 ↔ 正式发布 */
    private void togglePre(final long rid, final boolean toPre) {
        if (rid <= 0) { host.toast("这条发布没有 id"); return; }
        GhApi.patchRelease(full, rid, null, null, toPre, new GhApi.ObjCb() {
            public void ok(java.util.Map<String, Object> item, boolean fromCache) {
                list = null;
                host.toast(toPre ? "已改为预发布" : "已改为正式发布");
                host.rebuild();
            }

            public void fail(int code, String msg) {
                host.toast("切换失败：" + GhApi.errText(code, msg));
            }
        });
    }

    private String appVer() {
        try {
            return host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "";
        }
    }

    private static String kb(long b) {
        if (b <= 0) return "0 B";
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(java.util.Locale.US, "%.1f KB", b / 1024.0);
        return String.format(java.util.Locale.US, "%.2f MB", b / 1048576.0);
    }

    private static String shortTime(String iso) {
        if (iso == null || iso.length() < 16) return "";
        return iso.substring(0, 10);
    }

    /** v6.3.0：发布包不进浏览器，App 内直接下载并交系统安装器 */
    private void apkMenu(final String nm, final String url, long size, final RowItem row) {
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(host);
        b.setTitle(nm);
        final String fp = shaOfApk.get(nm);
        b.setMessage("来自 Release 的官方附件 · " + kb(size)
                + (fp != null && fp.length() == 64 ? "\nSHA-256\n" + fp : "\n指纹：还没拿到（点「复制发布清单」时留空，钥匙箱可用「补指纹」补）")
                + "\n\n可复制直链，或直接在 App 内下载并打开安装器。");
        b.setNeutralButton(fp != null && fp.length() == 64 ? "复制指纹" : "复制直链", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                if (fp != null && fp.length() == 64) { copy(fp); host.toast("已复制指纹：" + nm); return; }
                copy(url);
                host.toast("已复制：" + nm);
            }
        });
        b.setNegativeButton("复制直链", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                copy(url);
                host.toast("已复制：" + nm);
            }
        });
        b.setPositiveButton("下载并安装", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                installAsset(nm, url, row);
            }
        });
        b.show();
    }

    private void installAsset(final String nm, final String url, final RowItem row) {
        row.right = "下载中…";
        row.invalidate();
        final java.io.File dir = com.macang.app.core.Updater.shareDir(host);
        if (!dir.exists()) dir.mkdirs();
        final java.io.File out = new java.io.File(dir, nm);
        com.macang.app.core.Http.download(url, null, out, 180000, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                if (!r.ok() || r.body == null || r.body.length() == 0) {
                    row.right = "下载失败";
                    row.invalidate();
                    host.toast("下载失败：" + (r.err.length() > 0 ? r.err : ("HTTP " + r.code)));
                    return;
                }
                java.io.File f = new java.io.File(r.body);
                row.right = "待安装";
                row.invalidate();
                host.toast("已下载 " + kb(f.length()) + "，正在打开安装器");
                try {
                    com.macang.app.core.Updater.install(host, f);
                } catch (Throwable e) {
                    host.toast("打开安装器失败：" + e + "（请在系统设置允许本应用安装未知应用）");
                }
            }
        });
    }

    private void copy(String s) {
        try {
            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("macang", s));
        } catch (Throwable ignored) {
        }
    }

    /** 一行一个附件：名称 | 字节数 | SHA-256（Release API 不给，留空由钥匙箱按本机文件补） | 下载地址 */
    /** v6.10.0：进发布页就补指纹。先读仓库根 release-index.json（走 api.github.com，国内手机也通），
     * 再对索引里没有的版本退回读同版本 `.sha256` 附件。附件行直接显示 sha 短码。 */
    private void startShaLoad() {
        if (shaLoaded || list == null) return;
        shaLoaded = true;
        fillOwnSha();
        loadIndex();
    }

    private void loadIndex() {
        String url = GhApi.API + "/repos/" + full + "/contents/release-index.json?ref=main";
        com.macang.app.core.Http.get(url, Store.get(com.macang.app.core.AppCtx.get()).token(), 15000,
                new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                int got = 0;
                if (r.ok() && r.body != null) {
                    try {
                        String b64 = Json.str(Json.parse(r.body), "content").replace("\n", "").replace("\r", "");
                        String txt = new String(android.util.Base64.decode(b64, android.util.Base64.DEFAULT), "UTF-8");
                        Object root = Json.parse(txt);
                        for (Object it : Json.arr(Json.obj(root).get("items"))) {
                            String nm = Json.str(it, "name");
                            String sh = Json.str(it, "sha256").toLowerCase(java.util.Locale.US);
                            if (nm.length() > 0 && sh.matches("[0-9a-f]{64}")) { shaOfApk.put(nm, sh); got++; }
                        }
                    } catch (Throwable ignored) { }
                }
                if (got > 0) host.rebuild();
                startShaAssets();
            }
        });
    }

    private void startShaAssets() {
        final java.util.List<String[]> jobs = new java.util.ArrayList<String[]>();
        for (Map<String, Object> rel : list) {
            java.util.Map<String, String> m = new java.util.HashMap<String, String>();
            for (Object a : Json.arr(rel.get("assets"))) {
                String n2 = Json.str(a, "name");
                if (n2 == null) continue;
                String low = n2.toLowerCase(java.util.Locale.US);
                if (low.endsWith(".sha256")) m.put(low.substring(0, low.lastIndexOf(".sha256")), Json.str(a, "browser_download_url"));
            }
            for (Object a : Json.arr(rel.get("assets"))) {
                String n2 = Json.str(a, "name");
                if (n2 == null) continue;
                if (!n2.toLowerCase(java.util.Locale.US).endsWith(".apk")) continue;
                if (shaOfApk.containsKey(n2)) continue;
                String u = m.get(n2.toLowerCase(java.util.Locale.US));
                if (u != null) jobs.add(new String[]{n2, u});
            }
        }
        if (jobs.isEmpty()) return;
        fetchShaOne(jobs, 0);
    }

    private int added = 0;

    private void fetchShaOne(final java.util.List<String[]> jobs, final int i) {
        if (i >= jobs.size()) { if (added > 0) host.rebuild(); return; }
        com.macang.app.core.Http.get(jobs.get(i)[1], Store.get(com.macang.app.core.AppCtx.get()).token(), 12000,
                new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                if (r.ok()) {
                    String t = r.body == null ? "" : r.body.trim().toLowerCase(java.util.Locale.US);
                    if (t.length() > 64) t = t.substring(0, 64);
                    if (t.matches("[0-9a-f]{64}") && !shaOfApk.containsKey(jobs.get(i)[0])) {
                        shaOfApk.put(jobs.get(i)[0], t);
                        added++;
                    }
                }
                fetchShaOne(jobs, i + 1);
            }
        });
    }

    /**
     * v6.9.0：只导出 APK（zip/说明不再混进来），并且顺着同版本的 `xxx.apk.sha256` 附件
     * 把指纹补上——清单落到钥匙箱里才是「能核对的包」，而不是只有名字和链接。
     * 没有 .sha256 附件的老版本留空指纹，钥匙箱会标「缺指纹」。
     */
    private void copyInventory() {
        if (list == null) { host.toast("发布列表还没加载好，稍后再点"); return; }
        // v6.10.1：不再逐条去 GitHub 下载域名取 .sha256（手机上网那条线常卡住，点一下几十秒没动静）。
        // 指纹只用已读到的 release-index.json 缓存；没有就留空，钥匙箱里用「补指纹」补。
        java.util.LinkedHashMap<String, String[]> uniq = new java.util.LinkedHashMap<String, String[]>();
        for (Map<String, Object> rel : list) {
            for (Object a : Json.arr(rel.get("assets"))) {
                String nm = Json.str(a, "name");
                if (nm == null || !nm.toLowerCase(java.util.Locale.US).endsWith(".apk")) continue;
                if (uniq.containsKey(nm)) continue;
                String sh = shaOfApk.get(nm);
                uniq.put(nm, new String[]{nm, String.valueOf(Json.l(a, "size", 0)),
                        Json.str(a, "browser_download_url"), sh == null ? "" : sh});
            }
        }
        if (uniq.isEmpty()) { host.toast("这个仓库还没有可复制的 APK"); return; }
        emitInventory(new java.util.ArrayList<String[]>(uniq.values()));
    }

    private void emitInventory(java.util.List<String[]> rows) {
        StringBuilder sb = new StringBuilder();
        int miss = 0;
        for (int i = 0; i < rows.size(); i++) {
            String[] r = rows.get(i);
            String sha = r.length > 3 && r[3] != null ? r[3] : "";
            if (sha.length() == 0) miss++;
            if (sb.length() > 0) sb.append("\n");
            sb.append(r[0]).append(" | ").append(r[1]).append(" | ").append(sha)
              .append(" | ").append(r[2]);
        }
        copy(sb.toString());
        host.toast(miss == 0
                ? "已复制 " + rows.size() + " 个 APK（带指纹），去钥匙箱粘贴登记"
                : "已复制 " + rows.size() + " 个 APK，其中 " + miss + " 个没挂 .sha256 所以缺指纹");
    }

    private void load() {
        loading = true;
        page = 1;
        GhApi.releasesPaged(full, 1, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> items, boolean fromCache) {
                list = items;
                loading = false;
                seenTags.clear();
                for (Map<String, Object> m : items) seenTags.add(Json.str(m, "tag_name"));
                more = items.size() >= 30;
                if (!fromCache) host.rebuild();
                startShaLoad();
            }

            public void fail(int code, String msg) {
                loading = false;
                host.toast("发布列表加载失败：" + msg);
            }
        });
    }

    /** v6.12.9：续下一页发布（按 tag 去重后追加） */
    private void loadMore() {
        if (loadingMore || more == false) return;
        loadingMore = true;
        final int want = page + 1;
        host.rebuild();
        GhApi.releasesPaged(full, want, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> items, boolean fromCache) {
                loadingMore = false;
                if (list == null) list = new java.util.ArrayList<Map<String, Object>>();
                int add = 0;
                for (Map<String, Object> m : items) {
                    String tag = Json.str(m, "tag_name");
                    if (tag.length() == 0 || seenTags.contains(tag)) continue;
                    seenTags.add(tag);
                    list.add(m);
                    add++;
                }
                page = want;
                more = items.size() >= 30;
                if (add == 0 && !more) host.toast("已经到底了");
                host.rebuild();
                startShaLoad();
            }

            public void fail(int code, String msg) {
                loadingMore = false;
                host.toast("取第 " + want + " 页失败：" + GhApi.errText(code, msg));
                host.rebuild();
            }
        });
    }
}
