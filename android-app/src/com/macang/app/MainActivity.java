package com.macang.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Locale;

/**
 * 码仓 · 安卓客户端
 * 用本机回环 HTTP 服务把 assets 里的单页应用跑在 127.0.0.1 上，
 * 这样 IndexedDB 与 crypto.subtle 都能正常工作（file:// 下不可用）。
 */
public class MainActivity extends Activity {

    private WebView web;
    private AssetServer server;
    private ValueCallback<Uri[]> filePathCallback;
    private static final int REQ_PICK = 1001;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            server = new AssetServer(this);
            server.start();
        } catch (IOException e) {
            Toast.makeText(this, "启动内置服务失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        if (!server.stable) {
            Toast.makeText(this, "本机端口被占用，本次使用临时端口，数据可能与上次不互通", Toast.LENGTH_LONG).show();
        }

        if (Build.VERSION.SDK_INT < 29) {
            try {
                requestPermissions(new String[]{"android.permission.WRITE_EXTERNAL_STORAGE"}, 1);
            } catch (Throwable ignored) {
            }
        }

        web = new WebView(this);
        WebSettings st = web.getSettings();
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        st.setDatabaseEnabled(true);
        st.setAllowFileAccess(false);
        st.setAllowContentAccess(false);
        st.setLoadWithOverviewMode(true);
        st.setUseWideViewPort(true);
        st.setSupportZoom(false);
        st.setBuiltInZoomControls(false);
        st.setMediaPlaybackRequiresUserGesture(false);
        if (Build.VERSION.SDK_INT >= 21) {
            st.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }
        web.setBackgroundColor(0xFFFFFFFF);
        web.addJavascriptInterface(new Bridge(), "AndroidBridge");

        /*
         * 关键：WebView 默认不实现 <input type="file"> 的文件选择器，
         * 不接管 onShowFileChooser 的话，网页里的「选择文件」点了不会有任何反应。
         */
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;
                try {
                    Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");                       // 放开类型，APK 也能选中
                    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    startActivityForResult(Intent.createChooser(i, "选择要上传的文件"), REQ_PICK);
                    return true;
                } catch (Throwable e) {
                    filePathCallback = null;
                    Toast.makeText(MainActivity.this, "打开文件选择器失败：" + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                    return false;
                }
            }
        });

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView v, String url) {
                try {
                    String js = readAsset("bridge.js");
                    if (js != null) v.evaluateJavascript(js, null);
                } catch (Throwable ignored) {
                }
            }
        });

        setContentView(web, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        web.loadUrl("http://127.0.0.1:" + server.port + "/index.html");
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_PICK) {
            if (filePathCallback == null) return;
            Uri[] results = null;
            if (resultCode == RESULT_OK && data != null) {
                try {
                    ClipData clip = data.getClipData();
                    if (clip != null) {
                        results = new Uri[clip.getItemCount()];
                        for (int i = 0; i < clip.getItemCount(); i++) {
                            results[i] = clip.getItemAt(i).getUri();
                        }
                    } else if (data.getData() != null) {
                        results = new Uri[]{data.getData()};
                    }
                } catch (Throwable ignored) {
                    results = null;
                }
            }
            filePathCallback.onReceiveValue(results);   // 取消时也要回调，否则下次点不动
            filePathCallback = null;
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    protected void onDestroy() {
        if (server != null) server.close();
        if (web != null) {
            try {
                web.loadUrl("about:blank");
                web.destroy();
            } catch (Throwable ignored) {
            }
        }
        super.onDestroy();
    }

    private String readAsset(String name) {
        try {
            InputStream is = getAssets().open(name);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            is.close();
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    /* ============ 文件保存（供网页调用） ============ */
    public class Bridge {
        private OutputStream out;
        private Uri uri;
        private String shown = "";

        @JavascriptInterface
        public boolean beginSave(String name, String mime) {
            try {
                String safe = (name == null || name.trim().length() == 0) ? "文件" : name.trim();
                safe = safe.replaceAll("[\\\\/:*?\"<>|]", "_");
                if (mime == null || mime.length() == 0) mime = "application/octet-stream";

                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.MediaColumns.DISPLAY_NAME, safe);
                    cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                    cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/码仓");
                    cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
                    uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (uri == null) return false;
                    out = getContentResolver().openOutputStream(uri);
                    shown = "内部存储/下载/码仓/" + safe;
                } else {
                    File dir = new File(Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_DOWNLOADS), "码仓");
                    if (!dir.exists()) dir.mkdirs();
                    File f = new File(dir, safe);
                    try {
                        out = new BufferedOutputStream(new FileOutputStream(f));
                        shown = "内部存储/下载/码仓/" + safe;
                    } catch (Exception e) {
                        File alt = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), safe);
                        out = new BufferedOutputStream(new FileOutputStream(alt));
                        shown = alt.getAbsolutePath();
                    }
                }
                return out != null;
            } catch (Throwable e) {
                return false;
            }
        }

        @JavascriptInterface
        public void writeChunk(String b64) {
            try {
                if (out != null && b64 != null) {
                    out.write(Base64.decode(b64, Base64.DEFAULT));
                }
            } catch (Throwable ignored) {
            }
        }

        @JavascriptInterface
        public String finishSave() {
            try {
                if (out != null) {
                    out.flush();
                    out.close();
                    out = null;
                }
            } catch (Throwable ignored) {
            }
            try {
                if (uri != null && Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    getContentResolver().update(uri, cv, null, null);
                    uri = null;
                }
            } catch (Throwable ignored) {
            }
            return shown;
        }
    }

    /* ============ 内置静态服务（只监听 127.0.0.1） ============ */
    static class AssetServer implements Runnable {
        /* 端口必须固定：WebView 的 IndexedDB 按「协议://主机:端口」划分存储空间，
           每次启动换端口就等于换了一个全新的空数据库，历史仓库会全部看不到。 */
        private static final int[] PORTS = {38217, 38218, 38219, 38220};

        private final Context ctx;
        private final ServerSocket ss;
        final int port;
        final boolean stable;
        private Thread thread;

        AssetServer(Context c) throws IOException {
            ctx = c.getApplicationContext();
            ServerSocket s = null;
            int p = -1;
            boolean fixed = false;
            for (int cand : PORTS) {
                try {
                    s = new ServerSocket(cand, 50, InetAddress.getByName("127.0.0.1"));
                    p = cand;
                    fixed = true;
                    break;
                } catch (IOException ignored) {
                    // 端口被占用，换下一个固定端口
                }
            }
            if (s == null) {
                s = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
                p = s.getLocalPort();
            }
            ss = s;
            port = p;
            stable = fixed;
        }

        void start() {
            thread = new Thread(this, "ma-cang-assets");
            thread.setDaemon(true);
            thread.start();
        }

        void close() {
            try {
                ss.close();
            } catch (Throwable ignored) {
            }
        }

        public void run() {
            while (!ss.isClosed()) {
                try {
                    Socket s = ss.accept();
                    handle(s);
                } catch (Throwable ignored) {
                }
            }
        }

        private void handle(Socket s) {
            try {
                BufferedInputStream in = new BufferedInputStream(s.getInputStream());
                String line = readLine(in);
                if (line == null) {
                    s.close();
                    return;
                }
                String[] parts = line.split(" ");
                String path = parts.length > 1 ? parts[1] : "/index.html";
                int q = path.indexOf('?');
                if (q >= 0) path = path.substring(0, q);
                if (path.equals("/") || path.length() == 0) path = "/index.html";
                String name = path.startsWith("/") ? path.substring(1) : path;
                String h;
                while ((h = readLine(in)) != null && h.length() > 0) {
                    // 跳过请求头
                }

                byte[] data = null;
                try {
                    InputStream is = ctx.getAssets().open(name);
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
                    is.close();
                    data = bos.toByteArray();
                } catch (Throwable e) {
                    data = null;
                }

                OutputStream os = s.getOutputStream();
                if (data == null) {
                    byte[] body = "找不到该文件".getBytes("UTF-8");
                    os.write(("HTTP/1.1 404 Not Found\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: "
                            + body.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                    os.write(body);
                } else {
                    os.write(("HTTP/1.1 200 OK\r\nContent-Type: " + mimeOf(name)
                            + "\r\nContent-Length: " + data.length
                            + "\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                    os.write(data);
                }
                os.flush();
                s.close();
            } catch (Throwable e) {
                try {
                    s.close();
                } catch (Throwable ignored) {
                }
            }
        }

        private static String readLine(InputStream in) throws IOException {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            int c;
            while ((c = in.read()) != -1) {
                if (c == '\n') break;
                if (c != '\r') bos.write(c);
            }
            if (c == -1 && bos.size() == 0) return null;
            return new String(bos.toByteArray(), "UTF-8");
        }

        private static String mimeOf(String name) {
            String n = name.toLowerCase(Locale.ROOT);
            if (n.endsWith(".html") || n.endsWith(".htm")) return "text/html; charset=utf-8";
            if (n.endsWith(".js")) return "application/javascript; charset=utf-8";
            if (n.endsWith(".css")) return "text/css; charset=utf-8";
            if (n.endsWith(".json")) return "application/json; charset=utf-8";
            if (n.endsWith(".svg")) return "image/svg+xml";
            if (n.endsWith(".png")) return "image/png";
            if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
            if (n.endsWith(".ico")) return "image/x-icon";
            if (n.endsWith(".apk")) return "application/vnd.android.package-archive";
            return "application/octet-stream";
        }
    }
}
