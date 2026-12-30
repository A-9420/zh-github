package com.macang.app.core;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;

/** 极简 HTTP：HttpURLConnection + 线程池，零第三方。 */
public final class Http {

    public interface Cb { void done(Resp r); }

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

    private static final ExecutorService POOL = Executors.newFixedThreadPool(8);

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
        POOL.execute(new Runnable() {
            public void run() {
                final Resp r = doPostFile(url, token, f, mime);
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

    private static Resp doPostFile(String url, String token, java.io.File f, String mime) {
        Resp r = new Resp();
        HttpURLConnection c = null;
        java.io.FileInputStream in = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000);
            c.setReadTimeout(180000);
            c.setDoOutput(true);
            c.setRequestProperty("User-Agent", "MaCang/6.1 native");
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("Content-Type", mime == null || mime.length() == 0
                    ? "application/octet-stream" : mime);
            if (token != null && token.length() > 0) c.setRequestProperty("Authorization", "Bearer " + token);
            c.setFixedLengthStreamingMode(f.length());
            java.io.OutputStream os = c.getOutputStream();
            in = new java.io.FileInputStream(f);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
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
            c.setRequestProperty("User-Agent", "MaCang/6.1 native");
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
        Resp r = new Resp();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout((int) Math.min(15000, timeoutMs));
            c.setReadTimeout((int) timeoutMs);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "MaCang/6.0 native");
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
        return r;
    }
}
