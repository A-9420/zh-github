package com.macang.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.macang.app.core.AppCtx;
import com.macang.app.core.CrashGuard;
import com.macang.app.core.Secret;
import com.macang.app.core.Store;
import com.macang.app.core.Theme;
import com.macang.app.ui.NetBanner;
import com.macang.app.page.CloudPage;
import com.macang.app.page.HomePage;
import com.macang.app.page.LoginPage;
import com.macang.app.page.MinePage;
import com.macang.app.page.NewRepoPage;
import com.macang.app.page.UserPage;
import com.macang.app.page.Page;
import com.macang.app.page.ReleasesHubPage;
import com.macang.app.page.ReleasesPage;
import com.macang.app.page.RepoPage;
import com.macang.app.page.SettingsPage;
import com.macang.app.page.TabStubPage;
import com.macang.app.page.TrendPage;
import com.macang.app.router.NativeRouter;
import com.macang.app.ui.BottomNav;
import com.macang.app.ui.TopBar;

import java.util.ArrayList;
import java.util.List;

/**
 * 码仓 v6.0.0 · 原生壳（宿主）
 * 结构：自绘 TopBar / 内容区 / 自绘 BottomNav。页面由页面栈管理，底栏由本宿主在固定层承载，
 * 页面栈的摘除/装回与根页入口一次性做对（不靠 setVisibility 猜测）。
 * 深链唯一接收点 = 本 Activity（DeepLinkGate），H5 侧不再解析 hash。
 */
public class NativeActivity extends Activity {

    private TopBar top;
    private NetBanner netBar;
    private FrameLayout content;
    private com.macang.app.ui.PullRefreshLayout puller;
    private BottomNav nav;
    private Theme theme;
    private Store store;

    private final List<Page> stack = new ArrayList<Page>();
    private int curTab = 0;
    private long lastBackAt = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        AppCtx.set(this);
        Secret.init(this);
        CrashGuard.install(this);
        theme = new Theme(this);
        store = Store.get(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bg());
        root.setFitsSystemWindows(true);

        top = new TopBar(this);
        top.onBack = new TopBar.OnBack() {
            public void onBack() { goBack(); }
        };
        top.onAct = new TopBar.OnAct() {
            public void onAction(String key) { dispatchAction(key); }
        };

        // v6.12.2：顶栏下挂离线横幅（断网才显示，点一下统一重试）
        netBar = new NetBanner(this);
        netBar.setVisibility(View.GONE);
        netBar.onRetry = new NetBanner.OnRetry() {
            public void onRetry() {
                syncNetBanner();
                if (com.macang.app.core.Net.isOnline(NativeActivity.this)) rebuild();
                else toast("还是没连上，先开一下网络");
            }
        };

