package com.macang.app.core;

import android.content.Context;

/** 应用级上下文持有（原生层各处取 Store/Theme/Secret 用） */
public final class AppCtx {
    private static Context app;

    public static void set(Context c) {
        if (c != null) app = c.getApplicationContext();
    }

    public static Context get() {
        return app;
    }

    public static boolean ready() {
        return app != null;
    }
}
