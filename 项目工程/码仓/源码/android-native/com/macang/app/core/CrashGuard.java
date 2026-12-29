package com.macang.app.core;

import android.content.Context;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 崩溃兜底：未捕获异常落盘到 files/crash.log（带时间、线程、堆栈）。
 * 原生壳不允许"静默闪退"——没有日志就没法定位，等于把缺陷留给用户。
 */
public final class CrashGuard {

    public static final String FILE = "native-crash.log";
    private static volatile boolean installed = false;

    public static void install(final Context c) {
        if (installed) return;
        installed = true;
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                try {
                    write(c, t, e);
                } catch (Throwable ignored) {
                }
                if (prev != null) prev.uncaughtException(t, e);
            }
        });
    }

    private static void write(Context c, Thread t, Throwable e) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        pw.println("==== " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + " ====");
        pw.println("thread=" + (t == null ? "?" : t.getName()) + " ver=" + ver(c));
        e.printStackTrace(pw);
        pw.flush();
        File f = new File(c.getFilesDir(), FILE);
        // 保留最近一次 + 上一次，超过 256KB 截断重写
        try {
            if (f.exists() && f.length() > 256 * 1024) f.delete();
        } catch (Throwable ignored) {
        }
        FileWriter fw = null;
        try {
            fw = new FileWriter(f, true);
            fw.write(sw.toString());
        } catch (Throwable ignored) {
        } finally {
            try { if (fw != null) fw.close(); } catch (Throwable ignored) { }
        }
    }

    public static String ver(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "";
        }
    }

    public static String read(Context c) {
        try {
            File f = new File(c.getFilesDir(), FILE);
            if (!f.exists()) return "";
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            in.close();
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Throwable e) {
            return "";
        }
    }

    public static void clear(Context c) {
        try { new File(c.getFilesDir(), FILE).delete(); } catch (Throwable ignored) { }
    }
}