        // v6.12.4：内容区套下拉刷新（只在下滑超过阈值时接管，绝不误伤点击）
        puller = new com.macang.app.ui.PullRefreshLayout(this);
        puller.onPull = new com.macang.app.ui.PullRefreshLayout.OnPull() {
            public void onPull() { doPullRefresh(); }
        };
        content = new FrameLayout(this);
        nav = new BottomNav(this);
        nav.onTab = new BottomNav.OnTab() {
            public void onTab(int idx) { switchTab(idx); }
        };

        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(netBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        puller.addView(content, new FrameLayout.LayoutParams(-1, -1));
        root.addView(puller, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(nav, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
        paintSystemBars();

        if (!store.logged()) {
            open(new LoginPage(this), true);
        } else {
            switchTab(0);
        }
        restoreLast();                 // v6.12.3：先回到上次的页面
        handleIntent(getIntent());     // 深链优先，覆盖恢复结果
    }

    /** v6.12.3：记下栈顶页面的可恢复路径（同 tab 根页会清掉，避免每次启动都跳回旧子页） */
    private void recordPath(Page p) {
        try {
            String h = p == null ? "" : p.path();
            if (h == null || h.length() == 0) {
                if (p != null) store.del("macang-last-path");
            } else {
                store.set("macang-last-path", h);
            }
        } catch (Throwable ignored) { }
    }

    /** v6.12.3：启动恢复到上次所在页面（只恢复原生化域；网页版域不恢复，避免启动即弹 WebView） */
    private void restoreLast() {
        try {
            String h = store.s("macang-last-path", "");
            if (h == null || h.length() < 3) return;
            NativeRouter.Route r = NativeRouter.parseHash(h, null);
            if (r.kind == NativeRouter.WEB || r.kind == NativeRouter.LOGIN) return;
            dispatch(r);
        } catch (Throwable ignored) { }
    }

    /** 只在断网时占位；联网立刻收起，绝不留一条空白把内容往下推 */
    public void syncNetBanner() {
        if (netBar == null) return;
        boolean on = com.macang.app.core.Net.isOnline(this);
        netBar.setVisibility(on ? View.GONE : View.VISIBLE);
        if (!on) netBar.setText(com.macang.app.core.Net.offlineText());
    }

    public Theme theme() { return theme; }

    public Store store() { return store; }

    private void paintSystemBars() {
        try {
            getWindow().setStatusBarColor(theme.dark() ? 0xFF0D1117 : 0xFFF6F8FA);
            getWindow().setNavigationBarColor(theme.card());
            if (Build.VERSION.SDK_INT >= 23) {
                int flag = theme.dark() ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                getWindow().getDecorView().setSystemUiVisibility(flag);
            }
        } catch (Throwable ignored) {
        }
    }

    /* ================= 页面栈 ================= */

    public void open(Page p, boolean asRoot) {
        if (!asRoot && !stack.isEmpty()) {
            try { stack.get(stack.size() - 1).onHidden(); } catch (Throwable ignored) { }
        } else if (asRoot) {
            for (Page q : stack) { try { q.onHidden(); } catch (Throwable ignored) { } }
            stack.clear();
        }
        stack.add(p);
        showTop();
    }

    private void showTop() {
        if (stack.isEmpty()) return;
        Page p = stack.get(stack.size() - 1);
        content.removeAllViews();
        View v = null;
        try {
            v = p.build();
        } catch (Throwable e) {
            Toast.makeText(this, "页面构建失败：" + e, Toast.LENGTH_LONG).show();
        }
        if (v != null) {
            if (v.getParent() instanceof android.view.ViewGroup) {
                ((android.view.ViewGroup) v.getParent()).removeView(v);   // 防御：已被挂载的 View 先摘下，绝不让 addView 抛
            }
            content.addView(v, new FrameLayout.LayoutParams(-1, -1));
        }
        top.clearActs();
        top.setTitle(p.title());
        top.setSub(p.subtitle());
        top.setBack(p.showBack() && !p.isTabRoot());
        for (String a : p.actions()) top.act(a);
        nav.setVisibility(p instanceof LoginPage ? View.GONE : View.VISIBLE);
        nav.setCurrent(curTab);
        syncNetBanner();
        com.macang.app.core.Trace.set(p);   // v6.12.26：崩溃现场要知道停在哪一页
        recordPath(p);
        try { p.onShown(); } catch (Throwable ignored) { }
    }

    public void refreshChrome() {
        if (stack.isEmpty()) return;
        Page p = stack.get(stack.size() - 1);
        top.setTitle(p.title());
        top.setSub(p.subtitle());
        top.setBack(p.showBack() && !p.isTabRoot());
        top.clearActs();
        for (String a : p.actions()) top.act(a);
        nav.invalidate();
        top.invalidate();
    }

    public void rebuild() {
        Page p = stack.isEmpty() ? null : stack.get(stack.size() - 1);
        if (p == null) return;
        com.macang.app.core.Trace.set(p);
        content.removeAllViews();
        View v = p.build();
        if (v == null) return;
        if (v.getParent() instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) v.getParent()).removeView(v);
        }
        content.addView(v, new FrameLayout.LayoutParams(-1, -1));
        top.clearActs();
        top.setTitle(p.title());
        top.setSub(p.subtitle());
        top.setBack(p.showBack() && !p.isTabRoot());
        for (String a : p.actions()) top.act(a);
        top.invalidate();
        nav.invalidate();
        syncNetBanner();
    }

    public boolean goBack() {
        if (stack.size() > 1) {
            Page p = stack.remove(stack.size() - 1);
            try { p.onHidden(); } catch (Throwable ignored) { }
            showTop();
            return true;
        }
        Page root = stack.isEmpty() ? null : stack.get(0);
        if (root != null && !root.isTabRoot()) {
            // 根为子页（如登录、深链直达的仓库页）→ 回 tab 根
            switchTab(curTab);
            return true;
        }
        return false;
    }

