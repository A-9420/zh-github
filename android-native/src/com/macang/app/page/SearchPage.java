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
 * 搜索（原生，v6.12.0）：仓库 / 用户两档。
 * 以前顶栏的放大镜只是 openWeb("#/search")，搜完还得回网页版看。
 * 现在仓库点行进原生仓库页，用户点行进网页版个人主页（主页需要时间线与贡献图，仍留 H5）。
 */
public class SearchPage extends Page {

    private EditText kwE;
    private String kw = "";
    private int mode = 0;                                  // 0=仓库 1=用户 2=按语言（v6.12.7）
    private List<Map<String, Object>> repos = new ArrayList<Map<String, Object>>();
    private List<Map<String, Object>> users = new ArrayList<Map<String, Object>>();
    private boolean busy = false;
    private String err = "";
    private long cost = 0;
    private String lang = "Java";                          // v6.12.7：按语言档的限定值
    private EditText langE;
    private List<Map<String, Object>> byLang = new ArrayList<Map<String, Object>>();
    // v6.12.22：第四档 —— 全站代码搜索（/search/code，只索引默认分支）
    private List<Map<String, Object>> codes = new ArrayList<Map<String, Object>>();
    // v6.12.23：代码档修饰符（对齐网页版的 language: / path:）
    private String codeLang = "";
    private String codePath = "";
    // v6.12.10：历史改为「档 + 词」一起存（原来不分档，从「用户」档点回历史会按仓库档去搜）
    private List<String[]> hist = new ArrayList<String[]>();   // {mode, lang, kw}
    private boolean cacheTried = false;                       // 本页生命期内只尝试回填一次
    private boolean resStale = false;                          // 当前结果是本机缓存回填的
    private String resTs = "";

    public SearchPage(NativeActivity h, String initKw) {
        super(h);
        kw = initKw == null ? "" : initKw;
    }

    public String title() { return "搜索"; }

    public String subtitle() { return kw.length() > 0 ? kw : "仓库 · 用户"; }

    public String[] actions() { return new String[]{"theme"}; }

    public View build() {
        Context c = host;
        if (!cacheTried && kw.length() > 0) {          // 重新进页面时先把上次的结果秒开
            cacheTried = true;
            restoreCache();
        }
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 8), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        kwE = Ui.edit(c, th, "仓库名 / 关键词，或 GitHub 用户名");
        kwE.setText(kw);
        kwE.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        col.addView(kwE, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Ui.dpi(c, 8), 0, 0);

