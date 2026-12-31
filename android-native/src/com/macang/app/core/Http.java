package com.macang.app.core;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

/** 极简 HTTP：HttpURLConnection + 线程池，零第三方。 */
public final class Http {

    public interface Cb { void done(Resp r); }

    /** 上传进度回调（工作线程调用，UI 需自行切主线程）；sent/total 为字节 */
    public interface Prog { void p(long sent, long total); }

    public static final class Resp {
        public int code;
        public String body = "";
        public String err = "";
        public Map<String, String> head = new HashMap<String, String>();
        public boolean ok() { return code >= 200 && code < 300; }
        public String msg() {
            if (err.length() > 0) return err;
            try {
                Object o = Json.parse(body);
                String m = Json.str(o, "message", "");
                if (m.length() == 0) m = Json.str(o, "error_description", "");
                return m;
            } catch (Throwable e) { return ""; }
        }
    }

    /* v6.12.0：全 App 统一一个自适应线程池（HTTP、页面异步、WebView 桥接共用）
       以前 HTTP 固定 8 线程、MainActivity 固定 6 线程、桥接裸 new Thread，三处各管各的，
       并发一高就互相抢，低并发时空占线程。现在按 CPU 核数伸缩，空闲 30 秒回收。 */
    private static final int CPU = Math.max(1, Runtime.getRuntime().availableProcessors());
    private static final ThreadPoolExecutor POOL = newAdaptivePool();

    private static ThreadPoolExecutor newAdaptivePool() {
        int core = Math.max(2, Math.min(CPU, 6));
        int max = Math.max(core, Math.min(CPU * 2, 16));
        final java.util.concurrent.atomic.AtomicInteger seq = new java.util.concurrent.atomic.AtomicInteger();
        ThreadPoolExecutor p = new ThreadPoolExecutor(core, max, 30L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<Runnable>(64),
                new ThreadFactory() {
                    public Thread newThread(Runnable r) {
                        Thread t = new Thread(r, "macang-pool-" + seq.incrementAndGet());
                        t.setDaemon(true);
                        return t;
                    }
                },
                new ThreadPoolExecutor.CallerRunsPolicy());
        p.allowCoreThreadTimeOut(true);
        return p;
    }

    /** 统一线程池入口：任何后台活都走这里，不要自建 Executors 池或裸 new Thread */
    public static ExecutorService pool() { return POOL; }

    /** 池状态（关于页/诊断用） */
    /* ---------- v6.12.11：请求计数（本机观察窗口，进程内累计，不懂持久化） ---------- */
    private static final java.util.concurrent.atomic.AtomicLong REQ_N = new java.util.concurrent.atomic.AtomicLong();
    private static final java.util.concurrent.atomic.AtomicLong REQ_FAIL = new java.util.concurrent.atomic.AtomicLong();
    private static final java.util.concurrent.atomic.AtomicLong REQ_MS = new java.util.concurrent.atomic.AtomicLong();
    private static final java.util.concurrent.atomic.AtomicLong REQ_MAX = new java.util.concurrent.atomic.AtomicLong();
    private static volatile String LAST = "";
    /** v6.12.18：最慢 5 次请求（毫秒 + 方法 + 短地址），给日志页做「卡在哪」的直证 */
    private static final long[] SLOW_MS = new long[5];
    private static final String[] SLOW_TXT = new String[5];

    /** 记一次请求（成功/失败、耗时、最慢一次）。线程安全：统计本身不该影响请求 */
    static void mark(long ms, boolean ok, String method, String url) {
        try {
            REQ_N.incrementAndGet();
            REQ_MS.addAndGet(ms < 0 ? 0 : ms);
            if (!ok) REQ_FAIL.incrementAndGet();
            long max = REQ_MAX.get();
            if (ms > max) REQ_MAX.compareAndSet(max, ms);
            LAST = (method == null ? "GET" : method) + " " + shortUrl(url) + "　" + ms + " ms"
                    + (ok ? "" : "　（失败）");
            keepSlow(ms, (method == null ? "GET" : method) + " " + shortUrl(url) + (ok ? "" : "（失败）"));
        } catch (Throwable ignored) { }
    }

    /** v6.12.18：插入有序（降序）的 5 条，只在严格更慢时进榜，避免同毫秒反复替换 */
    private static synchronized void keepSlow(long ms, String txt) {
        if (ms <= 0) return;
        for (int i = 0; i < SLOW_MS.length; i++) {
            if (ms > SLOW_MS[i]) {
                for (int j = SLOW_MS.length - 1; j > i; j--) {
                    SLOW_MS[j] = SLOW_MS[j - 1];
                    SLOW_TXT[j] = SLOW_TXT[j - 1];
                }
                SLOW_MS[i] = ms;
                SLOW_TXT[i] = txt;
                return;
            }
        }
    }

