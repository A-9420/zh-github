package com.macang.app.router;

import android.net.Uri;

/**
 * 路由解析（单点）。
 * 只由 DeepLinkGate（NativeActivity 的 handleIntent）调用，H5 侧不再自行解析 hash。
 * 语义对齐 route-map.json：macang://repo/{owner}/{name}[/releases] ≙ #/ghx/repo/{owner}/{name}[/releases]
 */
public final class NativeRouter {

    public static final int HOME = 0;
    public static final int REPO = 1;
    public static final int RELEASES = 2;
    public static final int MINE = 3;
    public static final int SETTINGS = 4;
    public static final int LOGIN = 5;
    public static final int CLOUD = 6;
    public static final int TREND = 7;
    public static final int NEWREPO = 8;
    public static final int WEB = 9;       // 未原生化域 → 交回 H5（hash 原样透传）
    // v6.12.1：把已经原生化但深链还没接的域全部接上，避免点旧链接又掉回网页版
    public static final int STARS = 10;
    public static final int SEARCH = 11;
    public static final int NOTIFY = 12;
    public static final int UPDATES = 13;
    public static final int USER = 14;
    public static final int ISSUES = 15;
    public static final int COMMITS = 16;
    public static final int PULLS = 17;
    // v6.12.2：详情页（问题 / 合并 / 提交）与用户动态
    public static final int ISSUE_DETAIL = 18;
    public static final int PULL_DETAIL = 19;
    public static final int COMMIT_DETAIL = 20;
    public static final int EVENTS = 21;
    // v6.12.3：仓库设置 / 协作者 / 仓库内搜索 / 代码片段 / 缓存管理
    public static final int REPO_SETTINGS = 22;
    public static final int COLLABORATORS = 23;
    public static final int CODE_SEARCH = 24;
    public static final int GISTS = 25;
    public static final int CACHE = 26;
    // v6.12.4：我的问题 / Actions / 分支 / 标签里程碑
    public static final int MY_ISSUES = 27;
    public static final int ACTIONS = 28;
    public static final int BRANCHES = 29;
    public static final int LABELS = 30;
    // v6.12.20：里程碑详情原生
    public static final int MILESTONE = 41;
    // v6.12.21：讨论区 / 统计 / 团队成员
    public static final int DISCUSSIONS = 42;
    public static final int DISCUSSION_DETAIL = 43;
    public static final int INSIGHTS = 44;
    public static final int TEAM = 45;
    // v6.12.22：包管理 / 安全告警
    public static final int PACKAGES = 46;
    public static final int SECURITY = 47;
    // v6.12.23：Projects v2 / SSH 公钥
    public static final int PROJECTS = 48;
    public static final int KEYS = 49;
    // v6.12.5：代码浏览 / 新建问题 / Gist 详情
    public static final int FILES = 31;
    public static final int FILE_VIEW = 32;
    public static final int NEW_ISSUE = 33;
    public static final int GIST_DETAIL = 34;
    // v6.12.6：通知详情 / 关注的人 / 粉丝
    public static final int NOTIFY_DETAIL = 35;
    public static final int FOLLOWING = 36;
    public static final int FOLLOWERS = 37;
    // v6.12.7：缓存与额度总览 / 组织成员与团队
    public static final int STATUS = 38;
    public static final int ORG_PEOPLE = 39;
    // v6.12.8：仓库收藏者 / 关注者名单
    public static final int REPO_PEOPLE = 40;
    // v6.12.28：崩溃日志详情页深链（macang://crash）
    public static final int CRASH = 50;
    // v6.12.30：调试区自动化入口（只为让验机脚本能自助解锁调试区、自助造崩，别无它用）
    public static final int DEBUG_UNLOCK = 52;
    public static final int DEBUG_CRASH = 53;
    public static final int DEBUG_PASTE = 54;
    // v6.12.31：30 个原网页跳转点里新增的原生页，各自给一条深链（验机与分享都要能直达）
    public static final int COMMIT_DIFF = 60;
    public static final int PULL_DIFF = 61;
    public static final int RUN_DETAIL = 62;
    public static final int ORG_PANEL = 63;
    public static final int SEARCH_ALL = 64;
    public static final int NOTIFY_ALL = 65;
    public static final int KEYS_EDIT = 66;
    public static final int README = 67;
    public static final int USER_ACTIVITY = 68;
    public static final int INSIGHTS_GRAPH = 69;
    public static final int GIST_FULL = 70;
    public static final int MILESTONE_EDIT = 71;
    public static final int REPO_DANGER = 72;
    public static final int PEOPLE_ALL = 73;

