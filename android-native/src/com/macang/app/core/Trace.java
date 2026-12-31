package com.macang.app.core;

/**
 * 崩溃现场：把「崩在哪个页面、哪条路由、最近发了哪些请求」记在内存里，供崩溃日志使用。
 *
 * v6.12.26：以前 crash.log 只有时间/机型/Android 版本 + 堆栈，真机出问题时读不出
 * 用户当时在看哪一页 —— 同一个崩溃可能来自首页、仓库详情或某个深链落地页，
 * 没有上下文就只能靠猜。
 *
 * 只存字符串，不存任何令牌或响应正文。
 */
public final class Trace {

    private Trace() { }

    /** 当前路由 hash，如 #/ghx/repo/A-9420/lanzou-classic/code */
    public static volatile String route = "";
    /** 当前页面类名简写，如 RepoPage */
    public static volatile String page = "";
    /** 最近 3 条请求 cacheKey（不含令牌、不含正文） */
    public static volatile String reqs = "";

    private static final java.util.ArrayDeque<String> RING = new java.util.ArrayDeque<String>();

    public static synchronized void noteReq(String key) {
        if (key == null) return;
        RING.addFirst(key.length() > 60 ? key.substring(0, 60) : key);
        while (RING.size() > 3) RING.removeLast();
        StringBuilder b = new StringBuilder();
        for (String s : RING) {
            if (b.length() > 0) b.append(" ← ");
            b.append(s);
        }
        reqs = b.toString();
    }

    public static void set(Object p) {
        if (p == null) { route = ""; page = ""; return; }
        try { route = String.valueOf(p.getClass().getMethod("path").invoke(p)); } catch (Throwable e) { route = ""; }
        page = p.getClass().getSimpleName();
    }

    public static String line() {
        return "路由 " + (route.length() == 0 ? "（未进入页面）" : route)
                + " / 页面 " + (page.length() == 0 ? "—" : page)
                + " / 最近请求 " + (reqs.length() == 0 ? "—" : reqs);
    }
}
