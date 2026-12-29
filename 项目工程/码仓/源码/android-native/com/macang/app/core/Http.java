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
