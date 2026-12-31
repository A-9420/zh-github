package com.macang.app.page;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Theme;
import com.macang.app.ui.Ui;
import com.macang.app.net.GhApi;
import com.macang.app.core.Json;
import com.macang.app.ui.ContribGrid;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 首页（原生）：仓库列表。
 * 结构对齐 H5：头部（@user · N 个仓库 · 更新于 x · 刷新）→ 排序条 → 分组（我建立的 / 公开仓库）
 * → 「操作」组（查重复 / 新建 / 搜索 / 归档全部复刻）。
 * 缓存优先秒开 + 后台刷新；分组展开态只写内存（不做持久化，用户明确要求默认不展开）。
 */
public class HomePage extends Page {

    private ScrollView scroll;
    private LinearLayout col;
    private final List<GhApi.Repo> mine = new ArrayList<GhApi.Repo>();
    private final List<GhApi.Repo> pub = new ArrayList<GhApi.Repo>();
    private boolean archBusy = false;      // v6.12.31：归档全部复刻在途
    private int archDone = 0, archFail = 0;
    private boolean loaded = false;
    private boolean refreshing = false;

    private GroupCard gMine, gPub;
    // v6.12.8：贡献日历（GraphQL contributionsCollection；REST 没有这个接口）
    private Map<String, Object> cal = null;
    private boolean calBusy = false, calFail = false;
    private String calErr = "";
    /** v6.12.17：折叠状态持久化（键 mc-home-open-mine / mc-home-open-pub），首次进页读一次 */
    private boolean openMine = false, openPub = false;
    private boolean stateLoaded = false;

    public HomePage(NativeActivity h) {
        super(h);
        tabRoot = true;
    }

    public String title() { return "仓库"; }

    public String subtitle() { return store.user().length() > 0 ? "@" + store.user() : ""; }