        TextView go = Ui.button(c, th, "搜索");
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { kw = kwE.getText().toString().trim(); search(); }
        });
        row.addView(go, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView tw = Ui.button(c, th, mode == 0 ? "搜仓库 ✓" : "搜仓库");
        tw.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                mode = 0;
                kw = kwE.getText().toString().trim();
                search();
            }
        });
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, -2, 1f);
        lp2.leftMargin = Ui.dpi(c, 8);
        row.addView(tw, lp2);

        TextView tu = Ui.button(c, th, mode == 1 ? "搜用户 ✓" : "搜用户");
        tu.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                mode = 1;
                kw = kwE.getText().toString().trim();
                search();
            }
        });
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, -2, 1f);
        lp3.leftMargin = Ui.dpi(c, 8);
        row.addView(tu, lp3);

        // v6.12.7：第三档 —— 按语言限定仓库搜索（等价网页版的 language: 筛选）
        TextView tl = Ui.button(c, th, mode == 2 ? "按语言 ✓" : "按语言");
        tl.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                mode = 2;
                kw = kwE.getText().toString().trim();
                search();
            }
        });
        LinearLayout.LayoutParams lp4 = new LinearLayout.LayoutParams(0, -2, 1f);
        lp4.leftMargin = Ui.dpi(c, 8);
        row.addView(tl, lp4);

        // v6.12.22：第四档 —— 全站代码（此前只有仓库内搜索，全站要开网页版）
        TextView tc = Ui.button(c, th, mode == 3 ? "代码 ✓" : "代码");
        tc.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                mode = 3;
                kw = kwE.getText().toString().trim();
                search();
            }
        });
        LinearLayout.LayoutParams lp5 = new LinearLayout.LayoutParams(0, -2, 1f);
        lp5.leftMargin = Ui.dpi(c, 8);
        row.addView(tc, lp5);
        col.addView(row, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.23：代码档的 language: / path: 修饰（等价网页版右上角的语言与路径限定）
        if (mode == 3) {
            GroupCard md = new GroupCard(c);
            md.title("", -1, false, false);
            md.head.setVisibility(View.GONE);
            RowItem m1 = new RowItem(c);
            m1.set("", "语言限定", codeLang.length() == 0 ? "不限定" : "language:" + codeLang
                    + "　·　点一下换下一个（常用几档循环）");
            m1.setIcon("code");
            m1.right = "切换";
            m1.subLines(2);
            m1.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    String[] cyc = {"", "java", "javascript", "python", "go", "kotlin", "html"};
                    int i = 0;
                    for (int k = 0; k < cyc.length; k++) if (cyc[k].equals(codeLang)) { i = k; break; }
                    codeLang = cyc[(i + 1) % cyc.length];
                    host.toast("语言：" + (codeLang.length() == 0 ? "不限" : codeLang));
                    search();
                }
            };
            md.add(m1);
            final EditText pe = Ui.edit(c, th, "路径限定（path:，可空）");
            pe.setText(codePath);
            RowItem m2 = new RowItem(c);
            m2.set("", "路径限定", codePath.length() == 0 ? "不限定 · 点这里展开输入框"
                    : "path:" + codePath + " · 点「用这个路径」重搜");
            m2.setIcon("folder");
            m2.right = "用这个路径";
            m2.subLines(2);
            m2.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    codePath = pe.getText().toString().trim().replaceAll("^/+", "");
                    host.toast(codePath.length() == 0 ? "路径不限" : "路径：" + codePath);
                    search();
                }
            };
            md.add(m2);
            col.addView(md, new LinearLayout.LayoutParams(-1, -2));
            col.addView(pe, new LinearLayout.LayoutParams(-1, -2));
        }

        // v6.12.18：最近搜索（本机 10 条，点一下回填并重搜）
        final java.util.List<String> recent = recentList();
        if (recent.size() > 0) {
            GroupCard rc = new GroupCard(c);
            rc.title("", -1, false, false);
            rc.head.setVisibility(View.GONE);
            for (final String one : recent) {
                RowItem rr = new RowItem(c);
                rr.set("", one, "点一下按这个关键词再搜一次");
                rr.setIcon("search");
                rr.right = "回填";
                rr.subLines(1);
                rr.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (kwE != null) kwE.setText(one);
                        kw = one;
                        search();
                    }
                };
                rc.add(rr);
            }
            RowItem clr = new RowItem(c);
            clr.set("", "清空最近搜索", "只清本机记录");
            clr.setIcon("broom");
            clr.right = "清空";
            clr.danger = true;
            clr.divider = false;
            clr.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) {
                    com.macang.app.core.Store.get(c).set("mc-search-recent", "");
                    host.toast("已清空");
                    host.rebuild();
                }
            };
            rc.add(clr);
            LinearLayout.LayoutParams rclp = new LinearLayout.LayoutParams(-1, -2);
            rclp.topMargin = Ui.dpi(c, 8);
            col.addView(rc, rclp);
        }

        if (mode == 2) {
            LinearLayout lrow = new LinearLayout(c);
            lrow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2);
            llp.topMargin = Ui.dpi(c, 8);
            langE = Ui.edit(c, th, "语言，例如 Java / Python / Kotlin / JavaScript");
            langE.setText(lang);
            lrow.addView(langE, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView lgo = Ui.button(c, th, "限定");
            lgo.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    lang = langE.getText().toString().trim();
                    kw = kwE.getText().toString().trim();
                    search();
                }
            });
            LinearLayout.LayoutParams lgp = new LinearLayout.LayoutParams(Ui.dpi(c, 64), -2);
            lgp.leftMargin = Ui.dpi(c, 8);
            lrow.addView(lgo, lgp);
            col.addView(lrow, llp);
        }

        // v6.12.4：搜索历史（以前每次都得重新打一遍，重复查同一个仓库很烦）
        loadHist();
        if (hist.size() > 0) {
            col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));
            GroupCard hg = new GroupCard(c);
            hg.title("最近搜过", hist.size(), true, true);
            hg.head.setVisibility(View.GONE);
            for (final String[] h : new ArrayList<String[]>(hist)) {
                RowItem r = new RowItem(c);
                r.set("", h[2], "上次在「" + modeCn(Integer.parseInt(h[0]), h[1]) + "」档搜过　·　点一下按原档再搜");
                r.setIcon("search");
                r.right = modeCn(Integer.parseInt(h[0]), h[1]);
                r.subLines(1);
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        mode = Integer.parseInt(h[0]);
                        lang = h[1];
                        kw = h[2];
                        cacheTried = false;
                        search();
                    }
                };
                hg.add(r);
            }
            RowItem clr = new RowItem(c);
            clr.set("", "清空搜索历史", "只清本机记录");
            clr.setIcon("broom");
            clr.danger = true;
            clr.arrow = false;
            clr.subLines(1);
            clr.divider = false;
            clr.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { store.set("mc-search-hist", "[]"); hist.clear(); host.rebuild(); }
            };
            hg.add(clr);
            col.addView(hg, new LinearLayout.LayoutParams(-1, -2));
        }

        TextView tip = Ui.label(c, th, busy ? "搜索中…" : (err.length() > 0 ? err
                : (kw.length() == 0 ? "输入关键词后点「搜索」"
                : (resStale ? "（本机缓存 · " + resTs + "）" : "")
                        + (mode == 0 ? "仓库结果 " + repos.size() + " 条 · 用时 " + cost + " ms"
                             : mode == 3 ? "代码命中 " + codes.size() + " 条 · 用时 " + cost + " ms（只索引默认分支）"
                             : mode == 2 ? (lang + " 结果 " + byLang.size() + " 条 · 用时 " + cost + " ms")
                             : "用户结果 " + users.size() + " 条 · 用时 " + cost + " ms"))));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        tip.setPadding(0, Ui.dpi(c, 8), 0, 0);
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        List<Map<String, Object>> list = mode == 0 ? repos
                : (mode == 2 ? byLang : (mode == 3 ? codes : users));
        if (list.size() > 0) {
            GroupCard g = new GroupCard(c);
            g.title(mode == 0 ? "仓库" : (mode == 2 ? lang + " 仓库" : (mode == 3 ? "代码" : "用户")), list.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : list) {
                RowItem r = new RowItem(c);
                if (mode == 3) {
                    String repo = Json.str(Json.obj(m.get("repository")), "full_name");
                    String path = Json.str(m, "path");
                    r.set("", repo.length() > 0 ? repo : "（未知仓库）", path);
                    r.setIcon("code");
                    r.right = "看";
                    r.subLines(2);
                    final String fRepo = repo, fPath = path;
                    r.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            if (fRepo.length() == 0) return;
                            host.open(new FilePage(host, fRepo, fPath), false);
                        }
                    };
                } else if (mode == 0 || mode == 2) {
                    GhApi.Repo rp = GhApi.repoOf(m);
                    r.set("", rp.full.length() > 0 ? rp.full : Json.str(m, "name"),
                            (rp.desc == null || rp.desc.length() == 0 ? "（无简介）" : rp.desc)
                                    + "\n★" + Ui.num(rp.stars) + "　⑂" + Ui.num(rp.forks)
                                    + (rp.lang.length() > 0 ? "　·　" + rp.lang : ""));
                    r.subLines(2);
                    r.setIcon(rp.archived ? "archive" : (rp.fork ? "fork" : "book"));
                    r.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) { host.open(new RepoPage(host, GhApi.repoOf(m).full), false); }
                    };
                } else {
                    String login = Json.str(m, "login");
                    r.set("", "@" + login, "用户 · 点开看资料与公开仓库");
                    r.setIcon("user");
                    r.right = "进入";
                    r.onRow = new RowItem.OnRow() {
                        public void onRow(RowItem it) {
                            String login = Json.str(m, "login");
                            if (login.length() == 0) return;
                            host.open(new UserPage(host, login), false);   // v6.12.1：原生主页
                        }
                    };
                }
                g.add(r);
            }
            col.addView(GroupCard.spacer(c, 12), new LinearLayout.LayoutParams(1, Ui.dpi(c, 12)));
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        } else if (kw.length() > 0 && !busy && err.length() == 0) {
            TextView empty = Ui.label(c, th, "没搜到「" + kw + "」。换个关键词，或切另一档试试。");
            empty.setTextColor(th.sub());
            empty.setPadding(0, Ui.dpi(c, 12), 0, 0);
            col.addView(empty, new LinearLayout.LayoutParams(-1, -2));
        }
        return sv;
    }

    private static String modeCn(int m, String lg) {
        return m == 0 ? "仓库" : (m == 2 ? "语言" + (lg == null || lg.length() == 0 ? "" : ":" + lg)
                : (m == 3 ? "代码" : "用户"));
    }

    /**
     * 读历史。v6.12.10 起每条存成 "mode|lang|kw"；旧版只存了词（没有分隔符），
     * 按「仓库档」兼容读取，不丢用户以前搜过的记录。
     */
    private void loadHist() {
        List<String[]> out = new ArrayList<String[]>();
        try {
            Object o = com.macang.app.core.Json.parse(store.s("mc-search-hist", "[]"));
            for (Object it : com.macang.app.core.Json.arr(o)) {
                String v = it instanceof String ? (String) it : String.valueOf(it);
                if (v == null || v.trim().length() == 0) continue;
                String[] parts = v.split("\\|", -1);
                String[] rec;
                if (parts.length >= 3) rec = new String[]{parts[0].length() == 0 ? "0" : parts[0], parts[1], parts[2]};
                else rec = new String[]{"0", "", v};             // 旧数据：当作仓库档
                if (rec[2].trim().length() == 0) continue;
                boolean dup = false;
                for (String[] h : out) if (h[2].equals(rec[2]) && h[0].equals(rec[0]) && h[1].equals(rec[1])) dup = true;
                if (!dup) out.add(rec);
            }
        } catch (Throwable e) {
            out = new ArrayList<String[]>();
        }
        hist = out;
    }

    /** 记一条历史：同一档同词去重、最近在前、最多 12 条 */
    private void pushHist(String k) {
        if (k == null || k.trim().length() == 0) return;
        loadHist();
        List<String[]> keep = new ArrayList<String[]>();
        String m = String.valueOf(mode);
        String lg = mode == 2 ? lang : "";
        for (String[] h : hist) if (!(h[2].equals(k) && h[0].equals(m) && h[1].equals(lg))) keep.add(h);
        keep.add(0, new String[]{m, lg, k});
        while (keep.size() > 12) keep.remove(keep.size() - 1);
        hist = keep;
        List<String> flat = new ArrayList<String>();
        for (String[] h : hist) flat.add(h[0] + "|" + h[1] + "|" + h[2]);
        store.set("mc-search-hist", com.macang.app.core.Json.write(flat));
    }

    /** v6.12.10：结果按「档 + 语言 + 词」落本机，重进页面/断网也能先把上次结果摆出来 */
    private void saveCache(List<Map<String, Object>> list) {
        if (kw.length() == 0) return;
        String key = "mc-search-res:" + mode + ":" + (mode == 2 ? lang : "") + ":" + kw;
        try {
            store.set(key, com.macang.app.core.Json.write(list));
            store.set(key + ":t", String.valueOf(System.currentTimeMillis()));
        } catch (Throwable e) { /* 缓存写失败不影响主流程 */ }
    }

    private void restoreCache() {
        String key = "mc-search-res:" + mode + ":" + (mode == 2 ? lang : "") + ":" + kw;
        if (mode == 0 && repos.size() > 0) return;
        if (mode == 1 && users.size() > 0) return;
        if (mode == 2 && byLang.size() > 0) return;
        String raw = store.s(key, "");
        if (raw == null || raw.length() <= 2) return;
        try {
            List<Map<String, Object>> list = com.macang.app.net.GhApi.toList(raw);
            if (list.isEmpty()) return;
            if (mode == 0) repos = list; else if (mode == 2) byLang = list; else users = list;
            resStale = true;
            long t = 0;
            try { t = Long.parseLong(store.s(key + ":t", "0")); } catch (Throwable e) { t = 0; }
            if (t > 0) {
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("MM-dd HH:mm");
                resTs = f.format(new java.util.Date(t));
            } else resTs = "未知时间";
        } catch (Throwable e) { /* 脏缓存忽略 */ }
    }

    /** v6.12.18：最近 10 条，新的在前，去重，竖线分隔 */
    private java.util.List<String> recentList() {
        java.util.List<String> out = new java.util.ArrayList<String>();
        try {
            String raw = com.macang.app.core.Store.get(host).s("mc-search-recent", "");
            if (raw == null) return out;
            for (String one : raw.split("\u0001")) if (one.trim().length() > 0) out.add(one);
        } catch (Throwable ignored) { }
        return out;
    }

    private void remember(String k) {
        if (k == null || k.trim().length() == 0) return;
        java.util.List<String> all = recentList();
        all.remove(k);
        all.add(0, k);
        while (all.size() > 10) all.remove(all.size() - 1);
        StringBuilder b = new StringBuilder();
        for (String one : all) { if (b.length() > 0) b.append('\u0001'); b.append(one); }
        com.macang.app.core.Store.get(host).set("mc-search-recent", b.toString());
    }

    private void search() {
        if (busy) return;
        if (kw.length() == 0) { host.toast("先输关键词"); return; }
        remember(mode == 2 && lang.length() > 0 ? kw + "  language:" + lang : kw);   // v6.12.18
        busy = true;
        err = "";
        resStale = false;
        cacheTried = true;
        pushHist(kw);
        long t0 = System.currentTimeMillis();
        final long start = t0;
        host.rebuild();
        if (mode == 0) {
            GhApi.searchRepos(kw, new GhApi.ListCb() {
                public void ok(List<Map<String, Object>> items, boolean fromCache) {
                    repos = items;
                    busy = false;
                    saveCache(items);
                    cost = System.currentTimeMillis() - start;
                    host.rebuild();
                }

                public void fail(int code, String msg) {
                    busy = false;
                    err = "搜索失败：" + GhApi.errText(code, msg);
                    host.rebuild();
                }
            });
        } else if (mode == 3) {
            GhApi.searchCodeAll(kw, codeLang, codePath, new GhApi.ListCb() {
                public void ok(List<Map<String, Object>> items, boolean fromCache) {
                    codes = items;
                    busy = false;
                    cost = System.currentTimeMillis() - start;
                    host.rebuild();
                }

                public void fail(int code, String msg) {
                    busy = false;
                    err = code == 422 ? "代码搜索需要至少一个关键词（不带 is:/repo: 等修饰也算）"
                            : "代码搜索失败：" + GhApi.errText(code, msg);
                    host.rebuild();
                }
            });
        } else if (mode == 2) {
            GhApi.searchReposInLang(kw, lang, new GhApi.ListCb() {
                public void ok(List<Map<String, Object>> items, boolean fromCache) {
                    byLang = items;
                    busy = false;
                    saveCache(items);
                    cost = System.currentTimeMillis() - start;
                    host.rebuild();
                }

                public void fail(int code, String msg) {
                    busy = false;
                    err = "搜索失败：" + GhApi.errText(code, msg);
                    host.rebuild();
                }
            });
        } else {
            GhApi.searchUsers(kw, new GhApi.ListCb() {
                public void ok(List<Map<String, Object>> items, boolean fromCache) {
                    users = items;
                    busy = false;
                    saveCache(items);
                    cost = System.currentTimeMillis() - start;
                    host.rebuild();
                }

                public void fail(int code, String msg) {
                    busy = false;
                    err = "搜索失败：" + GhApi.errText(code, msg);
                    host.rebuild();
                }
            });
        }
    }
}
