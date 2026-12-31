package com.macang.app.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 存储层（原生）：小标量走 SharedPreferences，键名与 storage-schema.json 对齐。
 * 账号隔离：IDENTITY 族只搬引用不搬明文；切号时按 AcctScope 整族搬运。
 */
public final class Store {

    public static final String PREF = Theme.PREF;

    private static Store inst;
    private final SharedPreferences sp;

    private Store(Context c) {
        sp = c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static synchronized Store get(Context c) {
        if (inst == null) inst = new Store(c);
        return inst;
    }

    public String s(String k, String def) { return sp.getString(k, def); }
    public void set(String k, String v) { sp.edit().putString(k, v).apply(); }
    public boolean b(String k, boolean def) { return sp.getBoolean(k, def); }
    public void setB(String k, boolean v) { sp.edit().putBoolean(k, v).apply(); }
    public int i(String k, int def) { return sp.getInt(k, def); }
    public void setI(String k, int v) { sp.edit().putInt(k, v).apply(); }
    public long l(String k, long def) { return sp.getLong(k, def); }
    public void setL(String k, long v) { sp.edit().putLong(k, v).apply(); }
    public void del(String k) { sp.edit().remove(k).apply(); }

    /* ================= 登录态 ================= */

    /** 令牌键与 H5 AndroidSecret 侧一致（明文只进 Keystore 封装，不入这里） */
    public static final String K_TOKEN = "macang-nat-token";
    public static final String K_USER = "macang-nat-user";
    public static final String K_AVATAR = "macang-nat-avatar";
    public static final String K_REPO_LAST = "macang-lastrepo";
    public static final String K_SORT = "macang-nat-sort";
    public static final String K_SEEN_VER = "macang-nat-seenver";

    public String token() { return Secret.get("gh_token"); }
    public boolean logged() { return token() != null && token().length() > 0; }
    public String user() { return s(K_USER, ""); }
    public String avatar() { return s(K_AVATAR, ""); }
    public String sort() { return s(K_SORT, "updated"); }

    public void logout() {
        Secret.put("gh_token", "");
        set(K_USER, ""); set(K_AVATAR, "");
    }

    /* ================= 缓存（列表 JSON 快照，秒开用） ================= */

    public String cache(String key) { return s("mc-cache:" + key, ""); }
    public void putCache(String key, String json, long at) {
        sp.edit().putString("mc-cache:" + key, json).putLong("mc-cache-at:" + key, at).apply();
    }
    public long cacheAt(String key) { return sp.getLong("mc-cache-at:" + key, 0L); }
    /** v6.12.1：缓存快照统计（条数 + 体积），设置页「运行状态」直接读 */
    public String cacheStat() {
        int n = 0;
        long bytes = 0;
        for (java.util.Map.Entry<String, ?> e : sp.getAll().entrySet()) {
            String k = e.getKey();
            if (!k.startsWith("mc-cache:")) continue;
            n++;
            Object v = e.getValue();
            if (v instanceof String) bytes += ((String) v).length();
        }
        java.util.Locale L = java.util.Locale.US;
        return n + " 条 · " + (bytes >= 1024 ? String.format(L, "%.1f KB", bytes / 1024.0)
                : bytes + " B");
    }

    public void clearCache() {
        SharedPreferences.Editor e = sp.edit();
        for (String k : sp.getAll().keySet()) {
            if (k.startsWith("mc-cache:") || k.startsWith("mc-cache-at:")) e.remove(k);
        }
        e.apply();
    }
}
