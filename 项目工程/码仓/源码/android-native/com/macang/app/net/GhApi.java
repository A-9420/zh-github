package com.macang.app.net;

import com.macang.app.core.Http;
import com.macang.app.core.Json;
import com.macang.app.core.Store;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** GitHub REST 封装（原生）。字段映射与 api-routes.json 契约一致。 */
public final class GhApi {

    public static final String API = "https://api.github.com";

    public interface ListCb {
        void ok(List<Map<String, Object>> items, boolean fromCache);
        void fail(int code, String msg);
    }

    public interface ObjCb {
        void ok(Map<String, Object> item, boolean fromCache);
        void fail(int code, String msg);
    }

    private static String tok() { return Store.get(com.macang.app.core.AppCtx.get()).token(); }

    private static String q(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    /** 商店/我的仓库：/user/repos，按 sort 排序，per_page 最大 100 */
    public static void myRepos(String sort, int page, final ListCb cb) {
        String url = API + "/user/repos?per_page=100&page=" + page + "&sort=" + q(sort) + "&affiliation=owner,collaborator,organization_member";
        getList(url, "myrepos:" + sort + ":" + page, 60000, cb);
    }

    public static void userRepos(String user, String sort, int page, final ListCb cb) {
        String url = API + "/users/" + q(user) + "/repos?per_page=100&page=" + page + "&sort=" + q(sort);
        getList(url, "urepos:" + user + ":" + sort + ":" + page, 60000, cb);
    }

    public static void repo(String full, final ObjCb cb) {
        getObj(API + "/repos/" + full, "repo:" + full, cb);
    }

    public static void releases(String full, final ListCb cb) {
        getList(API + "/repos/" + full + "/releases?per_page=30", "rel:" + full, 60000, cb);
    }

    public static void me(final ObjCb cb) {
        getObj(API + "/user", "me", cb);
    }

    /* ---------- 通用 ---------- */

    private static void getList(final String url, final String cacheKey, long ttl, final ListCb cb) {
        final Store st = Store.get(com.macang.app.core.AppCtx.get());
        long at = st.cacheAt(cacheKey);
        String cached = st.cache(cacheKey);
        if (cached != null && cached.length() > 2) {
            List<Map<String, Object>> early = toList(cached);
            if (early.size() > 0) cb.ok(early, true);            // 缓存秒开，随后仍刷新
        }
        Http.get(url, tok(), ttl, new Http.Cb() {
            public void done(Http.Resp r) {
                if (r.ok()) {
                    List<Map<String, Object>> l = toList(r.body);
                    st.putCache(cacheKey, r.body, System.currentTimeMillis());
                    cb.ok(l, false);
                } else {
                    if (at == 0 || st.cache(cacheKey).length() < 3) cb.fail(r.code, r.msg());
                }
            }
        });
    }

    private static void getObj(final String url, final String cacheKey, final ObjCb cb) {
        final Store st = Store.get(com.macang.app.core.AppCtx.get());
        String cached = st.cache(cacheKey);
        if (cached != null && cached.length() > 2) {
            Map<String, Object> m = Json.obj(Json.parse(cached));
            if (m.size() > 0) cb.ok(m, true);
        }
        Http.get(url, tok(), 45000, new Http.Cb() {
            public void done(Http.Resp r) {
                if (r.ok()) {
                    Map<String, Object> m = Json.obj(Json.parse(r.body));
                    st.putCache(cacheKey, r.body, System.currentTimeMillis());
                    cb.ok(m, false);
                } else {
                    if (st.cache(cacheKey).length() < 3) cb.fail(r.code, r.msg());
                }
            }
        });
    }

    public static List<Map<String, Object>> toList(String json) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        Object o = Json.parse(json);
        for (Object it : Json.arr(o)) out.add(Json.obj(it));
        return out;
    }

    /** 仓库行需要的字段，一次取全（避免页面各自散取） */
    public static Repo repoOf(Map<String, Object> m) {
        Repo r = new Repo();
        r.full = Json.str(m, "full_name");
        r.name = Json.str(m, "name");
        r.desc = Json.str(m, "description");
        r.lang = Json.str(m, "language");
        r.stars = Json.i(m, "stargazers_count", 0);
        r.forks = Json.i(m, "forks_count", 0);
        r.private_ = Json.bool(m, "private", false);
        r.fork = Json.bool(m, "fork", false);
        r.archived = Json.bool(m, "archived", false);
        r.updated = Json.str(m, "updated_at");
        r.owner = Json.str(Json.obj(m.get("owner")), "login");
        r.defaultBranch = Json.str(m, "default_branch", "main");
        r.size = Json.l(m, "size", 0);
        return r;
    }

    public static final class Repo {
        public String full = "", name = "", desc = "", lang = "", owner = "",
                updated = "", defaultBranch = "main";
        public int stars, forks;
        public long size;
        public boolean private_, fork, archived;

        /** 更新时间的相对描述，与 H5「刚刚 / N 分钟前 / N 天前」一致 */
        public String rel() {
            if (updated == null || updated.length() < 19) return "";
            try {
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss");
                f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                long t = f.parse(updated.substring(0, 19)).getTime();
                long d = System.currentTimeMillis() - t;
                if (d < 60000) return "刚刚";
                if (d < 3600000) return (d / 60000) + " 分钟前";
                if (d < 86400000) return (d / 3600000) + " 小时前";
                if (d < 2592000000L) return (d / 86400000) + " 天前";
                return (d / 2592000000L) + " 个月前";
            } catch (Exception e) {
                return "";
            }
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("full", full); m.put("name", name); m.put("desc", desc); m.put("lang", lang);
            m.put("stars", stars); m.put("forks", forks); m.put("priv", private_);
            m.put("fork", fork); m.put("archived", archived); m.put("rel", rel());
            return m;
        }

        public static Map<String, String> usage = new HashMap<String, String>();
    }
}