    // v6.12.29：单段路由别名表（新增写法只改这里）
    private static final java.util.HashMap<String, Integer> HEADS = new java.util.HashMap<String, Integer>();
    static {
        head("home", HOME);
        head("mine", MINE);
        head("settings", SETTINGS);
        head("login", LOGIN);
        head("cloud", CLOUD);
        // 热门页的三种常见写法（D10/T26 的来历）
        head("trend", TREND);
        head("hot", TREND);
        head("trending", TREND);
        head("new", NEWREPO);
        head("stars", STARS);
        head("search", SEARCH);
        head("notifications", NOTIFY);
        // 崩溃日志详情页的三种常见写法
        head("crash", CRASH);
        head("crashlog", CRASH);
        head("crash-log", CRASH);
        head("updates", UPDATES);
        head("gists", GISTS);
        head("packages", PACKAGES);
        head("keys", KEYS);
        head("ssh-keys", KEYS);
        head("cache", CACHE);
        head("caches", CACHE);
        head("status", STATUS);
        head("myissues", MY_ISSUES);
        head("my-issues", MY_ISSUES);
        // v6.12.30：调试区入口（两段写法 macang://debug/unlock、macang://debug/crash 由 head="debug" 分派见下）
        head("debugunlock", DEBUG_UNLOCK);
        head("debugcrash", DEBUG_CRASH);
        head("debugpaste", DEBUG_PASTE);
    }
    private static void head(String alias, int kind) { HEADS.put(alias, Integer.valueOf(kind)); }

    public static final class Route {
        public int kind = HOME;
        public String owner = "";
        public String name = "";
        public String full = "";
        public String tail = "";           // 子页（releases / issues / code …）
        public int no = 0;                 // 详情页编号（issue / pull）
        public String sha = "";            // 详情页提交 sha
        public String path = "";           // v6.12.5：仓库内相对路径 / Gist id
        public String hash = "";           // 交回 H5 的原始 hash
        public String query = "";          // v6.12.18：hash 里 ? 之后的原始 query（ref= 等）
        public String raw = "";

        public String toString() {
            return "Route{kind=" + kind + ", full=" + full + ", tail=" + tail + ", hash=" + hash + "}";
        }
    }

    /** 解析 macang:// 深链 */
    public static Route parse(Uri u) {
        Route r = new Route();
        if (u == null) return r;
        r.raw = u.toString();
        StringBuilder b = new StringBuilder();
        if (u.getHost() != null) b.append(u.getHost());
        if (u.getPath() != null) b.append(u.getPath());
        String path = b.toString().replaceAll("^/+", "").replaceAll("/+$", "");
        String q = u.getQuery();
        String hash = "#/" + path + (q != null && q.length() > 0 ? "?" + q : "");
        return parseHash(hash, path);
    }

    /** 解析 hash（H5 兜底跳转时也用同一套，保证两端语义一致） */
    /** v6.12.18：从 query 串里取一个参数值（不做 URL 解码之外的猜测） */
    public static String param(String query, String key) {
        if (query == null || query.length() == 0 || key == null) return "";
        for (String kv : query.split("&")) {
            int i = kv.indexOf('=');
            if (i <= 0) continue;
            if (key.equals(kv.substring(0, i))) {
                try { return java.net.URLDecoder.decode(kv.substring(i + 1), "UTF-8"); }
                catch (Throwable e) { return kv.substring(i + 1); }
            }
        }
        return "";
    }

