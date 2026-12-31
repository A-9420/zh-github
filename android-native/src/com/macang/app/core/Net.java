package com.macang.app.core;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;

/**
 * 网络状态（v6.12.2）。
 *
 * 定位到的缺陷：原生页失败时只会显示「取 xx 失败：网络不通」，用户不知道是断网还是接口问题，
 * 也没有统一的「再试一次」；断网时每个页面各自起请求、各自失败、各自红字。
 * 这里给出唯一判定 + 唯一入口：isOnline() 供宿主画顶部横幅，页面错误行点一下即 rebuild 重试。
 */
public final class Net {

    private static Boolean last = null;

    public static boolean isOnline(Context c) {
        boolean on = probe(c);
        last = on;
        return on;
    }

    public static Boolean lastKnown() { return last; }

    private static boolean probe(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getApplicationContext()
                    .getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;                 // 取不到系统服务时不误报断网
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable e) {
            return true;
        }
    }

    /** 断网时的统一提示（横幅文字，不出现技术词） */
    public static String offlineText() {
        return "网络没连上 · 点这里重试";
    }
}