    public String[] actions() { return new String[]{"refresh", "search", "add", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { autoLoadReset(); load(true); }
        else if ("search".equals(key)) host.open(new SearchPage(host, ""), false);   // v6.12.0：原生搜索
        else if ("add".equals(key)) host.open(new NewRepoPage(host), false);
    }

    public View build() {
        Context c = host;
        if (!stateLoaded) {                 // v6.12.17：只读一次，之后以内存为准
            openMine = com.macang.app.core.Store.get(c).b("mc-home-open-mine", false);
            openPub = com.macang.app.core.Store.get(c).b("mc-home-open-pub", false);
            stateLoaded = true;
        }
        ScrollView sv = Ui.scroll(c);
        scroll = sv;
        scroll.setBackgroundColor(th.bg());
        scroll.setFillViewport(true);

        col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 6), Ui.dpi(c, 12), Ui.dpi(c, 24));
        scroll.addView(col, new ScrollView.LayoutParams(-1, -2));
        render();
        if (!loaded && autoLoad("main")) load(false);
        if (cal == null && !calBusy && !calFail && autoLoad("cal")) loadCal();
        return sv;
    }

    private void render() {
        Context c = host;
        col.removeAllViews();

        // 头部信息行
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dpi(c, 4), Ui.dpi(c, 6), Ui.dpi(c, 4), Ui.dpi(c, 6));

        final android.widget.TextView info = new android.widget.TextView(c);
        info.setTextColor(th.sub());
        info.setTextSize(th.fontSp() - 3);
        info.setText(headText());
        head.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

        android.widget.TextView rf = new android.widget.TextView(c);
        rf.setText(refreshing ? "刷新中…" : "⟳ 刷新");
        rf.setTextColor(th.accent());
        rf.setTextSize(th.fontSp() - 3);
        rf.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 6), Ui.dpi(c, 6), Ui.dpi(c, 6));
        rf.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { load(true); }
        });
        head.addView(rf, new LinearLayout.LayoutParams(-2, -2));
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // v6.12.8：贡献日历（一年动了几天一眼看到，不用开网页版）
        LinearLayout.LayoutParams calLp = new LinearLayout.LayoutParams(-1, -2);
        calLp.topMargin = Ui.dpi(c, 8);
        col.addView(contribCard(c), calLp);

        // 排序条
        col.addView(sortBar(c), new LinearLayout.LayoutParams(-1, -2));
        col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));

        // 我建立的
        gMine = new GroupCard(c);
        gMine.title("我建立的", mine.size(), true, openMine);
        gMine.head.onHead = new GroupCard.OnHead() {
            public void onHead(int a) {
                openMine = !openMine;
                com.macang.app.core.Store.get(c).setB("mc-home-open-mine", openMine);
                gMine.collapsed(!openMine);
            }
        };
        fillRows(gMine, mine);
        gMine.collapsed(!openMine);
        col.addView(gMine, new LinearLayout.LayoutParams(-1, -2));
        col.addView(GroupCard.spacer(c, 8), new LinearLayout.LayoutParams(1, Ui.dpi(c, 8)));

        // 公开仓库
        gPub = new GroupCard(c);
        gPub.title("公开仓库", pub.size(), true, openPub);
        gPub.head.onHead = new GroupCard.OnHead() {
            public void onHead(int a) {
                openPub = !openPub;
                com.macang.app.core.Store.get(c).setB("mc-home-open-pub", openPub);
                gPub.collapsed(!openPub);
            }
        };
        fillRows(gPub, pub);
        gPub.collapsed(!openPub);
        col.addView(gPub, new LinearLayout.LayoutParams(-1, -2));

        // 操作组
        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        View sec = GroupCard.section(c, "操作");
        col.addView(sec, new LinearLayout.LayoutParams(-1, -2));

        GroupCard ops = new GroupCard(c);
        ops.title("", -1, false, false);
        ops.head.setVisibility(View.GONE);
        ops.add(iconRow("dna", "查重复工程", "扫云端仓库：同名 / 互相包含 / 简介雷同", "#/dup"));
        RowItem newRepo = new RowItem(host);
        newRepo.set("", "新建云端仓库", "原生表单：名称 / 简介 / 私有 / 初始化 README");
        newRepo.setIcon("plus");
        newRepo.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new NewRepoPage(host), false); }
        };
        ops.add(newRepo);
        ops.add(iconRow("search", "搜索仓库 / 用户 / 代码", "三档合一：仓库 / 用户 / 代码（原生）", "#/search"));
        int forks = 0;
        for (GhApi.Repo r : pub) if (r.fork) forks++;
        RowItem arch = new RowItem(host);
        final int forkN = forks;
        arch.set("", "归档全部复刻（" + forks + "）", archBusy ? "正在归档…" : "二次确认后逐个 PATCH archived=true");
        arch.setIcon("archive");
        arch.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { askArchiveAll(forkN); }
        };
        ops.add(arch);
        col.addView(ops, new LinearLayout.LayoutParams(-1, -2));
    }

    /** 贡献日历卡片：标题（近一年总次数）+ 格视图 + 图例；取不到就如实说，不摆空格子 */
    private View contribCard(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.round(th.card(), 12, th.line(), 0.8f, c));
        box.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 10));

        android.widget.TextView t = new android.widget.TextView(c);
        t.setTextSize(th.fontSp() - 2);
        t.setTextColor(th.text());
        if (calFail) {
            t.setText("贡献日历　·　取不到（" + (calErr.length() > 0 ? calErr : "网络不通") + "）");
            t.setTextColor(th.sub());
        } else if (cal == null) {
            t.setText("贡献日历　·　正在取…");
            t.setTextColor(th.sub());
        } else {
            t.setText("贡献日历　·　近一年 " + Ui.num(Json.i(cal, "totalContributions", 0)) + " 次贡献");
        }
        box.addView(t, new LinearLayout.LayoutParams(-1, -2));

        if (cal != null) {
            ContribGrid g = new ContribGrid(c, th);
            g.setCalendar(cal);
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, -2);
            glp.topMargin = Ui.dpi(c, 8);
            box.addView(g, glp);

            android.widget.TextView lg = new android.widget.TextView(c);
            lg.setText("少 ■ ■ ■ ■ 多　·　含提交 / 问题 / 合并 / 评审");
            lg.setTextSize(th.fontSp() - 4);
            lg.setTextColor(th.faint());
            lg.setPadding(0, Ui.dpi(c, 6), 0, 0);
            box.addView(lg, new LinearLayout.LayoutParams(-1, -2));
        } else if (calFail) {
            // v6.12.31：原来这里把人推去网页版。现在改成「就地重试」，取不到就说明取不到
            RowItem web = new RowItem(c);
            web.set("", calBusy ? "正在重试…" : "贡献日历没取到", "GraphQL 未授权或网络失败；点这里就地重试");
            web.setIcon("refresh");
            web.right = "重试";
            web.divider = false;
            web.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { if (!calBusy) { calFail = false; loadCal(); host.rebuild(); } }
            };
            box.addView(web, new LinearLayout.LayoutParams(-1, -2));
        }
        return box;
    }

    private void loadCal() {
        calBusy = true;
        GhApi.contribCalendar(600000L, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                calBusy = false;
                cal = item;
                calFail = false;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                calBusy = false;
                calFail = true;                 // 失败只试一次，别在首页反复打 GraphQL
                calErr = GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private String headText() {
        String u = store.user().length() > 0 ? "@" + store.user() : "";
        int n = mine.size() + pub.size();
        long at = store.cacheAt("myrepos:" + store.sort() + ":1");
        String t = at == 0 ? "更新于 刚刚" : "更新于 " + ago(at);
        return (u.length() > 0 ? u + " · " : "") + n + " 个仓库 · " + t;
    }

    private static String ago(long at) {
        long d = System.currentTimeMillis() - at;
        if (d < 60000) return "刚刚";
        if (d < 3600000) return (d / 60000) + " 分钟前";
        if (d < 86400000) return (d / 3600000) + " 小时前";
        return (d / 86400000) + " 天前";
    }

    /** 线稿图标版本的入口行（v6.1.0 起不再用 emoji） */
    private RowItem iconRow(String icon, String title, String sub, final String hash) {
        RowItem r = new RowItem(host);
        r.set("", title, sub);
        r.setIcon(icon);
        r.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.openHash(hash); }
        };
        return r;
    }

    /** v6.12.31：归档全部复刻 —— 原生逐个 PATCH，不再交网页版 */
    private void askArchiveAll(int n) {
        if (archBusy) { host.toast("正在归档…"); return; }
        if (n <= 0) { host.toast("没有需要归档的复刻仓库"); return; }
        host.confirm("归档 " + n + " 个复刻仓库？",
                "复刻仓库会被设为只读（archived=true）。仓库本身不会被删除，随时可取消归档。",
                new Runnable() { public void run() { doArchiveAll(); } });
    }

    private void doArchiveAll() {
        final java.util.List<GhApi.Repo> todo = new ArrayList<GhApi.Repo>();
        for (GhApi.Repo r : pub) if (r.fork && !r.archived) todo.add(r);
        if (todo.isEmpty()) { host.toast("没有需要归档的复刻仓库"); return; }
        archBusy = true;
        archDone = 0;
        archFail = 0;
        host.rebuild();
        stepArchive(todo, 0);
    }

    private void stepArchive(final java.util.List<GhApi.Repo> todo, final int i) {
        if (i >= todo.size()) {
            archBusy = false;
            host.toast("归档完成：成功 " + archDone + " 个" + (archFail > 0 ? "，失败 " + archFail + " 个" : ""));
            host.rebuild();
            return;
        }
        java.util.Map<String, Object> f = new java.util.LinkedHashMap<String, Object>();
        f.put("archived", Boolean.TRUE);
        host.toast("正在归档 " + (i + 1) + "/" + todo.size() + "：" + todo.get(i).full);
        GhApi.patchRepo(todo.get(i).full, f, new GhApi.ObjCb() {
            public void ok(java.util.Map<String, Object> m, boolean fromCache) {
                archDone++;
                stepArchive(todo, i + 1);
            }
            public void fail(int code, String msg) {
                archFail++;
                stepArchive(todo, i + 1);
            }
        });
    }

    private RowItem row(String emoji, String title, String sub, final String hash, boolean danger) {
        RowItem r = new RowItem(host);
        r.set(emoji, title, sub);
        r.danger = danger;
        r.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.openHash(hash); }
        };
        return r;
    }

    private void fillRows(GroupCard g, List<GhApi.Repo> list) {
        g.clearRows();
        if (list.isEmpty()) {
            RowItem r = new RowItem(host);
            r.set("", refreshing ? "加载中…" : "这里还没有仓库", refreshing ? "正在向 GitHub 拉取" : "下拉或点「刷新」重试");
            r.arrow = false;
            r.divider = false;
            g.add(r);
            return;
        }
        for (final GhApi.Repo rp : list) {
            RowItem r = new RowItem(host);
            r.set("", rp.name, buildSub(rp));
            r.setIcon(rp.archived ? "archive" : (rp.private_ ? "lock" : (rp.fork ? "fork" : "folder")));
            r.right = rp.rel();
            r.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { host.open(new RepoPage(host, rp.full), false); }
            };
            g.add(r);
        }
    }

    private String buildSub(GhApi.Repo rp) {
        StringBuilder b = new StringBuilder();
        if (rp.desc != null && rp.desc.length() > 0) b.append(rp.desc);
        else b.append("（无简介）");
        b.append("  ·  ★").append(Ui.num(rp.stars)).append("  ⑂").append(Ui.num(rp.forks));
        if (rp.lang != null && rp.lang.length() > 0) b.append("  ·  ").append(rp.lang);
        return b.toString();
    }

    /** 排序条：最近更新 / 名称 / 星标 / 最近打开（点即生效，不是 chip 过滤） */
    private View sortBar(Context c) {
        String[] names = {"最近更新", "名称", "星标", "最近打开"};
        String[] keys = {"updated", "full_name", "pushed", "recent"};
        final String cur = store.sort();
        final String[] kk = keys;
        View v = new View(c) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final float[] xs = new float[names.length];
            private final float[] ws = new float[names.length];
            private float d = getResources().getDisplayMetrics().density;

            @Override
            protected void onMeasure(int w, int hh) {
                setMeasuredDimension(MeasureSpec.getSize(w), (int) (d * 44));
            }

            @Override
            protected void onDraw(Canvas cv) {
                cv.drawColor(th.bg());
                Paint lp = Ui.paint(th.faint(), Ui.sp(host, th.fontSp() - 3), false);
                float lx = d * 4;
                cv.drawText("排序", lx, Ui.baseline(lp, 0, getHeight()), lp);
                float x = lx + lp.measureText("排序") + d * 10;
                for (int i = 0; i < names.length; i++) {
                    Paint tp = Ui.paint(isOn(i) ? th.accent() : th.text(), Ui.sp(host, th.fontSp() - 2), isOn(i));
                    float tw = tp.measureText(names[i]);
                    RectF r = new RectF(x - d * 10, d * 7, x + tw + d * 10, getHeight() - d * 7);
                    xs[i] = x; ws[i] = tw;
                    Ui.bgRect(cv, r, d * 8, isOn(i) ? th.accentSoft() : th.card(),
                            isOn(i) ? th.accent() : th.line(), d * 0.8f, p);
                    cv.drawText(names[i], x, Ui.baseline(tp, r.top, r.height()), tp);
                    x = r.right + d * 8;
                }
            }

            private boolean isOn(int i) {
                return kk[i].equals(cur) || (i == 0 && !"full_name".equals(cur) && !"pushed".equals(cur) && !"recent".equals(cur));
            }

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_UP) {
                    for (int i = 0; i < names.length; i++) {
                        if (e.getX() >= xs[i] - d * 10 && e.getX() <= xs[i] + ws[i] + d * 10) {
                            store.set(StoreSortKey(), kk[i]);
                            load(true);
                            return true;
                        }
                    }
                }
                return true;
            }
        };
        return v;
    }

    private String StoreSortKey() { return com.macang.app.core.Store.K_SORT; }

    private void load(boolean force) {
        if (refreshing) return;
        refreshing = true;
        // 清快照已集中到 NativeActivity.dispatchAction（v6.6.0），这里只管拉
        if (loaded) render();
        String sort = "full_name".equals(store.sort()) ? "full" : ("pushed".equals(store.sort()) ? "pushed" : ("recent".equals(store.sort()) ? "pushed" : "pushed"));
        GhApi.myRepos(sort, 1, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> items, boolean fromCache) {
                mine.clear();
                pub.clear();
                for (Map<String, Object> m : items) {
                    GhApi.Repo r = GhApi.repoOf(m);
                    if (r.full.length() == 0) continue;
                    // 口径与 H5 一致：复刻(fork) → 公开仓库；非复刻 → 我建立的
                    // （H5 首页「我建立的 8 / 公开仓库 24」就是这条口径，24 与「归档全部复刻（24）」同源）
                    if (r.fork) pub.add(r); else mine.add(r);
                }
                loaded = true;
                refreshing = false;
                render();
                host.refreshChrome();
            }

            public void fail(final int code, final String msg) {
                refreshing = false;
                loaded = true;
                render();
                host.toast(code == 401 ? "令牌失效，请重新登录" : "拉取失败：" + (msg.length() > 0 ? msg : ("HTTP " + code)));
            }
        });
        // 首屏同时拉一次 /user 补头像与登录名
        if (store.user().length() == 0) {
            GhApi.me(new GhApi.ObjCb() {
                public void ok(Map<String, Object> item, boolean fromCache) {
                    String login = com.macang.app.core.Json.str(item, "login");
                    if (login.length() > 0) {
                        store.set(com.macang.app.core.Store.K_USER, login);
                        store.set(com.macang.app.core.Store.K_AVATAR, com.macang.app.core.Json.str(item, "avatar_url"));
                        host.refreshChrome();
                    }
                }

                public void fail(int code, String msg) { }
            });
        }
    }

    public void onShown() {
        if (loaded) render();
    }

    /** 新建仓库成功后回首页要立刻看到新仓（缓存已作废） */
    public void refreshNow() { load(true); }
}