    /** 最慢 5 条，按耗时降序；没有就返回空列表 */
    public static synchronized java.util.List<String> slowest() {
        java.util.List<String> out = new java.util.ArrayList<String>();
        for (int i = 0; i < SLOW_MS.length; i++) {
            if (SLOW_TXT[i] != null) out.add(SLOW_MS[i] + " ms　" + SLOW_TXT[i]);
        }
        return out;
    }

    private static String shortUrl(String url) {
        if (url == null) return "";
        String u = url;
        int i = u.indexOf("api.github.com");
        if (i >= 0) u = u.substring(i + 14);
        int q = u.indexOf('?');
        if (q > 0) u = u.substring(0, q);
        if (u.length() > 44) u = u.substring(0, 44) + "…";
        return u.length() == 0 ? "/" : u;
    }

    public static String reqStats() {
        long n = REQ_N.get(), f = REQ_FAIL.get(), ms = REQ_MS.get(), max = REQ_MAX.get();
        if (n == 0) return "还没发过请求";
        return "共 " + n + " 次 · 失败 " + f + " · 平均 " + (ms / Math.max(1, n)) + " ms · 最慢 " + max + " ms";
    }

    public static long reqCount() { return REQ_N.get(); }

    public static long reqFailCount() { return REQ_FAIL.get(); }

    public static long reqAvgMs() { return REQ_N.get() == 0 ? 0 : REQ_MS.get() / REQ_N.get(); }

    public static long reqMaxMs() { return REQ_MAX.get(); }

    public static String reqLast() { return LAST.length() == 0 ? "还没发过请求" : LAST; }

    public static void resetStats() {
        REQ_N.set(0); REQ_FAIL.set(0); REQ_MS.set(0); REQ_MAX.set(0); LAST = "";
        for (int i = 0; i < SLOW_MS.length; i++) { SLOW_MS[i] = 0; SLOW_TXT[i] = null; }
    }

    public static String poolInfo() {
        return "cpu " + CPU + " · core " + POOL.getCorePoolSize() + " · max " + POOL.getMaximumPoolSize()
                + " · 活跃 " + POOL.getActiveCount() + " · 在用线程 " + POOL.getPoolSize();
    }

    /** 回调统一切主线程：上层任何 cb 里都可直接动 View，不必各自 runOnUiThread */
    private static final android.os.Handler MAIN =
            new android.os.Handler(android.os.Looper.getMainLooper());

