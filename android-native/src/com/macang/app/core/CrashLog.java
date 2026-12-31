package com.macang.app.core;

import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 崩溃日志：全 App 唯一的写入器与读取器。
 *
 * v6.12.27（D9/T25）：以前有两套 —— 网页壳用 MainActivity#installCrashHandler 写 crash.log（带
 * 版本 / code / 路由 / 页面 / 最近请求），原生壳用 CrashGuard 写 native-crash.log（只有时间与线程）。
 * 直接以 NativeActivity 冷启动时只有 CrashGuard 装上了，崩溃写进 native-crash.log，而设置页
 * 只读 crash.log，于是"崩了也确实退出了"却显示"还没有崩溃记录"。
 *
 * 现在统一：一处安装（谁先装谁生效，重复安装被忽略）、一个文件 crash.log、一份六要素头
 * （时间 / 版本+code / 机型 / Android / 线程 / 路由·页面·最近请求），旧的 native-crash.log
 * 在安装时并入 crash.log 后删除，读取时也兜底把残留旧文件一起读出来。
 *
 * 只存字符串，不含令牌与响应正文。
 */
public final class CrashLog {

    public static final String FILE = "crash.log";
    /** v6.12.26 及更早由原生壳写的旧文件，安装时并入 FILE 后删除。 */
    public static final String LEGACY = "native-crash.log";

    private static volatile boolean installed = false;
    private static final int MAX_BYTES = 200 * 1024;

    private CrashLog() { }

    public static void install(final Context c) {
        if (installed || c == null) return;
        synchronized (CrashLog.class) {
            if (installed) return;
            installed = true;
            final Context app = c.getApplicationContext() == null ? c : c.getApplicationContext();
            migrateLegacy(app);
            final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override
                public void uncaughtException(Thread t, Throwable e) {
                    try {
                        write(app, t, e);
                    } catch (Throwable ignored) {
                    }
                    if (prev != null) prev.uncaughtException(t, e);
                }
            });
        }
    }

    /** 把旧文件内容并进 crash.log，避免升级后历史崩溃现场丢掉。 */
    private static void migrateLegacy(Context c) {
        try {
            File old = new File(c.getFilesDir(), LEGACY);
            if (!old.exists() || old.length() == 0) return;
            String txt = readFile(old);
            append(c, "==== 旧记录（native-crash.log 并入）====\n" + txt + "\n");
            old.delete();
        } catch (Throwable ignored) {
        }
    }

    private static void write(Context c, Thread t, Throwable e) {
        StringBuilder head = new StringBuilder();
        head.append("==== ")
                .append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date()))
                .append(" / 码仓 v").append(verName(c)).append(" (").append(verCode(c)).append(")")
                .append(" / ").append(Build.MODEL).append(" / Android ").append(Build.VERSION.RELEASE)
                .append(" ====\n");
        head.append("线程 ").append(t == null ? "?" : t.getName()).append(" · ").append(Trace.line()).append("\n");
        append(c, head.toString());
        // 堆栈单独一段写，保证 PrintWriter 关闭即落盘
        try {
            File f = new File(c.getFilesDir(), FILE);
            checkSize(f);
            FileOutputStream fo = new FileOutputStream(f, true);
            PrintWriter pw = new PrintWriter(new OutputStreamWriter(fo, "UTF-8"));
            e.printStackTrace(pw);
            pw.flush();
            pw.close();
        } catch (Throwable ignored) {
        }
    }

    private static void append(Context c, String text) {
        try {
            File f = new File(c.getFilesDir(), FILE);
            checkSize(f);
            FileOutputStream fo = new FileOutputStream(f, true);
            fo.write(text.getBytes("UTF-8"));
            fo.close();
        } catch (Throwable ignored) {
        }
    }

    private static void checkSize(File f) {
        try {
            if (f.exists() && f.length() > MAX_BYTES) f.delete();
        } catch (Throwable ignored) {
        }
    }

    /** 网页壳 JS 日志也走同一个文件，便于一次导出。 */
    public static void js(Context c, String msg) {
        try {
            append(c, "---- " + new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(new Date())
                    + " JS ----\n" + String.valueOf(msg) + "\n");
        } catch (Throwable ignored) {
        }
    }

    public static long size(Context c) {
        long n = 0;
        try {
            File f = new File(c.getFilesDir(), FILE);
            if (f.exists()) n += f.length();
        } catch (Throwable ignored) {
        }
        try {
            File f = new File(c.getFilesDir(), LEGACY);
            if (f.exists()) n += f.length();
        } catch (Throwable ignored) {
        }
        return n;
    }

    /** 读全文：crash.log 为主，残留的 native-crash.log 追加在后。 */
    public static String read(Context c) {
        String main = readFile(new File(c.getFilesDir(), FILE));
        String legacy = readFile(new File(c.getFilesDir(), LEGACY));
        if (legacy.length() > 0) {
            StringBuilder b = new StringBuilder(main);
            if (b.length() > 0) b.append("\n");
            b.append("==== 旧记录（native-crash.log）====\n").append(legacy);
            return b.toString();
        }
        return main;
    }

    public static void clear(Context c) {
        try { new File(c.getFilesDir(), FILE).delete(); } catch (Throwable ignored) { }
        try { new File(c.getFilesDir(), LEGACY).delete(); } catch (Throwable ignored) { }
    }

    private static String readFile(File f) {
        if (f == null) return "";
        try {
            if (!f.exists()) return "";
            FileInputStream in = new FileInputStream(f);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            in.close();
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Throwable e) {
            return "";
        }
    }

    public static String verName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "";
        }
    }

    public static int verCode(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (Throwable e) {
            return 0;
        }
    }
}
