package com.macang.app.core;

import android.content.Context;

/**
 * 兼容壳：崩溃日志已统一到 {@link CrashLog}（单写入器、单文件 crash.log、六要素头）。
 * 保留本类是为了不改动 NativeActivity 等既有调用点；FILE 仍然指向旧文件名。
 */
public final class CrashGuard {

    public static final String FILE = CrashLog.LEGACY;

    private CrashGuard() { }

    public static void install(Context c) {
        CrashLog.install(c);
    }

    public static String ver(Context c) {
        return CrashLog.verName(c);
    }

    /** 统一读取：crash.log + 残留 native-crash.log。 */
    public static String read(Context c) {
        return CrashLog.read(c);
    }

    public static void clear(Context c) {
        CrashLog.clear(c);
    }
}
