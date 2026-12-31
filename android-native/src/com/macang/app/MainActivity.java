package com.macang.app;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.SharedPreferences;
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
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.security.KeyStore;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * 码仓 · 安卓客户端
 * 用本机回环 HTTP 服务把 assets 里的单页应用跑在 127.0.0.1 上，
 * 这样 IndexedDB 与 crypto.subtle 都能正常工作（file:// 下不可用）。
 */
public class MainActivity extends Activity {

    private WebView web;
    // v6.12.0：不再自建固定 6 线程池，统一走 core/Http 的自适应池（全 App 一个池）
    private final java.util.concurrent.ExecutorService HTTP_POOL = com.macang.app.core.Http.pool();
    private AssetServer server;
    private ValueCallback<Uri[]> filePathCallback;
    private static final int REQ_PICK = 1001;
    private long lastBackAt = 0;
    private String curTheme = "light";
    private String pendingJs = null;     // 页面加载完后要执行的 JS（分享/深链）
    private volatile boolean pageReady = false;   // 页面是否已加载完（未完成时 JS 会静默丢弃）
    private android.widget.FrameLayout shell;     // 只装 WebView 与兜底页
    private android.widget.LinearLayout fallback; // v6.12.25：网页壳白屏时的原生出口

    /**
     * v6.12.25 白屏守卫。
     * 实测现象：H5 壳在未登录 / 存储被清后停在纯白，里外没有任何提示，
     * 用户唯一能做的是把整页划来划去看有没有东西。这里在页面加载完 3 秒后量一次
     * body 文本长度，低于阈值就换成原生兜底页 —— 判断只看渲染结果，不猜原因。
     */
    private void armBlankGuard() {
        if (web == null) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            public void run() {
                if (web == null || fallback == null) return;
                try {
                    web.evaluateJavascript("(function(){try{var b=document.body;"
                            + "if(!b)return 0;return (b.innerText||'').trim().length;}catch(e){return 0;}})()",
                            new ValueCallback<String>() {
                                public void onReceiveValue(String val) {
                                    int n = 0;
                                    try {
                                        String t = val == null ? "" : val.replace("\"", "").trim();
                                        n = Integer.parseInt(t);
                                    } catch (Throwable ignored) {
                                    }
                                    if (n < 20) showFallback("网页壳渲染出来是空的（正文 " + n + " 字）");
                                }
                            });
                } catch (Throwable ignored) {
                }
            }
        }, 3000);
    }

    private void showFallback(final String why) {
        runOnUiThread(new Runnable() {
            public void run() {
                if (fallback == null) return;
                android.widget.TextView sub = (android.widget.TextView) fallback.getTag();
                if (sub != null) sub.setText(why + "。原生界面不受影响，可以直接进。");
                fallback.setVisibility(android.view.View.VISIBLE);
                fallback.bringToFront();
            }
        });
    }

    private android.view.View buildFallback() {
        fallback = new android.widget.LinearLayout(this);
        fallback.setOrientation(android.widget.LinearLayout.VERTICAL);
        fallback.setBackgroundColor(0xFFF6F8FA);
        fallback.setGravity(android.view.Gravity.CENTER);
        fallback.setPadding(dp(24), dp(24), dp(24), dp(24));
        fallback.setVisibility(android.view.View.GONE);

        android.widget.TextView t = new android.widget.TextView(this);
        t.setText("网页壳没渲染出来");
        t.setTextSize(17);
        t.setTextColor(0xFF1F2328);
        t.setGravity(android.view.Gravity.CENTER);
        fallback.addView(t);

        android.widget.TextView sub = new android.widget.TextView(this);
        sub.setText("原生界面不受影响，可以直接进。");
        sub.setTextSize(13);
        sub.setTextColor(0xFF656D76);
        sub.setGravity(android.view.Gravity.CENTER);
        sub.setPadding(0, dp(8), 0, dp(16));
        fallback.addView(sub);
        fallback.setTag(sub);

        android.widget.Button go = new android.widget.Button(this);
        go.setText("进入原生界面");
        go.setOnClickListener(new android.view.View.OnClickListener() {
            public void onClick(android.view.View v) {
                startActivity(new Intent(MainActivity.this, NativeActivity.class));
                finish();
            }
        });
        fallback.addView(go);

        android.widget.Button retry = new android.widget.Button(this);
        retry.setText("重试网页壳");
        retry.setOnClickListener(new android.view.View.OnClickListener() {
            public void onClick(android.view.View v) {
                if (fallback != null) fallback.setVisibility(android.view.View.GONE);
                pageReady = false;
                try { web.reload(); } catch (Throwable ignored) {}
            }
        });
        fallback.addView(retry);
        return fallback;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
    /** v6.12.26：崩溃日志文件名对外开放，供设置页调试区读取 */
    public static final String CRASH_FILE = "crash.log";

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
        // v5.40.10：打开 WebView 远程调试（仅 adb 授权后可连，用于真机取证：adb forward tcp:9222 localabstract:webview_devtools_remote_<pid>）
        try { WebView.setWebContentsDebuggingEnabled(true); } catch (Throwable ignored) {}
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
        web.setOverScrollMode(WebView.OVER_SCROLL_NEVER);
        web.addJavascriptInterface(new Bridge(), "AndroidBridge");
        web.addJavascriptInterface(new Uploader(), "AndroidUpload");
        web.addJavascriptInterface(new SecretStore(), "AndroidSecret");
        installCrashHandler();

        // 原生感：系统栏与页面同色，图标深色
        try {
            getWindow().setStatusBarColor(0xFFF6F8FA);
            getWindow().setNavigationBarColor(0xFFFFFFFF);
            if (Build.VERSION.SDK_INT >= 23) {
                web.setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            }
        } catch (Throwable ignored) {
        }
        // 清理上次残留的分享临时文件
        try {
            File sd = new File(getCacheDir(), "share");
            File[] olds = sd.listFiles();
            if (olds != null) for (File f : olds) f.delete();
        } catch (Throwable ignored) {
        }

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
                pageReady = true;
                try {
                    String js = readAsset("bridge.js");
                    if (js != null) v.evaluateJavascript(js, null);
                } catch (Throwable ignored) {
                }
                flushPending();
                // v6.12.25：白屏守卫（真机实测：H5 壳没登录态时停在纯白，用户只能看到一片白）
                armBlankGuard();
            }

            @Override
            public void onReceivedError(WebView v, int code, String desc, String failingUrl) {
                // 连内置静态服务都没起来时，别再让用户对着白屏猜
                if (failingUrl != null && failingUrl.indexOf("127.0.0.1") >= 0) showFallback("内置网页服务没回内容（" + desc + "）");
            }
        });

        shell = new android.widget.FrameLayout(this);
        shell.addView(web, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        shell.addView(buildFallback(), new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(shell);
        web.loadUrl("http://127.0.0.1:" + server.port + "/index.html");
        handleIntent(getIntent());
    }

    /* ---------- 分享接收 / 深链 ---------- */
    private void flushPending() {
        if (pendingJs == null || web == null) return;
        final String js = pendingJs;
        pendingJs = null;
        try { web.evaluateJavascript(js, null); } catch (Throwable ignored) {}
    }

    private void runJs(final String js) {
        runOnUiThread(new Runnable() {
            public void run() {
                if (web == null || !pageReady) { pendingJs = js; return; }
                try {
                    web.evaluateJavascript(js, null);
                } catch (Throwable e) {
                    pendingJs = js;
                }
            }
        });
    }

    private static String jsStr(String s) {
        if (s == null) return "''";
        StringBuilder b = new StringBuilder("'");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': b.append("\\\\"); break;
                case '\'': b.append("\\'"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '<': b.append("\\u003c"); break;
                default: b.append(c);
            }
        }
        return b.append("'").toString();
    }

    private void handleIntent(Intent it) {
        if (it == null) return;
        try {
            String action = it.getAction();
            if (Intent.ACTION_SEND.equals(action) || Intent.ACTION_VIEW.equals(action)) {
                String text = null;
                Uri data = it.getData();
                if (Intent.ACTION_VIEW.equals(action) && data != null) {
                    String sch = data.getScheme() == null ? "" : data.getScheme();
                    if ("macang".equals(sch)) {
                        StringBuilder p = new StringBuilder();
                        if (data.getHost() != null) p.append(data.getHost());
                        if (data.getPath() != null) p.append(data.getPath());
                        String q = data.getQuery();
                        String path = p.toString().replaceAll("^/+", "").replaceAll("/+$", "");
                        String hash = "#/ghx/" + path + (q != null && q.length() > 0 ? "?" + q : "");
                        // v5.40.9：同值 hash 赋值不会触发 hashchange（真机冷启深链停在列表页的根因），
                        // 改为「不同值就赋值 + 同值则手动派发 hashchange」，页面未就绪时由 pendingJs 在 onPageFinished 后补发
                        final String js = "(function(){try{var h=" + jsStr(hash)
                                + ";window.__dlHash=h;window.__dlN=(window.__dlN||0)+1;"
                                + "if(location.hash===h){try{window.dispatchEvent(new HashChangeEvent('hashchange'));}catch(e){"
                                + "try{window.dispatchEvent(new Event('hashchange'));}catch(e2){}}}else{location.hash=h;}"
                                + "}catch(e){}})()";
                        runJs(js);
                        return;
                    }
                    text = data.toString();
                } else {
                    CharSequence cs = it.getCharSequenceExtra(Intent.EXTRA_TEXT);
                    if (cs == null) cs = it.getStringExtra(Intent.EXTRA_TEXT);
                    if (cs != null) text = cs.toString();
                }
                if (text != null && text.length() > 0) {
                    runJs("window.__shareIn&&window.__shareIn(" + jsStr(text) + ")");
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    /* ---------- 角标 ---------- */
    private static final String BADGE_CH = "macang_badge";

    private void applyBadge(final int n) {
        runOnUiThread(new Runnable() {
            public void run() {
                try {
                    android.app.NotificationManager nm =
                            (android.app.NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                    if (n <= 0) {
                        nm.cancel(9001);
                        return;
                    }
                    if (Build.VERSION.SDK_INT >= 26) {
                        android.app.NotificationChannel ch = new android.app.NotificationChannel(
                                BADGE_CH, "未读数量", android.app.NotificationManager.IMPORTANCE_MIN);
                        ch.setShowBadge(true);
                        ch.setSound(null, null);
                        nm.createNotificationChannel(ch);
                    }
                    android.app.Notification.Builder b = Build.VERSION.SDK_INT >= 26
                            ? new android.app.Notification.Builder(MainActivity.this, BADGE_CH)
                            : new android.app.Notification.Builder(MainActivity.this);
                    b.setSmallIcon(android.R.drawable.stat_notify_more)
                            .setContentTitle("码仓")
                            .setContentText(n + " 条未读通知")
                            .setNumber(n)
                            .setOngoing(true)
                            .setOnlyAlertOnce(true)
                            .setShowWhen(false);
                    nm.notify(9001, b.build());
                } catch (Throwable ignored) {
                }
            }
        });
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastBackAt < 2000) {
            super.onBackPressed();
        } else {
            lastBackAt = now;
            Toast.makeText(this, "再按一次返回退出码仓", Toast.LENGTH_SHORT).show();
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

    /* ---------- 深色模式：系统栏与 WebView 底色调成深色，避免白闪 ---------- */
    private void applyThemeBars(boolean dark) {
        curTheme = dark ? "dark" : "light";
        try {
            int bg = dark ? 0xFF0D1117 : 0xFFF6F8FA;
            int nav = dark ? 0xFF0D1117 : 0xFFFFFFFF;
            if (Build.VERSION.SDK_INT >= 21) {
                getWindow().setStatusBarColor(bg);
                getWindow().setNavigationBarColor(nav);
            }
            if (web != null) {
                web.setBackgroundColor(dark ? 0xFF0D1117 : 0xFFFFFFFF);
                int f = dark ? 0 : android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                web.setSystemUiVisibility(f);
            }
        } catch (Throwable ignored) {
        }
    }

    /* ---------- 崩溃日志：闪退后能导出给开发者定位 ---------- */
    private void installCrashHandler() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                try {
                    File f = new File(getFilesDir(), CRASH_FILE);
                    if (f.exists() && f.length() > 200 * 1024) f.delete();     // 只留最近一次
                    FileOutputStream fo = new FileOutputStream(f, true);
                    // v6.12.26：头一行补「版本 + code + 路由 + 页面 + 最近请求」，
                    // 以前只有时间/机型/系统版本，真机崩了不知道用户停在哪一页。
                    String ver = "";
                    int vcode = 0;
                    try {
                        android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                        ver = pi.versionName;
                        vcode = pi.versionCode;
                    } catch (Throwable ignored) {
                    }
                    String head = "==== " + new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
                            .format(new java.util.Date()) + " / 码仓 v" + ver + " (" + vcode + ")"
                            + " / " + Build.MODEL + " / Android " + Build.VERSION.RELEASE + " ====\n"
                            + "线程 " + t.getName() + " · " + com.macang.app.core.Trace.line() + "\n";
                    fo.write(head.getBytes("UTF-8"));
                    java.io.PrintWriter pw = new java.io.PrintWriter(new java.io.OutputStreamWriter(fo, "UTF-8"));
                    e.printStackTrace(pw);
                    pw.flush();
                    fo.close();
                } catch (Throwable ignored) {
                }
                if (prev != null) prev.uncaughtException(t, e);
            }
        });
    }

    private String readCrashLog() {
        try {
            File f = new File(getFilesDir(), CRASH_FILE);
            if (!f.exists()) return "";
            java.io.FileInputStream fi = new java.io.FileInputStream(f);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = fi.read(buf)) > 0) bo.write(buf, 0, n);
            fi.close();
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Throwable e) {
            return "";
        }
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

    /* ============ 文件保存 / 分享（供网页调用） ============ */
    public class Bridge {
        private OutputStream out;
        private Uri uri;
        private String shown = "";
        private File shareFile;
        private String shareMime = "application/octet-stream";

        /* v6.12.26：登录态打通。
           令牌本来就同源（H5 secGet('gh_token') 走 AndroidSecret，原生 Store.token() 走 core/Secret，
           同一 alias + 同一 SharedPreferences 文件），但「登录的是哪个账号」原生存在 macang-nat-user、
           网页存在 localStorage 的 macang-gh 里 —— 两边各记一份，于是原生已登录、进 H5 仍显示
           「还没有连接 GitHub 账号」。这里把账号名按需互通，令牌始终不经网页明文停留。 */
        @JavascriptInterface
        public String loginName() {
            try {
                return com.macang.app.core.Store.get(MainActivity.this).user();
            } catch (Throwable e) {
                return "";
            }
        }

        @JavascriptInterface
        public boolean saveLoginName(String name) {
            try {
                com.macang.app.core.Store.get(MainActivity.this)
                        .set(com.macang.app.core.Store.K_USER, name == null ? "" : name);
                return true;
            } catch (Throwable e) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean nativeLogged() {
            try {
                return com.macang.app.core.Store.get(MainActivity.this).logged();
            } catch (Throwable e) {
                return false;
            }
        }

        /* v6.12.25：把原生版本号给网页用。
           以前网页自己写死 APP_VER='5.40.11'，于是原生已是 6.x，网页还自报 5.40.11
           并据此弹「发现新版本」——同一个 App 里两个版本号，用户只会以为更新没生效。 */
        @JavascriptInterface
        public String versionName() {
            try {
                return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (Throwable e) {
                return "";
            }
        }

        /* v5.40：清 WebView 资源缓存（头像、附件图、字体、CSS）。
           网页侧 refreshNow 在清完 localStorage 后调这里，不下线登录态、不动 Cookie。
           clearCache(true) 必须在 UI 线程。 */
        @JavascriptInterface
        public void clearWebCache() {
            runOnUiThread(new Runnable() {
                public void run() {
                    try { if (web != null) web.clearCache(true); } catch (Exception e) {}
                }
            });
        }

        /* 原生 HTTP：给 GitHub 设备码登录和需要绕开浏览器跨域限制的接口用。
           @JavascriptInterface 跑在 JavaBridge 线程（不是 UI 线程），同步请求不会卡界面。
           返回：第一行是状态码，第二行起是响应正文。 */
        @JavascriptInterface
        public String httpRequest(String url, String method, String headersJson, String body) {
            java.net.HttpURLConnection c = null;
            try {
                if (url == null || url.length() == 0) return "0\n缺少地址";
                c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                c.setRequestMethod(method == null || method.length() == 0 ? "GET" : method.toUpperCase());
                c.setConnectTimeout(15000);
                c.setReadTimeout(25000);
                c.setInstanceFollowRedirects(true);
                c.setRequestProperty("User-Agent", "macang-app");
                if (headersJson != null && headersJson.length() > 2) {
                    org.json.JSONObject h = new org.json.JSONObject(headersJson);
                    java.util.Iterator<String> it = h.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        String v = h.optString(k, "");
                        if (k != null && k.length() > 0) c.setRequestProperty(k, v);
                    }
                }
                String m = c.getRequestMethod();
                if (body != null && body.length() > 0 && !"GET".equals(m) && !"HEAD".equals(m)) {
                    c.setDoOutput(true);
                    java.io.OutputStream os = c.getOutputStream();
                    os.write(body.getBytes("UTF-8"));
                    os.flush();
                    os.close();
                }
                int code = c.getResponseCode();
                /* 跨主机重定向要自己跟：HttpURLConnection 只跟同主机同协议的，
                   GitHub 的作业日志是先 302 到签名地址，不跟就只拿到空正文。 */
                int hops = 0;
                while ((code == 301 || code == 302 || code == 303 || code == 307 || code == 308) && hops < 4) {
                    String loc = c.getHeaderField("Location");
                    if (loc == null || loc.length() == 0) break;
                    java.net.URL base = c.getURL();
                    java.net.URL next = new java.net.URL(base, loc);
                    c.disconnect();
                    c = (java.net.HttpURLConnection) next.openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(25000);
                    c.setInstanceFollowRedirects(false);
                    c.setRequestProperty("User-Agent", "macang-app");
                    /* 签名地址不接受 Authorization，带上会 400 */
                    if (next.getHost() == null || !next.getHost().contains("github.com")) {
                        c.setRequestProperty("Accept", "*/*");
                    }
                    code = c.getResponseCode();
                    hops++;
                }
                java.io.InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                if (is != null) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
                    is.close();
                }
                return code + "\n" + bo.toString("UTF-8");
            } catch (Exception e) {
                return "0\n" + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : (": " + e.getMessage()));
            } finally {
                if (c != null) {
                    try { c.disconnect(); } catch (Exception ignore) {}
                }
            }
        }

        /* 异步版：请求跑在后台线程，完成后回调网页里的 window.__httpCb(reqId, "状态码\n正文")。
           设备码登录要轮询几十秒，用同步版会把界面卡住，所以走这个。 */
        @JavascriptInterface
        public void httpRequestAsync(final String reqId, final String url, final String method,
                                     final String headersJson, final String body) {
            // v6.12.0：桥接请求也走统一池（原来每个请求裸 new Thread，几十个请求就是几十个线程）
            com.macang.app.core.Http.pool().execute(new Runnable() {
                public void run() {
                    final String r = httpRequest(url, method, headersJson, body);
                    final WebView w = web;
                    if (w == null) return;
                    w.post(new Runnable() {
                        public void run() {
                            try {
                                String js = "window.__httpCb&&window.__httpCb("
                                        + org.json.JSONObject.quote(reqId) + ","
                                        + org.json.JSONObject.quote(r) + ")";
                                w.evaluateJavascript(js, null);
                            } catch (Exception ignore) {
                            }
                        }
                    });
                }
            });
        }

        @JavascriptInterface
        public void openUrl(String url) {
            try {
                if (url == null || url.length() == 0) return;
                try {
                    Intent in = new Intent(MainActivity.this, WebPageActivity.class);
                    in.putExtra("url", url);
                    in.putExtra("dark", "dark".equals(curTheme));
                    startActivity(in);
                    return;
                } catch (Exception ignore) {
                }
                Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception e) {
            }
        }

        /* 更新包直链下载：交给系统浏览器/下载管理器，下完点一下就装，不在应用内中转 */
        @JavascriptInterface
        public void download(String url) {
            if (url == null || url.length() == 0) return;
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return;
            } catch (Exception ignore) {
            }
            try {
                android.app.DownloadManager dm = (android.app.DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                android.app.DownloadManager.Request r =
                        new android.app.DownloadManager.Request(android.net.Uri.parse(url));
                r.setMimeType("application/vnd.android.package-archive");
                r.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                r.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS,
                        "码仓-update.apk");
                dm.enqueue(r);
            } catch (Exception e) {
            }
        }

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

        /** 准备写一个用于系统分享的临时文件 */
        @JavascriptInterface
        public boolean beginShare(String name, String mime) {
            try {
                String safe = (name == null || name.trim().length() == 0) ? "文件" : name.trim();
                safe = safe.replaceAll("[\\\\/:*?\"<>|]", "_");
                File dir = new File(getCacheDir(), "share");
                if (!dir.exists()) dir.mkdirs();
                File[] olds = dir.listFiles();
                if (olds != null) for (File f : olds) f.delete();
                shareFile = new File(dir, safe);
                ShareProvider.shareDir = dir;
                out = new BufferedOutputStream(new FileOutputStream(shareFile));
                shareMime = (mime == null || mime.length() == 0) ? "application/octet-stream" : mime;
                return true;
            } catch (Throwable e) {
                return false;
            }
        }

        /** 写完并弹出系统分享面板 */
        @JavascriptInterface
        public boolean finishShare(final String text) {
            try {
                if (out != null) { out.flush(); out.close(); out = null; }
            } catch (Throwable ignored) {
            }
            if (shareFile == null || !shareFile.exists() || shareFile.length() == 0) return false;
            final File f = shareFile;
            final String mime = shareMime;
            runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        Intent i = new Intent(Intent.ACTION_SEND);
                        i.setType(mime);
                        i.putExtra(Intent.EXTRA_STREAM, ShareProvider.uriFor(f.getName()));
                        if (text != null && text.length() > 0) i.putExtra(Intent.EXTRA_TEXT, text);
                        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(i, "分享到"));
                    } catch (Throwable e) {
                        Toast.makeText(MainActivity.this, "没有可用的分享应用，文件已保存在下载目录",
                                Toast.LENGTH_LONG).show();
                    }
                }
            });
            return true;
        }

        /** 应用内下载安装包：写进 cache/share，下完直接用 content:// 交给系统安装器，不再让用户去文件管理器找 */
        private File apkFile;
        private OutputStream apkOut;
        private String apkB64Err = "";

        @JavascriptInterface
        public boolean beginInstall(String name) {
            try {
                String safe = (name == null || name.trim().length() == 0) ? "码仓-update.apk" : name.trim();
                safe = safe.replaceAll("[\\\\/:*?\"<>|]", "_");
                if (!safe.toLowerCase().endsWith(".apk")) safe = safe + ".apk";
                File dir = new File(getCacheDir(), "share");
                if (!dir.exists()) dir.mkdirs();
                ShareProvider.shareDir = dir;
                apkFile = new File(dir, "dl-" + safe);
                if (apkFile.exists()) apkFile.delete();
                apkOut = new BufferedOutputStream(new FileOutputStream(apkFile));
                apkB64Err = "";
                return true;
            } catch (Throwable e) {
                apkB64Err = String.valueOf(e);
                return false;
            }
        }

        @JavascriptInterface
        public void writeInstallChunk(String b64) {
            try {
                if (apkOut != null && b64 != null) apkOut.write(Base64.decode(b64, Base64.DEFAULT));
            } catch (Throwable e) {
                apkB64Err = String.valueOf(e);
            }
        }

        /** 收尾并调起安装器；返回空串表示成功起意，否则返回失败原因 */
        @JavascriptInterface
        public String finishInstall() {
            try {
                if (apkOut != null) { apkOut.flush(); apkOut.close(); apkOut = null; }
            } catch (Throwable e) {
                apkB64Err = String.valueOf(e);
            }
            if (apkB64Err.length() > 0) return "写入失败：" + apkB64Err;
            if (apkFile == null || !apkFile.exists() || apkFile.length() == 0) return "安装包为空";
            final File f = apkFile;
            runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        Intent i = new Intent(Intent.ACTION_VIEW);
                        i.setDataAndType(ShareProvider.uriFor(f.getName()),
                                "application/vnd.android.package-archive");
                        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                    } catch (Throwable e) {
                        Toast.makeText(MainActivity.this,
                                "已下载到应用缓存，但没有可用的安装器：" + e, Toast.LENGTH_LONG).show();
                    }
                }
            });
            return "";
        }

        /** 异步版：在后台线程请求，完成后回调 JS，避免阻塞页面（翻译多段并发才快） */
        @JavascriptInterface
        public void httpReqAsync(final String id, final String url, final String method,
                                 final String headersJson, final String body) {
            HTTP_POOL.execute(new Runnable() {
                public void run() {
                    final String res = httpReq(url, method, headersJson, body);
                    final String js = "window.__macangHttp&&window.__macangHttp("
                            + org.json.JSONObject.quote(id == null ? "" : id) + ","
                            + org.json.JSONObject.quote(res == null ? "" : res) + ")";
                    runOnUiThread(new Runnable() {
                        public void run() {
                            try {
                                if (web != null) web.evaluateJavascript(js, null);
                            } catch (Throwable ignored) {
                            }
                        }
                    });
                }
            });
        }

        /** 给网页用的轻量代理：绕过跨域限制去取第三方接口（翻译等） */
        @JavascriptInterface
        public String httpReq(String url, String method, String headersJson, String body) {
            HttpURLConnection c = null;
            try {
                if (url == null || url.length() == 0) return "{\"code\":0,\"body\":\"\"}";
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(25000);
                c.setInstanceFollowRedirects(true);
                String m = (method == null || method.length() == 0) ? "GET" : method.toUpperCase(Locale.US);
                c.setRequestMethod(m);
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36");
                c.setRequestProperty("Accept", "*/*");
                if (headersJson != null && headersJson.length() > 2) {
                    try {
                        org.json.JSONObject h = new org.json.JSONObject(headersJson);
                        java.util.Iterator<String> it = h.keys();
                        while (it.hasNext()) {
                            String k = it.next();
                            c.setRequestProperty(k, String.valueOf(h.opt(k)));
                        }
                    } catch (Throwable ignored) {
                    }
                }
                if (body != null && body.length() > 0 && !"GET".equals(m)) {
                    byte[] bs = body.getBytes("UTF-8");
                    c.setDoOutput(true);
                    c.setFixedLengthStreamingMode(bs.length);
                    OutputStream o = c.getOutputStream();
                    o.write(bs);
                    o.flush();
                    o.close();
                }
                int code = c.getResponseCode();
                InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
                String text = "";
                if (in != null) {
                    BufferedInputStream bis = new BufferedInputStream(in);
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n, total = 0;
                    while ((n = bis.read(buf)) > 0) {
                        total += n;
                        if (total > 2 * 1024 * 1024) break;
                        bo.write(buf, 0, n);
                    }
                    bis.close();
                    text = bo.toString("UTF-8");
                }
                org.json.JSONObject out = new org.json.JSONObject();
                out.put("code", code);
                out.put("body", text);
                return out.toString();
            } catch (Throwable e) {
                try {
                    org.json.JSONObject out = new org.json.JSONObject();
                    out.put("code", 0);
                    out.put("body", "");
                    out.put("err", String.valueOf(e.getMessage()));
                    return out.toString();
                } catch (Throwable ignored) {
                    return "{\"code\":0,\"body\":\"\"}";
                }
            } finally {
                if (c != null) {
                    try { c.disconnect(); } catch (Throwable ignored) {}
                }
            }
        }

        /** 交给系统下载器下载（通知栏可见、支持断点续传，比 App 自己拉快很多） */
        @JavascriptInterface
        public boolean downloadUrl(String url, String name) {
            try {
                if (url == null || url.length() == 0) return false;
                String safe = (name == null || name.trim().length() == 0) ? "文件" : name.trim();
                safe = safe.replaceAll("[\\\\/:*?\"<>|]", "_");
                DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
                if (dm == null) return false;
                DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
                req.setTitle(safe);
                req.setDescription("码仓正在下载");
                req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                req.setMimeType("application/octet-stream");
                try {
                    req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "码仓/" + safe);
                } catch (Throwable e) {
                    req.setDestinationInExternalFilesDir(MainActivity.this, Environment.DIRECTORY_DOWNLOADS, safe);
                }
                dm.enqueue(req);
                return true;
            } catch (Throwable e) {
                return false;
            }
        }

        /** 设置桌面角标 / 未读数（0 表示清除） */
        @JavascriptInterface
        public void setBadge(final int n) {
            applyBadge(n);
        }

        /** 分享一段纯文本（链接），弹系统分享面板 */
        @JavascriptInterface
        public void shareText(final String text) {
            final String t = text == null ? "" : text;
            runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        Intent i = new Intent(Intent.ACTION_SEND);
                        i.setType("text/plain");
                        i.putExtra(Intent.EXTRA_TEXT, t);
                        startActivity(Intent.createChooser(i, "分享到"));
                    } catch (Throwable e) {
                        Toast.makeText(MainActivity.this, "没有可用的分享应用", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }

        @JavascriptInterface
        public void logJs(String msg) {
            try {
                File f = new File(getFilesDir(), CRASH_FILE);
                if (f.exists() && f.length() > 200 * 1024) f.delete();
                FileOutputStream fo = new FileOutputStream(f, true);
                String head = "---- " + new java.text.SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA)
                        .format(new java.util.Date()) + " JS ----\n";
                fo.write(head.getBytes("UTF-8"));
                fo.write((String.valueOf(msg) + "\n").getBytes("UTF-8"));
                fo.close();
            } catch (Throwable ignored) {
            }
        }

        @JavascriptInterface
        public void setBars(String theme) {
            applyThemeBars("dark".equals(theme));
        }

        @JavascriptInterface
        public String crashLog() {
            return readCrashLog();
        }

        @JavascriptInterface
        public void abortShare() {
            try {
                if (out != null) { out.close(); out = null; }
            } catch (Throwable ignored) {
            }
            try {
                if (shareFile != null) shareFile.delete();
            } catch (Throwable ignored) {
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

    /* ============ 大文件上传（GitHub 发布附件，绕过浏览器跨域限制） ============ */
    public class Uploader {
        private HttpURLConnection conn;
        private OutputStream out;
        private String lastError = "";
        private long written = 0;

        @JavascriptInterface
        public boolean start(String url, String token, String mime, String total) {
            try {
                closeQuietly();
                long len = Long.parseLong(total);
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setConnectTimeout(20000);
                c.setReadTimeout(180000);
                c.setFixedLengthStreamingMode(len);
                c.setRequestProperty("Authorization", "token " + token);
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("Content-Type", (mime == null || mime.length() == 0)
                        ? "application/octet-stream" : mime);
                c.setRequestProperty("User-Agent", "MacangApp");
                conn = c;
                out = new BufferedOutputStream(c.getOutputStream(), 256 * 1024);
                written = 0;
                lastError = "";
                return true;
            } catch (Throwable e) {
                lastError = String.valueOf(e);
                return false;
            }
        }

        @JavascriptInterface
        public boolean chunk(String b64) {
            try {
                if (out == null || b64 == null) return false;
                byte[] b = Base64.decode(b64, Base64.DEFAULT);
                out.write(b);
                written += b.length;
                return true;
            } catch (Throwable e) {
                lastError = String.valueOf(e);
                return false;
            }
        }

        @JavascriptInterface
        public String finish() {
            String body = "";
            int code = 0;
            try {
                if (out != null) { out.flush(); out.close(); out = null; }
                if (conn != null) {
                    code = conn.getResponseCode();
                    InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                    if (is != null) {
                        ByteArrayOutputStream bo = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
                        is.close();
                        body = bo.toString("UTF-8");
                    }
                }
            } catch (Throwable e) {
                lastError = String.valueOf(e);
            } finally {
                closeQuietly();
            }
            return "{\"status\":" + code + ",\"len\":" + written
                    + ",\"err\":" + quote(lastError) + ",\"body\":" + quote(body) + "}";
        }

        @JavascriptInterface
        public void abort() {
            cancel();
        }

        @JavascriptInterface
        public void cancel() {
            closeQuietly();
            try { if (conn != null) conn.disconnect(); } catch (Throwable ignored) {}
        }

        private void closeQuietly() {
            try { if (out != null) { out.flush(); out.close(); } } catch (Throwable ignored) {}
            out = null;
        }

        private String quote(String s) {
            if (s == null) return "\"\"";
            StringBuilder sb = new StringBuilder("\"");
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch == '"' || ch == '\\') sb.append('\\').append(ch);
                else if (ch == '\n') sb.append("\\n");
                else if (ch == '\r') sb.append("\\r");
                else if (ch == '\t') sb.append("\\t");
                else if (ch < 32) sb.append(' ');
                else sb.append(ch);
            }
            return sb.append('"').toString();
        }
    }

    /* ============ 令牌加密存储（Android Keystore + AES/GCM） ============ */
    public class SecretStore {
        private static final String KS = "AndroidKeyStore";
        private static final String ALIAS = "macang_secret_v1";
        private static final String PREF = "macang_secrets";

        private SecretKey key() {
            try {
                KeyStore ks = KeyStore.getInstance(KS);
                ks.load(null);
                if (ks.containsAlias(ALIAS)) return (SecretKey) ks.getKey(ALIAS, null);
                KeyGenerator kg = KeyGenerator.getInstance("AES", KS);
                android.security.keystore.KeyGenParameterSpec spec =
                        new android.security.keystore.KeyGenParameterSpec.Builder(ALIAS,
                                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT
                                        | android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                                .setKeySize(256)
                                .build();
                kg.init(spec);
                return kg.generateKey();
            } catch (Throwable e) {
                return null;
            }
        }

        @JavascriptInterface
        public String get(String k) {
            try {
                SharedPreferences sp = getSharedPreferences(PREF, MODE_PRIVATE);
                String blob = sp.getString(k, "");
                if (blob == null || blob.length() == 0) return "";
                byte[] all = Base64.decode(blob, Base64.NO_WRAP);
                byte[] iv = new byte[12];
                System.arraycopy(all, 0, iv, 0, 12);
                Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
                byte[] plain = c.doFinal(all, 12, all.length - 12);
                return new String(plain, "UTF-8");
            } catch (Throwable e) {
                return "";
            }
        }

        @JavascriptInterface
        public boolean put(String k, String v) {
            try {
                SharedPreferences sp = getSharedPreferences(PREF, MODE_PRIVATE);
                if (v == null || v.length() == 0) {
                    sp.edit().remove(k).apply();
                    return true;
                }
                Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                c.init(Cipher.ENCRYPT_MODE, key());
                byte[] iv = c.getIV();
                byte[] enc = c.doFinal(v.getBytes("UTF-8"));
                byte[] out = new byte[iv.length + enc.length];
                System.arraycopy(iv, 0, out, 0, iv.length);
                System.arraycopy(enc, 0, out, iv.length, enc.length);
                sp.edit().putString(k, Base64.encodeToString(out, Base64.NO_WRAP)).apply();
                return true;
            } catch (Throwable e) {
                return false;
            }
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

        static String mimeOf(String name) {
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
