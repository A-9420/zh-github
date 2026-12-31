package com.macang.app.core;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 接口错误日志（v6.12.2）。
 *
 * 定位到的缺陷：全 App 出错只有「页面上一行红字」+ 一个 Toast，出错后就地消失。
 * 用户报「用着用着就不动了」时，没有任何可看的东西——是哪台接口、哪一码、几点都不留痕，
 * 只能靠复现。这里做一个环形日志：所有 HTTP 失败（含 401/403/404/422/5xx/网络异常）都记一条，
 * 时间 + 方法 + 路径 + 码 + 一句原因，只留最近 120 条，进「接口日志」页可看、可复制、可清空。
 *
 * 硬约束：只记路径不记完整 URL 的 query（可能带 token）；绝不落盘到外部存储，只进 SharedPreferences 单键。
 */
public final class ApiLog {

    public static final int MAX = 120;
    private static final String KEY = "mc-apilog";
    private static final SimpleDateFormat FMT = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US);

    private static final List<String> LINES = new ArrayList<String>();
    private static boolean loaded = false;

    /** 一条：时间｜方法｜路径｜码｜原因 */
    public static synchronized void add(String method, String url, int code, String why) {
        ensure();
        String path = shortPath(url);
        StringBuilder b = new StringBuilder();
        b.append(FMT.format(new Date()));
        b.append("  ").append(method == null ? "GET" : method);
        b.append("  ").append(path);
        b.append("  ").append(code == 0 ? "NET" : String.valueOf(code));
        if (why != null && why.length() > 0) b.append("  ").append(why.length() > 80 ? why.substring(0, 80) : why);
        LINES.add(0, b.toString());                 // 新的在前
        while (LINES.size() > MAX) LINES.remove(LINES.size() - 1);
        persist();
    }

    /** 只留 host 之后的路径，去掉 query（query 里可能夹带敏感参数） */
    private static String shortPath(String url) {
        if (url == null) return "";
        String s = url;
        int qi = s.indexOf('?');
        if (qi > 0) s = s.substring(0, qi);
        int p = s.indexOf("://");
        if (p > 0) {
            int slash = s.indexOf('/', p + 3);
            s = slash > 0 ? s.substring(slash) : s.substring(p + 3);
        }
        return s.replace("https://api.github.com", "");
    }

    public static synchronized List<String> lines() {
        ensure();
        return new ArrayList<String>(LINES);
    }

    public static synchronized int count() { ensure(); return LINES.size(); }

    public static synchronized String text() {
        ensure();
        StringBuilder b = new StringBuilder();
        for (String l : LINES) b.append(l).append('\n');
        return b.toString();
    }

    public static synchronized void clear() {
        LINES.clear();
        persist();
    }

    private static void ensure() {
        if (loaded) return;
        loaded = true;
        try {
            String raw = Store.get(AppCtx.get()).s(KEY, "");
            if (raw != null && raw.length() > 0) {
                String[] parts = raw.split("\n");
                for (int i = 0; i < parts.length && i < MAX; i++) {
                    if (parts[i].trim().length() > 0) LINES.add(parts[i]);
                }
            }
        } catch (Throwable ignored) { }
    }

    private static void persist() {
        try {
            StringBuilder b = new StringBuilder();
            for (String l : LINES) b.append(l).append('\n');
            Store.get(AppCtx.get()).set(KEY, b.toString());
        } catch (Throwable ignored) { }
    }
}