    private static void back(final Cb cb, final Resp r) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            public void run() {
                try { cb.done(r); } catch (Throwable ignored) { }
            }
        });
    }

    public static void get(String url, String token, long timeoutMs, Cb cb) {
        req("GET", url, token, null, null, timeoutMs, cb);
    }

    public static void post(String url, String token, String body, String accept, Cb cb) {
        req("POST", url, token, body, accept, 20000, cb);
    }

    /** 上传本地文件（GitHub assets 接口：请求体就是文件本体，raw 流式，不整包进内存） */
    public static void postFile(final String url, final String token, final java.io.File f,
                                final String mime, final Cb cb) {
        postFile(url, token, f, mime, null, cb);
    }

    /** 带字节进度的上传（v6.3.0：发布表单显示百分比） */
    public static void postFile(final String url, final String token, final java.io.File f,
                                final String mime, final Prog prog, final Cb cb) {
        POOL.execute(new Runnable() {
            public void run() {
                final Resp r = doPostFile(url, token, f, mime, prog);
                back(cb, r);
            }
        });
    }

    /** 下载到本地文件；成功后 r.body = 文件绝对路径，失败不动目标文件 */
    public static void download(final String url, final String token, final java.io.File out,
                                final long timeoutMs, final Cb cb) {
        POOL.execute(new Runnable() {
            public void run() {
                final Resp r = doDownload(url, token, out, timeoutMs);
                back(cb, r);
            }
        });
    }

    private static String readAll(HttpURLConnection c) throws Exception {
        InputStream in;
        try {
            in = c.getInputStream();
        } catch (Throwable e) {
            in = c.getErrorStream();
        }
        if (in == null) return "";
        String enc = c.getContentEncoding();
        if (enc != null && enc.toLowerCase().contains("gzip")) in = new GZIPInputStream(in);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return new String(bo.toByteArray(), "UTF-8");
    }

    private static Resp doPostFile(String url, String token, java.io.File f, String mime, Prog prog) {
        Resp r = new Resp();
        HttpURLConnection c = null;
        java.io.FileInputStream in = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000);
            c.setReadTimeout(180000);
            c.setDoOutput(true);
            c.setRequestProperty("User-Agent", "MaCang/6.3 native");
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("Content-Type", mime == null || mime.length() == 0
                    ? "application/octet-stream" : mime);
            if (token != null && token.length() > 0) c.setRequestProperty("Authorization", "Bearer " + token);
            c.setFixedLengthStreamingMode(f.length());
            java.io.OutputStream os = c.getOutputStream();
            in = new java.io.FileInputStream(f);
            byte[] buf = new byte[65536];
            int n;
            long sent = 0, total = f.length(), last = 0;
            while ((n = in.read(buf)) > 0) {
                os.write(buf, 0, n);
                sent += n;
                if (prog != null && (sent - last >= 262144 || sent >= total)) {
                    last = sent;
                    try { prog.p(sent, total); } catch (Throwable ignored) { }
                }
            }
            os.flush();
            os.close();
            r.code = c.getResponseCode();
            r.body = readAll(c);
        } catch (Throwable e) {
            r.err = String.valueOf(e.getMessage());
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
            try { if (c != null) c.disconnect(); } catch (Throwable ignored) { }
        }
        return r;
    }

    private static Resp doDownload(String url, String token, java.io.File out, long timeoutMs) {
        Resp r = new Resp();
        HttpURLConnection c = null;
        java.io.File tmp = new java.io.File(out.getAbsolutePath() + ".part");
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(15000);
            c.setReadTimeout((int) Math.max(20000, timeoutMs));
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "MaCang/6.3 native");
            if (token != null && token.length() > 0 && url.contains("api.github.com")) {
                c.setRequestProperty("Authorization", "Bearer " + token);
            }
            r.code = c.getResponseCode();
            if (r.code >= 200 && r.code < 300) {
                InputStream in = c.getInputStream();
                java.io.FileOutputStream fo = new java.io.FileOutputStream(tmp);
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
                fo.flush();
                fo.close();
                in.close();
                if (out.exists()) out.delete();
                if (!tmp.renameTo(out)) { r.err = "保存失败"; }
                else r.body = out.getAbsolutePath();
            } else {
                r.body = readAll(c);
            }
        } catch (Throwable e) {
            r.err = String.valueOf(e.getMessage());
        } finally {
            try { if (c != null) c.disconnect(); } catch (Throwable ignored) { }
            try { if (tmp.exists() && (r.body == null || !out.exists())) tmp.delete(); } catch (Throwable ignored) { }
        }
        return r;
    }

    public static void req(final String method, final String url, final String token,
                           final String body, final String accept, final long timeoutMs, final Cb cb) {
        POOL.execute(new Runnable() {
            public void run() {
                final Resp r = doReq(method, url, token, body, accept, timeoutMs);
                back(cb, r);
            }
        });
    }

    public static Resp doReq(String method, String url, String token, String body, String accept, long timeoutMs) {
        long t0 = System.currentTimeMillis();
        Resp r = new Resp();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            // v6.12.0：HttpURLConnection 不支持 PATCH（会抛 ProtocolException: Invalid HTTP method），
            // GitHub 的「标已读」正是 PATCH /notifications/threads/{id}，这里反射改 method 字段绕开。
            if ("PATCH".equalsIgnoreCase(method)) {
                try {
                    c.setRequestMethod("POST");
                    java.lang.reflect.Field f = HttpURLConnection.class.getDeclaredField("method");
                    f.setAccessible(true);
                    f.set(c, "PATCH");
                } catch (Throwable e) {
                    r.err = "PATCH 不被当前运行时支持：" + e;
                    return r;
                }
            } else {
                c.setRequestMethod(method);
            }
            c.setConnectTimeout((int) Math.min(15000, timeoutMs));
            c.setReadTimeout((int) timeoutMs);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "MaCang/6.3 native");
            c.setRequestProperty("Accept", accept == null ? "application/vnd.github+json" : accept);
            c.setRequestProperty("Accept-Encoding", "gzip");
            if (token != null && token.length() > 0) {
                c.setRequestProperty("Authorization", "Bearer " + token);
            }
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] b = body.getBytes("UTF-8");
                c.setFixedLengthStreamingMode(b.length);
                c.getOutputStream().write(b);
                c.getOutputStream().flush();
                c.getOutputStream().close();
            }
            r.code = c.getResponseCode();
            for (Map.Entry<String, java.util.List<String>> e : c.getHeaderFields().entrySet()) {
                if (e.getKey() != null && e.getValue() != null && e.getValue().size() > 0) {
                    r.head.put(e.getKey().toLowerCase(), e.getValue().get(0));
                }
            }
            InputStream in;
            try {
                in = c.getInputStream();
            } catch (Throwable e) {
                in = c.getErrorStream();
            }
            if (in != null) {
                String enc = c.getContentEncoding();
                if (enc != null && enc.toLowerCase().contains("gzip")) in = new GZIPInputStream(in);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                r.body = new String(bo.toByteArray(), "UTF-8");
            }
        } catch (Throwable e) {
            r.err = String.valueOf(e.getMessage());
        } finally {
            try { if (c != null) c.disconnect(); } catch (Throwable ignored) { }
        }
        // v6.12.2：所有失败都进环形日志（时间/方法/路径/码/原因），出问题时 App 内可直接查
        if (!r.ok() || r.err.length() > 0) {
            try { com.macang.app.core.ApiLog.add(method, url, r.code, r.msg()); } catch (Throwable ignored) { }
        }
        // v6.12.11：每次请求都记一笔（次数/失败/平均/最慢），设置页有面板可看可清零
        mark(System.currentTimeMillis() - t0, r.ok(), method, url);
        return r;
    }
}