    public void switchTab(int idx) {
        curTab = idx;
        nav.setCurrent(idx);
        if (idx == 0) {
            HomePage p = new HomePage(this);
            p.setTabRoot(true);
            open(p, true);
        } else if (idx == 1) {
            CloudPage p = new CloudPage(this);
            p.setTabRoot(true);
            open(p, true);
        } else if (idx == 2) {
            TrendPage p = new TrendPage(this);
            p.setTabRoot(true);
            open(p, true);
        } else if (idx == 3) {
            // v6.7.0：第五个 tab「发布」——直接进发布与安装包，不用再绕「我的」
            ReleasesHubPage p = new ReleasesHubPage(this);
            p.setTabRoot(true);
            open(p, true);
        } else {
            MinePage p = new MinePage(this);
            p.setTabRoot(true);
            open(p, true);
        }
    }

    /**
     * v6.12.4：下拉刷新的唯一落点。
     * 页面自己声明了 refresh 动作（会清缓存并重取）就走它；没声明的页面至少重建一次，
     * 保证「拉了就有反应」，不会出现拉一下什么都不发生的死手势。
     */
    private void doPullRefresh() {
        Page p = stack.isEmpty() ? null : stack.get(stack.size() - 1);
        if (p == null) return;
        boolean has = false;
        try {
            for (String a : p.actions()) if ("refresh".equals(a)) { has = true; break; }
        } catch (Throwable ignored) { }
        if (has) {
            dispatchAction("refresh");
        } else {
            try { store.clearCache(); } catch (Throwable ignored) { }
            rebuild();
        }
    }

    /* ================= 动作 ================= */

    private void dispatchAction(String key) {
        if ("theme".equals(key)) {
            theme.setMode(theme.dark() ? "light" : "dark");
            theme.bump();
            paintSystemBars();
            rebuild();
            return;
        }
        // v6.6.0：刷新即清缓存统一在这里生效——以后新增页面不用各自再写一遍
        if ("refresh".equals(key)) {
            try { store.clearCache(); } catch (Throwable ignored) { }
        }
        if (!stack.isEmpty()) stack.get(stack.size() - 1).onAction(key);
    }

    /** 深链唯一入口 */
    @Override
    public void onNewIntent(Intent it) {
        super.onNewIntent(it);
        setIntent(it);
        handleIntent(it);
    }

    @Override
    protected void onResume() {
        super.onResume();
        syncNetBanner();                 // v6.12.2：回到前台先看网络，断了就先挂横幅
        try {
            Page p = stack.isEmpty() ? null : stack.get(stack.size() - 1);
            if (p != null) p.onShown();
        } catch (Throwable ignored) { }
    }

    private void handleIntent(Intent it) {
        if (it == null) return;
        try {
            if (!Intent.ACTION_VIEW.equals(it.getAction())) return;
            Uri data = it.getData();
            if (data == null) return;
            if (!"macang".equals(data.getScheme())) {
                openWeb(data.toString());
                return;
            }
            NativeRouter.Route r = NativeRouter.parse(data);
            dispatch(r);
        } catch (Throwable ignored) {
        }
    }

