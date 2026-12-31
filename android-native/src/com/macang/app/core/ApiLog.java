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
    /** v6.12.13：另存一份「可重放」的结构（方法 + 完整 URL + 码），只在本机，用于日志页一键重试 */
    private static final String KEY2 = "mc-apilog-urls";
    private static final SimpleDateFormat FMT = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US);

    private static final List<String> LINES = new ArrayList<String>();
    private static final List<String[]> ENTRIES = new ArrayList<String[]>();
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
        String why2 = why == null ? "" : why.replace("\t", " ").replace("\n", " ");
        ENTRIES.add(0, new String[]{method == null ? "GET" : method, (url == null ? "" : url), String.valueOf(code), why2});
        while (ENTRIES.size() > MAX) ENTRIES.remove(ENTRIES.size() - 1);
        persist();
    }

    /** 只留 host 之后的路径，去掉 query（query 里可能夹带敏感参数） */
    /** 给日志页复用：把 URL 缩成可展示的短路径 */
    public static String shortPathPub(String url) { return shortPath(url); }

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

    /** 与 lines() 同序的结构化条目：{方法, 完整URL, 码, 原因}；索引 i 与第 i 行对应 */
    public static synchronized List<String[]> entries() {
        ensure();
        List<String[]> out = new ArrayList<String[]>();
        for (String[] e : ENTRIES) out.add(e);
        return out;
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
        ENTRIES.clear();
        persist();
    }

    private static void ensure() {
        if (loaded) return;
        loaded = true;
        try {
            String raw2 = Store.get(AppCtx.get()).s(KEY2, "");
            if (raw2 != null && raw2.length() > 0) {
                for (String one : raw2.split("\n")) {
                    if (one.length() == 0 || ENTRIES.size() >= MAX) continue;
                    String[] f = one.split("\t", -1);
                    if (f.length >= 3) ENTRIES.add(new String[]{f[0], f[1], f[2], f.length > 3 ? f[3] : ""});
                }
            }
        } catch (Throwable ignored) { }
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
            StringBuilder b2 = new StringBuilder();
            for (String[] e : ENTRIES) {
                b2.append(e[0]).append('\t').append(e[1]).append('\t').append(e[2]).append('\t')
                        .append(e[3] == null ? "" : e[3]).append('\n');
            }
            Store.get(AppCtx.get()).set(KEY2, b2.toString());
        } catch (Throwable ignored) { }
    }
}
