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
    /** v6.12.30：布尔开关（调试区解锁、一次性标记）统一走这里，别再借 set(String) 塞 "1" */
    public void setBool(String k, boolean v) { sp.edit().putBoolean(k, v).apply(); }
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

    /** v6.12.3：按模块分组的缓存（组名 → {条数, 字节}），缓存管理页用 */
    public java.util.Map<String, long[]> cacheGroups() {
        java.util.LinkedHashMap<String, long[]> out = new java.util.LinkedHashMap<String, long[]>();
        for (java.util.Map.Entry<String, ?> e : sp.getAll().entrySet()) {
            String k = e.getKey();
            if (!k.startsWith("mc-cache:")) continue;
            String g = groupOf(k.substring("mc-cache:".length()));
            long[] v = out.get(g);
            if (v == null) { v = new long[]{0, 0}; out.put(g, v); }
            v[0]++;
            Object val = e.getValue();
            if (val instanceof String) v[1] += ((String) val).length();
        }
        return out;
    }

    /**
     * v6.12.14：缓存分组的「详情版」——条数 / 字节 / 最后写入时刻（毫秒）。
     * cacheGroups() 只给条数与字节，看不出「这块是刚写的旧快照」还是「一个月没动过的死数据」，
     * 清理时只能瞎猜。这里把 at 键一起读出来，给缓存页显示「最后写入」与体积占比。
     */
    public java.util.Map<String, long[]> cacheGroupsDetail() {
        java.util.LinkedHashMap<String, long[]> out = new java.util.LinkedHashMap<String, long[]>();
        for (java.util.Map.Entry<String, ?> e : sp.getAll().entrySet()) {
            String k = e.getKey();
            if (!k.startsWith("mc-cache:")) continue;
            String key = k.substring("mc-cache:".length());
            String g = groupOf(key);
            long[] v = out.get(g);
            if (v == null) { v = new long[]{0, 0, 0}; out.put(g, v); }
            v[0]++;
            Object val = e.getValue();
            if (val instanceof String) v[1] += ((String) val).length();
            long at = sp.getLong("mc-cache-at:" + key, 0L);
            if (at > v[2]) v[2] = at;
        }
        return out;
    }

    /** 带缓存的 key 前缀 → 人话模块名（前缀来自 GhApi 各接口的 cacheKey） */
    public static String groupOf(String key) {
        if (key.startsWith("myrepos")) return "我的仓库";
        if (key.startsWith("urepos")) return "用户仓库";
        if (key.startsWith("orgrepos")) return "组织仓库";
        if (key.startsWith("collab")) return "协作仓库";
        if (key.startsWith("repo:")) return "仓库详情";
        if (key.startsWith("rel:")) return "发布列表";
        if (key.startsWith("trend")) return "热门";
        if (key.startsWith("stars")) return "星标";
        if (key.startsWith("user:")) return "用户资料";
        if (key.startsWith("cmts")) return "提交列表";
        if (key.startsWith("pulls")) return "合并请求";
        if (key.startsWith("pfiles")) return "合并改动";
        if (key.startsWith("issue:")) return "问题详情";
        if (key.startsWith("icmt")) return "问题评论";
        if (key.startsWith("commit:")) return "提交详情";
        if (key.startsWith("uev")) return "用户动态";
        if (key.startsWith("orgs")) return "组织";
        if (key.startsWith("me")) return "我的资料";
        if (key.startsWith("collab")) return "协作仓库";
        if (key.startsWith("gists")) return "代码片段";
        if (key.startsWith("csearch")) return "代码搜索";
        if (key.startsWith("cols")) return "协作者";
        return "其它";
    }

    /** 只清某一模块的缓存（键与 at 一起清，避免时间戳孤儿） */
    public void clearCacheGroup(String group) {
        SharedPreferences.Editor e = sp.edit();
        for (String k : sp.getAll().keySet()) {
            if (!k.startsWith("mc-cache:")) continue;
            String key = k.substring("mc-cache:".length());
            if (!groupOf(key).equals(group)) continue;
            e.remove(k);
            e.remove("mc-cache-at:" + key);
        }
        e.apply();
    }

    public void clearCache() {
        SharedPreferences.Editor e = sp.edit();
        for (String k : sp.getAll().keySet()) {
            if (k.startsWith("mc-cache:") || k.startsWith("mc-cache-at:")) e.remove(k);
        }
        e.apply();
    }
}