    public void dispatch(NativeRouter.Route r) {
        switch (r.kind) {
            case NativeRouter.REPO:
                open(new RepoPage(this, r.full), false);
                break;
            case NativeRouter.RELEASES:
                open(new RepoPage(this, r.full), false);
                open(new ReleasesPage(this, r.full), false);
                break;
            case NativeRouter.MINE:
                switchTab(3);
                break;
            case NativeRouter.SETTINGS:
                open(new SettingsPage(this), false);
                break;
            case NativeRouter.LOGIN:
                open(new LoginPage(this), true);
                break;
            case NativeRouter.HOME:
                switchTab(0);
                break;
            case NativeRouter.CLOUD:
                switchTab(1);
                break;
            case NativeRouter.TREND:
                switchTab(2);
                break;
            case NativeRouter.NEWREPO:
                open(new NewRepoPage(this), false);
                break;
            // v6.12.1：已原生化域的深链，直接进原生页，不再绕网页版
            case NativeRouter.STARS:
                open(new com.macang.app.page.StarredPage(this), false);
                break;
            case NativeRouter.SEARCH:
                open(new com.macang.app.page.SearchPage(this, ""), false);
                break;
            case NativeRouter.NOTIFY:
                open(new com.macang.app.page.NotifyPage(this), false);
                break;
            // v6.12.28：崩溃日志详情页深链（macang://crash），不用再连点解锁进调试区
            case NativeRouter.CRASH:
                open(new com.macang.app.page.CrashLogPage(this), false);
                break;
            // v6.12.30：调试区自动化入口，只为让验机脚本能自助做到「解锁调试区 / 造一次崩」这两步，
            // 免得每版都靠人肉连点「关于」5 次或点坐标（自绘界面没有 resource-id，点坐标极脆）
            case NativeRouter.DEBUG_UNLOCK:
                com.macang.app.core.Store.get(this).setBool("macang-dev-unlocked", true);
                android.widget.Toast.makeText(this, "调试区已解锁：设置 → 外观与主题 底部可见", android.widget.Toast.LENGTH_LONG).show();
                open(new SettingsPage(this), false);
                break;
            case NativeRouter.DEBUG_CRASH:
                debugCrash();
                break;
            case NativeRouter.DEBUG_PASTE: {
                // 只为取证「写剪贴板 → 读剪贴板 → 清洗空白 → 回填」整条链；结果同步写一行 logcat
                final com.macang.app.page.LoginPage lp = new com.macang.app.page.LoginPage(this);
                open(lp, true);
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                    public void run() { lp.fillTestToken(); }
                }, 1200);
                break;
            }
            case NativeRouter.UPDATES:
                open(new com.macang.app.page.UpdateInfoPage(this), false);
                break;
            case NativeRouter.USER:
                open(new com.macang.app.page.UserPage(this, r.owner), false);
                break;
            case NativeRouter.ISSUES:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.IssuesPage(this, r.full), false);
                break;
            case NativeRouter.COMMITS:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.CommitsPage(this, r.full), false);
                break;
            case NativeRouter.PULLS:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.PullsPage(this, r.full), false);
                break;
            // v6.12.2：详情页深链
            case NativeRouter.ISSUE_DETAIL:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.IssuePage(this, r.full, r.no), false);
                break;
            case NativeRouter.PULL_DETAIL:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.PullPage(this, r.full, r.no), false);
                break;
            case NativeRouter.COMMIT_DETAIL:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.CommitPage(this, r.full, r.sha), false);
                break;
            case NativeRouter.REPO_SETTINGS:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.RepoSettingsPage(this, r.full), false);
                break;
            case NativeRouter.COLLABORATORS:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.CollaboratorsPage(this, r.full), false);
                break;
            case NativeRouter.CODE_SEARCH:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.CodeSearchPage(this, r.full), false);
                break;
            case NativeRouter.GISTS:
                open(new com.macang.app.page.GistsPage(this), false);
                break;
            case NativeRouter.MY_ISSUES:
                open(new com.macang.app.page.MyIssuesPage(this), false);
                break;
            case NativeRouter.ACTIONS:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.ActionsPage(this, r.full), false);
                break;
            case NativeRouter.BRANCHES:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.BranchesPage(this, r.full), false);
                break;
            case NativeRouter.PROJECTS:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.ProjectsPage(this, r.full), false);
                break;
            case NativeRouter.KEYS:
                open(new com.macang.app.page.SshKeysPage(this), false);
                break;
            case NativeRouter.PACKAGES:
                open(new com.macang.app.page.PackagesPage(this), false);
                break;
            case NativeRouter.SECURITY:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.SecurityPage(this, r.full), false);
                break;
            case NativeRouter.DISCUSSIONS:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.DiscussionsPage(this, r.full), false);
                break;
            case NativeRouter.DISCUSSION_DETAIL:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.DiscussionPage(this, r.full,
                        Integer.parseInt(r.path == null || r.path.length() == 0 ? "0" : r.path)), false);
                break;
            case NativeRouter.INSIGHTS:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.InsightsPage(this, r.full), false);
                break;
            case NativeRouter.TEAM:
                open(new com.macang.app.page.OrgPage(this, r.owner), false);
                open(new com.macang.app.page.TeamPage(this, r.owner, r.path), false);
                break;
            case NativeRouter.MILESTONE:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.MilestonePage(this, r.full), false);
                break;
            case NativeRouter.LABELS:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.LabelsPage(this, r.full), false);
                break;
            case NativeRouter.FILES:
                // v6.12.20：目录页原生支持任意 ref —— v6.12.19 的「带 ref 交回网页版」是补丁，已撤
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.FilesPage(this, r.full, r.path,
                        com.macang.app.router.NativeRouter.param(r.query, "ref")), false);
                break;
            case NativeRouter.FILE_VIEW:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.FilePage(this, r.full, r.path,
                        com.macang.app.router.NativeRouter.param(r.query, "ref")), false);
                break;
            case NativeRouter.NEW_ISSUE:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.NewIssuePage(this, r.full), false);
                break;
            case NativeRouter.GIST_DETAIL:
                open(new com.macang.app.page.GistPage(this, r.path), false);
                break;
            case NativeRouter.NOTIFY_DETAIL:
                open(new com.macang.app.page.NotifyDetailPage(this, r.path), false);
                break;
            case NativeRouter.FOLLOWING:
                open(new UserPage(this, r.owner), false);
                open(new com.macang.app.page.FollowPage(this, r.owner, com.macang.app.page.FollowPage.MODE_FOLLOWING), false);
                break;
            case NativeRouter.FOLLOWERS:
                open(new UserPage(this, r.owner), false);
                open(new com.macang.app.page.FollowPage(this, r.owner, com.macang.app.page.FollowPage.MODE_FOLLOWERS), false);
                break;
            case NativeRouter.STATUS:
                open(new com.macang.app.page.StatusPage(this), false);
                break;
            case NativeRouter.ORG_PEOPLE:
                open(new com.macang.app.page.OrgPage(this, r.owner), false);
                open(new com.macang.app.page.OrgPeoplePage(this, r.owner, r.tail), false);
                break;
            case NativeRouter.REPO_PEOPLE:
                open(new RepoPage(this, r.full), false);
                open(new com.macang.app.page.RepoPeoplePage(this, r.full, r.path), false);
                break;
            case NativeRouter.CACHE:
                open(new com.macang.app.page.CachePage(this), false);
                break;
            case NativeRouter.EVENTS:
                if (r.owner.length() > 0) open(new UserPage(this, r.owner), false);
                open(new com.macang.app.page.EventsPage(this, r.owner), false);
                break;
            default:
                openWeb(r.hash);
        }
    }

    /** 交回 H5 引擎（未原生化域 / 富文本 / 网页预览） */
    public void openWeb(String hash) {
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.setAction(Intent.ACTION_VIEW);
            i.setData(Uri.parse(NativeRouter.toMacang(hash)));
            startActivity(i);
        } catch (Throwable e) {
            Toast.makeText(this, "打开网页版失败：" + e, Toast.LENGTH_LONG).show();
        }
    }

    public void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    /** 系统文件选择（原生上传附件用）；结果回传给栈顶页 */
    public static final int REQ_PICK = 4101;

    public void pickFile(String mime) {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType(mime == null || mime.length() == 0 ? "*/*" : mime);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, REQ_PICK);
        } catch (Throwable e) {
            toast("打不开文件选择器：" + e);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        Page p = stack.isEmpty() ? null : stack.get(stack.size() - 1);
        if (p != null) {
            try { p.onActivityResult(req, res, data); } catch (Throwable e) { toast("处理选择结果失败：" + e); }
        }
    }

    /** 当前栈顶页（页面间刷新用） */
    public Page top() { return stack.isEmpty() ? null : stack.get(stack.size() - 1); }

    @Override
    public void onBackPressed() {
        Page p = stack.isEmpty() ? null : stack.get(stack.size() - 1);
        if (p != null && p.onBack()) return;
        if (goBack()) return;
        long now = System.currentTimeMillis();
        if (now - lastBackAt < 1800) {
            super.onBackPressed();
        } else {
            lastBackAt = now;
            toast("再按一次退出");
        }
    }

    @Override
    protected void onDestroy() {
        for (Page p : stack) { try { p.onHidden(); } catch (Throwable ignored) { } }
        stack.clear();
        super.onDestroy();
    }
    /** v6.12.30：造一次可控崩溃（仅验机脚本用；3 秒后在后台线程抛异常，写完崩溃日志 App 退出） */
    private void debugCrash() {
        android.widget.Toast.makeText(this, "3 秒后崩，随后重进 macang://crash 可读崩溃日志", android.widget.Toast.LENGTH_LONG).show();
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            public void run() {
                Thread t = new Thread(new Runnable() {
                    public void run() {
                        throw new IllegalStateException("[v6.12.30 调试] 深链造崩：用于核对崩溃头六要素");
                    }
                }, "macang-dev-crash-deeplink");
                t.start();
            }
        }, 3000);
    }

}
