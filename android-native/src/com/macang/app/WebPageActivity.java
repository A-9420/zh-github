package com.macang.app;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** 应用内网页：原生标题栏 + 网页内容，用于打开 GitHub 设置页等外链。
 *  v5.33 起在页面加载完成后注入本地词库翻译引擎，把网页内容也中文化。 */
public class WebPageActivity extends Activity {

    private WebView web;
    private TextView title;
    private ProgressBar bar;
    private TextView zhBtn;
    private boolean zhOn = true;
    private SharedPreferences sp;
    private String dictJs;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        final String url = getIntent() == null ? null : getIntent().getStringExtra("url");
        if (url == null || url.length() == 0) { finish(); return; }

        final boolean dark = getIntent() != null && "dark".equals(getIntent().getStringExtra("dark"));
        final int bgColor = dark ? 0xFF0D1117 : 0xFFFFFFFF;
        final int fgColor = dark ? 0xFFE6EDF3 : 0xFF111827;
        final int lineColor = dark ? 0xFF30363D : 0xFFE5E7EB;
        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(bgColor);
            getWindow().setNavigationBarColor(bgColor);
            getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bgColor);
        root.setFitsSystemWindows(true);

        /* ---------- 原生标题栏 ---------- */
        final LinearLayout barRow = new LinearLayout(this);
        barRow.setOrientation(LinearLayout.HORIZONTAL);
        barRow.setGravity(Gravity.CENTER_VERTICAL);
        barRow.setPadding(dp(4), 0, dp(4), 0);
        barRow.setBackgroundColor(bgColor);
        int h = dp(54);
        root.addView(barRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h));

        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        back.setGravity(Gravity.CENTER);
        back.setTextColor(fgColor);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (web != null && web.canGoBack()) web.goBack();
                else finish();
            }
        });
        barRow.addView(back, new LinearLayout.LayoutParams(dp(44), h));

        title = new TextView(this);
        title.setText("GitHub");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(fgColor);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, h, 1f);
        tLp.setMargins(dp(2), 0, dp(6), 0);
        barRow.addView(title, tLp);

        TextView close = new TextView(this);
        close.setText("关闭");
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        close.setGravity(Gravity.CENTER);
        close.setTextColor(0xFF1F6F3F);
        close.setPadding(dp(10), dp(6), dp(10), dp(6));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        barRow.addView(close, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, h));

        /* ---------- 中文化开关：默认开，一点切原文 ---------- */
        sp = getSharedPreferences("macang", MODE_PRIVATE);
        zhOn = sp.getBoolean("web_zh", true);
        zhBtn = new TextView(this);
        zhBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        zhBtn.setGravity(Gravity.CENTER);
        zhBtn.setPadding(dp(8), dp(6), dp(8), dp(6));
        zhBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                zhOn = !zhOn;
                try { sp.edit().putBoolean("web_zh", zhOn).apply(); } catch (Exception ignore) {}
                syncZhBtn();
                if (web != null) {
                    web.evaluateJavascript("try{localStorage.setItem('macang-web-zh','"
                        + (zhOn ? "1" : "0") + "')}catch(e){}", null);
                    web.evaluateJavascript("window.__mcTrSet&&window.__mcTrSet(" + (zhOn ? "true" : "false") + ")",
                        new android.webkit.ValueCallback<String>() {
                            @Override public void onReceiveValue(String s) { }
                        });
                    if (zhOn) injectZh();
                }
            }
        });
        syncZhBtn();
        barRow.addView(zhBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, h));

        View divider = new View(this);
        divider.setBackgroundColor(lineColor);
        root.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        /* ---------- 进度条 ---------- */
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgressTintList(ColorStateList.valueOf(0xFF1F6F3F));
        bar.setVisibility(View.GONE);
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

        /* ---------- 网页 ---------- */
        web = new WebView(this);
        web.setBackgroundColor(bgColor);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return false;
            }
            @Override
            public void onPageFinished(WebView v, String url) {
                injectZh();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onReceivedTitle(WebView v, String t) {
                if (t != null && t.length() > 0) title.setText(t);
            }
            @Override
            public void onProgressChanged(WebView v, int p) {
                if (bar == null) return;
                bar.setVisibility(p >= 100 ? View.GONE : View.VISIBLE);
                bar.setProgress(p);
            }
        });

        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        web.loadUrl(url);
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private void syncZhBtn() {
        if (zhBtn == null) return;
        zhBtn.setText(zhOn ? "中" : "原");
        zhBtn.setTextColor(zhOn ? 0xFF1F6F3F : 0xFF8B949E);
        zhBtn.setTypeface(Typeface.DEFAULT_BOLD);
    }

    /** 读 assets 里的脚本；读不到就静默跳过，绝不让页面白屏 */
    private String readAsset(String name) {
        InputStream in = null;
        try {
            in = getAssets().open(name);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return "";
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignore) {}
        }
    }

    /** 注入本地词库 + 网页翻译引擎：离线可用，不发任何请求 */
    private void injectZh() {
        final WebView w = web;
        if (w == null || Build.VERSION.SDK_INT < 19) return;
        try {
            if (dictJs == null) dictJs = readAsset("trdict.js");
            final String engine = readAsset("trpage.js");
            if (dictJs.length() == 0 || engine.length() == 0) return;
            w.evaluateJavascript("try{localStorage.setItem('macang-web-zh','"
                + (zhOn ? "1" : "0") + "')}catch(e){}", null);
            w.evaluateJavascript(dictJs, null);
            w.evaluateJavascript(engine, null);
            w.evaluateJavascript("window.__mcTrSet&&window.__mcTrSet(" + (zhOn ? "true" : "false") + ")", null);
        } catch (Exception ignore) {}
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) { web.goBack(); return; }
        super.onBackPressed();
    }
}