    public static Route parseHash(String hash, String path) {
        Route r = new Route();
        r.hash = hash == null ? "" : hash;
        String p = path;
        // v6.12.18:hash 里的 ?query 必须先剥掉，否则 ?ref=xxx 会被当成路径的一段
        // （v6.12.17 的 FilePage 已经会把 ?ref= 写进 hash，这里不认就等于深链丢版本）
        String q0 = "";
        if (p == null) {
            p = (hash == null ? "" : hash);
            if (p.startsWith("#")) p = p.substring(1);
            int qi = p.indexOf('?');
            if (qi >= 0) { q0 = p.substring(qi + 1); p = p.substring(0, qi); }
            p = p.replaceAll("^/+", "").replaceAll("/+$", "");
        } else {
            int qi = p.indexOf('?');
            if (qi >= 0) { q0 = p.substring(qi + 1); p = p.substring(0, qi); }
        }
        r.query = q0;
        // v6.12.24（真机 v6.12.23 实测缺陷）：macang://ghx/repo/{owner}/{name} 这类带一层命名空间的深链，
        // 原来直接把 "repo" 当成 owner，整条链接判成 WEB 掉回 H5 壳（真机 18 条 repo 深链全部白屏）。
        // 这里先把命名空间归一掉，后面的分支就按 {owner}/{name} 正常解析。
        if (p.indexOf('/') > 0) {
            String ns0 = p.substring(0, p.indexOf('/'));
            if ("ghx".equals(ns0) || "hash".equals(ns0)) {
                String rest0 = p.substring(p.indexOf('/') + 1);
                String n0 = rest0.indexOf('/') > 0 ? rest0.substring(0, rest0.indexOf('/')) : rest0;
                if ("repo".equals(n0) || "user".equals(n0) || "org".equals(n0) || "gist".equals(n0)
                        || "notifications".equals(n0) || "packages".equals(n0) || "keys".equals(n0)
                        || "cache".equals(n0) || "caches".equals(n0) || "status".equals(n0)
                        || "myissues".equals(n0) || "my-issues".equals(n0)) {
                    p = rest0;
                }
            }
        }
        // ---- v6.12.31：30 个网页跳转点原生化后新增的深链形态 ----
        // 口径：先剥掉命名空间 ghx/，再按「第一段 = 域」匹配，避免上面归一化白名单里没列到的新域
        // （上一版就是漏了 org/{org} 这一形态，深链会判成 WEB 掉进 LinkPage）
        {
            String pre = p.startsWith("ghx/") ? p.substring(4) : p;
            String[] ps = pre.split("/");
            String h0 = ps.length > 0 ? ps[0] : "";
            if ("repo".equals(h0) && ps.length >= 4) {
                String full0 = ps[1] + "/" + ps[2];
                String t0 = ps[3];
                if ("commit".equals(t0) && ps.length >= 6 && "diff".equals(ps[5])) {
                    r.kind = COMMIT_DIFF; r.full = full0; r.sha = ps[4]; return r;
                }
                if ("pull".equals(t0) && ps.length >= 6 && "diff".equals(ps[5])) {
                    r.kind = PULL_DIFF; r.full = full0; r.no = atoi(ps[4]); return r;
                }
                if ("actions".equals(t0) && ps.length >= 5 && atoi(ps[4]) > 0) {
                    r.kind = RUN_DETAIL; r.full = full0; r.sha = ps[4]; r.no = atoi(ps[4]); return r;
                }
                if ("readme".equals(t0)) { r.kind = README; r.full = full0; return r; }
                if ("insights".equals(t0) && ps.length >= 5 && "graph".equals(ps[4])) {
                    r.kind = INSIGHTS_GRAPH; r.full = full0; return r;
                }
                if ("milestones".equals(t0) && ps.length >= 5 && "edit".equals(ps[4])) {
                    r.kind = MILESTONE_EDIT; r.full = full0; return r;
                }
                if ("danger".equals(t0)) { r.kind = REPO_DANGER; r.full = full0; return r; }
                if ("collaborators".equals(t0) && ps.length >= 5 && "all".equals(ps[4])) {
                    r.kind = PEOPLE_ALL; r.full = full0; r.tail = "repo"; return r;
                }
            }
            if ("org".equals(h0) && ps.length == 2) { r.kind = ORG_PANEL; r.owner = ps[1]; return r; }
            if ("org".equals(h0) && ps.length >= 4 && "members".equals(ps[2]) && "all".equals(ps[3])) {
                r.kind = PEOPLE_ALL; r.owner = ps[1]; r.tail = "org"; return r;
            }
            if ("search".equals(h0) && ps.length >= 2) {
                StringBuilder kb = new StringBuilder();
                for (int i = 1; i < ps.length; i++) { if (kb.length() > 0) kb.append('/'); kb.append(ps[i]); }
                r.kind = SEARCH_ALL; r.path = kb.toString(); return r;
            }
            if ("notifications".equals(h0) && ps.length >= 2 && "all".equals(ps[1])) { r.kind = NOTIFY_ALL; return r; }
            if ("gist".equals(h0) && ps.length >= 3 && "full".equals(ps[2])) { r.kind = GIST_FULL; r.path = ps[1]; return r; }
            if ("settings".equals(h0) && ps.length >= 3 && "keys".equals(ps[1]) && "edit".equals(ps[2])) {
                r.kind = KEYS_EDIT; return r;
            }
        }

        String[] seg = p.split("/");
        String head = seg.length > 0 ? seg[0] : "";

        if (p.length() == 0) { r.kind = HOME; return r; }
        // ---- 单段路由统一走别名表 ----
        // v6.12.29：以前这里是一长串 `if ("x".equals(head)) { r.kind = X; return r; }`，
        // 加一种写法要同时在「归一化白名单」「parse 分支」「文档」三处改，漏一处就掉回 H5 壳
        // —— v6.12.28 的 `macang://trending` 就是这么掉的（D10/T26）。
        // 现在别名集中在 HEADS 表里，新增写法只改那一处；多段路由（org/teams、repo/...）仍在下面单独处理。

        // v6.12.24：归一化后 #/notifications/{id} 也要直开通知详情（先于单段命中）
        if ("notifications".equals(head) && seg.length >= 2 && seg[1].length() > 0) {
            r.kind = NOTIFY_DETAIL;
            r.path = seg[1];
            return r;
        }
        // v6.12.6：#/ghx/notifications/{id} 直开通知详情
        if (("ghx".equals(head) || "repo".equals(head)) && seg.length >= 3 && "notifications".equals(seg[1])) {
            r.kind = NOTIFY_DETAIL;
            r.path = seg[2];
            return r;
        }
        // v6.12.7：#/ghx/org/{org}/members|teams（先于单段命中，org 不是单段路由）
        if (("ghx".equals(head) || "repo".equals(head)) && seg.length >= 3 && "org".equals(seg[1])) {
            if (seg.length >= 4 && ("members".equals(seg[3]) || "teams".equals(seg[3]))) {
                r.kind = ORG_PEOPLE;
                r.owner = seg[2];
                r.tail = seg[3];
                // v6.12.21：/org/{org}/teams/{slug} → 团队成员原生化
                if (seg.length >= 5 && "teams".equals(seg[3])) {
                    r.kind = TEAM;
                    r.path = seg[4];
                }
                return r;
            }
        }
        // v6.12.30：macang://debug/{unlock|crash} —— 调试区自动化入口（先于别名表判定，因为第二段才是动作）
        if ("debug".equals(head) && seg.length >= 2) {
            if ("unlock".equals(seg[1])) { r.kind = DEBUG_UNLOCK; return r; }
            if ("crash".equals(seg[1])) { r.kind = DEBUG_CRASH; return r; }
            if ("paste".equals(seg[1])) { r.kind = DEBUG_PASTE; return r; }
        }
        Integer hk = HEADS.get(head);
        if (hk != null) { r.kind = hk.intValue(); return r; }
        // v6.12.24：归一化后 #/org/{org}/members|teams[/slug]
        if ("org".equals(head) && seg.length >= 3
                && ("members".equals(seg[2]) || "teams".equals(seg[2]))) {
            r.kind = ORG_PEOPLE;
            r.owner = seg[1];
            r.tail = seg[2];
            if ("teams".equals(seg[2]) && seg.length >= 4) {
                r.kind = TEAM;
                r.path = seg[3];
            }
            return r;
        }
        // v6.12.5：Gist 详情（#/ghx/gist/{id}）
        if ("gist".equals(head) && seg.length >= 2) { r.kind = GIST_DETAIL; r.path = seg[1]; return r; }
        if ("user".equals(head) && seg.length >= 2) {
            r.owner = seg[1];
            // v6.12.2：/user/{login}/events 直接进动态页
            if (seg.length >= 3 && ("events".equals(seg[2]) || "activity".equals(seg[2]))) {
                r.kind = "activity".equals(seg[2]) ? USER_ACTIVITY : EVENTS;
                return r;
            }
            // v6.12.6：/user/{login}/following | followers
            if (seg.length >= 3 && "following".equals(seg[2])) { r.kind = FOLLOWING; return r; }
            if (seg.length >= 3 && "followers".equals(seg[2])) { r.kind = FOLLOWERS; return r; }
            r.kind = USER;
            return r;
        }
        if ("events".equals(head) || "activity".equals(head)) { r.kind = EVENTS; return r; }

        // #/ghx/gist/{id} —— 也走 Gist 详情（旧链接是这道形状）
        if (("ghx".equals(head) || "repo".equals(head)) && seg.length >= 3 && "gist".equals(seg[1])) {
            r.kind = GIST_DETAIL;
            r.path = seg[2];
            return r;
        }
        // ghx | repo：{owner}/{name}[ /releases | /issues | /code … ]
        int base = ("ghx".equals(head) || "repo".equals(head)) ? 1 : 0;
        if (("ghx".equals(head) || "repo".equals(head)) && seg.length >= 3) {
            r.owner = seg[1];
            r.name = seg[2];
            r.full = r.owner + "/" + r.name;
            r.tail = seg.length >= 4 ? seg[3] : "";
            if ("releases".equals(r.tail)) r.kind = RELEASES;
            else if ("issues".equals(r.tail)) r.kind = ISSUES;
            else if ("commits".equals(r.tail)) r.kind = COMMITS;
            else if ("pulls".equals(r.tail)) r.kind = PULLS;
            else if ("issue".equals(r.tail) && seg.length >= 5) { r.kind = ISSUE_DETAIL; r.no = atoi(seg[4]); }
            else if ("pull".equals(r.tail) && seg.length >= 5) { r.kind = PULL_DETAIL; r.no = atoi(seg[4]); }
            else if ("commit".equals(r.tail) && seg.length >= 5) { r.kind = COMMIT_DETAIL; r.sha = seg[4]; }
            else if ("settings".equals(r.tail)) r.kind = REPO_SETTINGS;
            else if ("collaborators".equals(r.tail)) r.kind = COLLABORATORS;
            else if ("search".equals(r.tail)) r.kind = CODE_SEARCH;
            else if ("actions".equals(r.tail)) r.kind = ACTIONS;
            else if ("branches".equals(r.tail)) r.kind = BRANCHES;
            else if ("labels".equals(r.tail)) r.kind = LABELS;
            // v6.12.20：里程碑（原来直接交回网页版）
            else if ("milestones".equals(r.tail)) r.kind = MILESTONE;
            // v6.12.21：讨论区（GraphQL）与统计（/stats/*）
            else if ("discussions".equals(r.tail)) r.kind = DISCUSSIONS;
            else if ("discussion".equals(r.tail) && seg.length >= 5) {
                r.kind = DISCUSSION_DETAIL;
                r.path = seg[4];
            }
            else if ("graphs".equals(r.tail) || "insights".equals(r.tail)) r.kind = INSIGHTS;
            // v6.12.22：安全告警（只读）
            else if ("security".equals(r.tail)) r.kind = SECURITY;
            // v6.12.23：Projects v2
            else if ("projects".equals(r.tail)) r.kind = PROJECTS;
            else if ("newissue".equals(r.tail) || "new-issue".equals(r.tail)) r.kind = NEW_ISSUE;
            // v6.12.8：收藏者 / 关注者（谁点了星标、谁在 watch）
            else if ("stargazers".equals(r.tail) || "watchers".equals(r.tail)) {
                r.kind = REPO_PEOPLE;
                r.path = r.tail;
            }
            // v6.12.5：代码浏览（/code[/a/b/c] 目录或文件，逐段取末段是否为文件由页面自己判）
            else if ("code".equals(r.tail)) {
                r.kind = FILES;
                StringBuilder b2 = new StringBuilder();
                for (int i = 4; i < seg.length; i++) {
                    if (b2.length() > 0) b2.append('/');
                    b2.append(seg[i]);
                }
                r.path = b2.toString();
                // 末段带点号按文件直开（目录名不带扩展名，这条判据只在深链兜底时用）
                String last = r.path.length() == 0 ? "" : r.path.substring(r.path.lastIndexOf('/') + 1);
                if (last.indexOf('.') > 0) r.kind = FILE_VIEW;
            }
            else if (r.tail.length() == 0) r.kind = REPO;
            else { r.kind = WEB; r.hash = "#/ghx/" + r.full + "/" + r.tail + suffixTail(seg, 4, hash); }
            return r;
        }
        // 其它 → H5
        r.kind = WEB;
        r.hash = hash != null && hash.length() > 0 ? hash : "#/" + p;
        return r;
    }

    private static int atoi(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Throwable e) { return 0; }
    }

    private static String suffixTail(String[] seg, int from, String hash) {
        StringBuilder b = new StringBuilder();
        for (int i = from; i < seg.length; i++) b.append('/').append(seg[i]);
        if (hash != null) {
            int qi = hash.indexOf('?');
            if (qi >= 0) b.append(hash.substring(qi));
        }
        return b.toString();
    }

    /** 给 H5 的深链串 */
    public static String toMacang(String hash) {
        String h = hash == null ? "" : hash;
        if (h.startsWith("#/")) h = h.substring(2);
        return "macang://" + h.replaceAll("^/+", "");
    }
}
