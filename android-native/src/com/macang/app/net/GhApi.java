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

    /** v6.12.27（D8）：没令牌就别发匿名请求（匿名只有 60/h，烧完还会把错因说成「额度用完」） */
    private static boolean noToken() {
        String t = tok();
        return t == null || t.trim().length() == 0;
    }

    /** v6.12.27：无令牌时给的口径，和「额度用完」严格区分 */
    public static String noTokenText() {
        return "没有令牌：去「我的 → 切换账号 / 重新填令牌」填一个（这期间不发请求）";
    }

    /**
     * v6.12.33（P0 中心化修复）：所有「前置闸」的失败结论一律异步投递到主线程。
     * 根因：页面 build() 里同步发请求，前置闸（没令牌 / 额度用尽）在同一条主线程栈里
     * 立刻回调 fail，fail 里再 host.rebuild() → 又进 build() → 又同步失败，
     * StarredPage/GistsPage 实测递归 6358 层，开屏永远画不出第一帧（mCurrentFocus=null）。
     * 口径：GhApi 对外的回调只准异步，任何同步早退都必须走 later()。
     */
    private static void later(final Runnable r) {
        try {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(r);
        } catch (Throwable t) {
            r.run();   // 极端情况下（无 Looper）退回同步，但不能静默吞掉
        }
    }

    /**
     * v6.12.34：接口级失败退避。
     *
     * 为什么：没令牌 / 离线 / 被限流时，同一接口注定失败；用户连点几次刷新，请求就白烧几次额度，
     * 严重时还会把「失败 → 重建 → 再失败」刷起来（v6.12.33 已在源头断掉自激，这里再省一层无用功）。
     *
     * 口径：同一缓存键（一个接口）连续失败按 2s → 5s → 15s 退避；退避窗口内的调用不再真发请求，
     * 直接把「先不重试，约 N 秒后再试」作为结论异步回给页面；一次成功即清零。
     * 用户点刷新会调 clearBackoff()，等于手动解除退避。
     */
    private static final java.util.HashMap<String, long[]> BACKOFF =
            new java.util.HashMap<String, long[]>();
    private static final long[] BACKOFF_DELAYS = {2000L, 5000L, 15000L};

    private static synchronized long backoffWaitMs(String key) {
        long[] s = BACKOFF.get(key);
        if (s == null || s[1] <= 0) return 0;
        long left = s[1] - System.currentTimeMillis();
        if (left <= 0) { s[0] = 0; s[1] = 0; return 0; }
        return left;
    }

    private static synchronized void backoffFail(String key) {
        long[] s = BACKOFF.get(key);
        if (s == null) { s = new long[]{0, 0}; BACKOFF.put(key, s); }
        s[0] = s[0] + 1;
        int i = (int) Math.min(s[0] - 1, BACKOFF_DELAYS.length - 1);
        s[1] = System.currentTimeMillis() + BACKOFF_DELAYS[i];
    }

    private static synchronized void backoffOk(String key) {
        long[] s = BACKOFF.get(key);
        if (s != null) { s[0] = 0; s[1] = 0; }
    }

    /** 用户主动刷新 → 解除全部退避 */
    public static synchronized void clearBackoff() {
        for (long[] s : BACKOFF.values()) { s[0] = 0; s[1] = 0; }
    }

    /** 状态页展示用：当前处于退避中的接口（空串表示没有） */
    public static synchronized String backoffSummary() {
        StringBuilder sb = new StringBuilder();
        long now = System.currentTimeMillis();
        for (java.util.Map.Entry<String, long[]> e : BACKOFF.entrySet()) {
            long left = e.getValue()[1] - now;
            if (left <= 0) continue;
            if (sb.length() > 0) sb.append("\n");
            sb.append(e.getKey()).append("（连续失败 ").append(e.getValue()[0])
              .append(" 次，约 ").append((left + 999) / 1000).append(" 秒后再试）");
        }
        return sb.toString();
    }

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
        releasesPaged(full, 1, cb);
    }

    /** v6.12.9：发布列表分页（per_page=30 + page） */
    public static void releasesPaged(String full, int page, final ListCb cb) {
        getList(API + "/repos/" + full + "/releases?per_page=30&page=" + page,
                "rel:" + full + ":" + page, 60000, cb);
    }

    /* ---------- v6.1.0 新增：云端 / 热门 / 建仓 / 建 Release ---------- */

    /** 我的组织（云端 tab 第一段） */
    public static void orgs(int page, final ListCb cb) {
        getList(API + "/user/orgs?per_page=100&page=" + page, "orgs:" + page, 60000, cb);
    }

    /** 组织下的仓库（点组织进入） */
    public static void orgRepos(String org, int page, final ListCb cb) {
        getList(API + "/orgs/" + q(org) + "/repos?per_page=100&page=" + page + "&sort=updated",
                "orgrepos:" + org + ":" + page, 60000, cb);
    }

    /** 我作为协作者参与的仓库（云端 tab 第二段；owner 不是我本人） */
    public static void collaboratorRepos(int page, final ListCb cb) {
        getList(API + "/user/repos?affiliation=collaborator&per_page=100&page=" + page + "&sort=pushed",
                "collab:" + page, 60000, cb);
    }

    /**
     * 热门：GitHub 搜索 API（近 N 天有推送 + 星标降序）。
     * 注意搜索接口返回的是 {total_count, incomplete_results, items:[...]} 对象，
     * 不能走 getList（那是按顶层数组解析的，会把结果解析成 0 条）。
     */
    public static void trending(final int days, final ListCb cb) {
        final Store st = Store.get(com.macang.app.core.AppCtx.get());
        final String key = "trend:" + days;
        String cached = st.cache(key);
        if (cached != null && cached.length() > 2) {
            final List<Map<String, Object>> early = srItems(cached);
            if (early.size() > 0) {
                // 必须异步回调：同步回调会在 build() 栈内触发 rebuild，build() 返回的 View 已被挂载 → 崩溃
                new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                    public void run() { cb.ok(early, true); }
                });
            }
        }
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd");
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        String since = f.format(new java.util.Date(System.currentTimeMillis() - days * 86400000L));
        String query = "stars:>200 pushed:>" + since;
        String url = API + "/search/repositories?q=" + q(query) + "&sort=stars&order=desc&per_page=50";
        Http.get(url, tok(), 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                if (r.ok()) {
                    st.putCache(key, r.body, System.currentTimeMillis());
                    cb.ok(srItems(r.body), false);
                } else {
                    cb.fail(r.code, r.msg());
                }
            }
        });
    }

    /** 关键词搜仓库（搜索接口同样是 items 包装） */
    public static void searchRepos(String kw, final ListCb cb) {
        String url = API + "/search/repositories?q=" + q(kw) + "&sort=stars&order=desc&per_page=50";
        Http.get(url, tok(), 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                if (r.ok()) cb.ok(srItems(r.body), false);
                else cb.fail(r.code, r.msg());
            }
        });
    }

    /** 建仓：POST /user/repos */
    public static void createRepo(String name, String desc, boolean priv, boolean autoInit, final ObjCb cb) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("name", name);
        body.put("description", desc == null ? "" : desc);
        body.put("private", priv);
        body.put("auto_init", autoInit);
        Http.post(API + "/user/repos", tok(), Json.write(body), null, new Http.Cb() {
            public void done(Http.Resp r) {
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, r.msg());
            }
        });
    }

    /** 建 Release（不带附件；附件随后逐个上传） */
    public static void createRelease(String full, String tag, String name, String body, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("tag_name", tag);
        b.put("name", name == null || name.length() == 0 ? tag : name);
        b.put("body", body == null ? "" : body);
        b.put("draft", false);
        b.put("prerelease", false);
        Http.post(API + "/repos/" + full + "/releases", tok(), Json.write(b), null, new Http.Cb() {
            public void done(Http.Resp r) {
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, r.msg());
            }
        });
    }

    /** v6.8.0：删 Release（上传失败时回滚，不留空壳发布） */
    public static void deleteRelease(String full, long id, final Http.Cb cb) {
        Http.req("DELETE", API + "/repos/" + full + "/releases/" + id, tok(), null,
                "application/vnd.github+json", 20000, cb);
    }

    /** 按 tag 查已有 Release（v6.3.0：tag 冲突时改为追加附件，而不是让用户改 tag） */
    public static void getReleaseByTag(String full, String tag, final ObjCb cb) {
        Http.get(API + "/repos/" + full + "/releases/tags/" + q(tag), tok(), 20000, new Http.Cb() {
            public void done(Http.Resp r) {
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, r.msg());
            }
        });
    }

    /** 上传附件（带字节进度，v6.3.0） */
    public static void uploadAsset(String full, long releaseId, java.io.File f, String label,
                                   Http.Prog prog, final Http.Cb cb) {
        String url = "https://uploads.github.com/repos/" + full + "/releases/" + releaseId
                + "/assets?name=" + q(f.getName()) + (label != null && label.length() > 0 ? "&label=" + q(label) : "");
        Http.postFile(url, tok(), f, "application/octet-stream", prog, cb);
    }

    /** 上传附件：走 uploads.github.com 的 media 类型（大文件也稳） */
    public static void uploadAsset(String full, long releaseId, java.io.File f, String label, final Http.Cb cb) {
        String url = "https://uploads.github.com/repos/" + full + "/releases/" + releaseId
                + "/assets?name=" + q(f.getName()) + (label != null && label.length() > 0 ? "&label=" + q(label) : "");
        Http.postFile(url, tok(), f, "application/octet-stream", cb);
    }

    /** 搜索结果取 items 数组（结构与 /user/repos 不同：包了一层） */
    private static List<Map<String, Object>> srItems(String json) {
        Map<String, Object> root = Json.obj(Json.parse(json));
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Object it : Json.arr(root.get("items"))) out.add(Json.obj(it));
        return out;
    }

    public static void me(final ObjCb cb) {
        getObj(API + "/user", "me", cb);
    }

    /* ---------- v6.12.0：星标 / 通知 / 问题 / 用户搜索 / 接口额度 ---------- */

    /* ---------- v6.12.1：星标列表 / 用户主页 / 提交 / 合并 ---------- */

    /** 我星标的仓库（星标列表页） */
    public static void starredRepos(int page, final ListCb cb) {
        getList(API + "/user/starred?per_page=100&page=" + page + "&sort=created&direction=desc",
                "stars:" + page, 60000, cb);
    }

    /** 用户主页（资料） */
    public static void user(String login, final ObjCb cb) {
        getObj(API + "/users/" + q(login), "user:" + login, cb);
    }

    /** 仓库提交列表（最近 30 条）—— 第 1 页 */
    public static void commits(String full, final ListCb cb) {
        commitsPaged(full, 1, cb);
    }

    /** v6.12.9：提交列表分页（per_page=30 + page），滚到底续页 */
    public static void commitsPaged(String full, int page, final ListCb cb) {
        getList(API + "/repos/" + full + "/commits?per_page=30&page=" + page,
                "cmts:" + full + ":" + page, 60000, cb);
    }

    /** v6.12.9：单个文件的提交历史（GET /repos/{full}/commits?path=...），path 需逐段编码 */
    public static void commitsOfPath(String full, String path, int page, final ListCb cb) {
        String p2 = path == null ? "" : path.replaceAll("^/+", "");
        getList(API + "/repos/" + full + "/commits?path=" + encodePath(p2) + "&per_page=30&page=" + page,
                "cmtsp:" + full + ":" + p2 + ":" + page, 60000, cb);
    }

    /** 合并请求列表（state = open / closed / all）—— 第 1 页 */
    public static void pulls(String full, String state, final ListCb cb) {
        pullsPaged(full, state, 1, cb);
    }

    /** v6.12.8：合并请求分页版（per_page=30 + page），滚到底自动续页 */
    public static void pullsPaged(String full, String state, final int page, final ListCb cb) {
        String st2 = state == null || state.length() == 0 ? "open" : state;
        getList(API + "/repos/" + full + "/pulls?state=" + q(st2) + "&per_page=30&page=" + page
                        + "&sort=updated&direction=desc",
                "pulls:" + full + ":" + st2 + ":" + page, 60000, cb);
    }

    /* ---------- v6.12.2：问题详情 / 合并详情 / 提交详情 / 用户动态 ---------- */

    /** 单条问题详情（正文、状态、标签、评论数） */
    public static void issue(String full, int num, final ObjCb cb) {
        getObj(API + "/repos/" + full + "/issues/" + num, "issue:" + full + ":" + num, cb);
    }

    /** 问题的评论列表（合并请求的评论也走这里：PR 与 issue 共用编号序列）—— 第 1 页 */
    public static void issueComments(String full, int num, final ListCb cb) {
        issueComments(full, num, 1, cb);
    }

    /** v6.12.8：评论分页版（per_page=30 + page）：原来一次性 50 条封顶，超过 50 条的老帖评论看不全 */
    public static void issueComments(String full, int num, final int page, final ListCb cb) {
        getList(API + "/repos/" + full + "/issues/" + num + "/comments?per_page=30&page=" + page,
                "icmt:" + full + ":" + num + ":" + page, 60000, cb);
    }

    /** 单条合并请求详情（增删行数、分支、可合并状态） */
    public static void pull(String full, int num, final ObjCb cb) {
        getObj(API + "/repos/" + full + "/pulls/" + num, "pull:" + full + ":" + num, cb);
    }

    /** 合并请求改了哪些文件（每个文件给增删行数，patch 太长的只在网页版看） */
    public static void pullFiles(String full, int num, final ListCb cb) {
        getList(API + "/repos/" + full + "/pulls/" + num + "/files?per_page=100",
                "pfiles:" + full + ":" + num, 60000, cb);
    }

    /** 单条提交详情（含 files[] 增删统计） */
    public static void commit(String full, String sha, final ObjCb cb) {
        getObj(API + "/repos/" + full + "/commits/" + sha, "commit:" + full + ":" + sha, cb);
    }

    /** 用户公开动态（PushEvent / WatchEvent / CreateEvent 等） */
    public static void userEvents(String login, final ListCb cb) {
        getList(API + "/users/" + q(login) + "/events/public?per_page=50",
                "uev:" + login, 60000, cb);
    }

    /* ---------- v6.12.3：仓库设置 / 协作者 / 代码搜索 / Gist ---------- */

    /** 改仓库设置（描述 / 可见性 / 默认分支 / 归档）：PATCH /repos/{full} */
    public static void patchRepo(String full, Map<String, Object> fields, final ObjCb cb) {
        Http.req("PATCH", API + "/repos/" + full, tok(), Json.write(fields), null, 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** 仓库协作者（含各自权限位） */
    public static void collaborators(String full, final ListCb cb) {
        getList(API + "/repos/" + full + "/collaborators?per_page=100&affiliation=all",
                "cols:" + full, 60000, cb);
    }

    /** 仓库内代码搜索（搜索接口 items 包装；结果只给路径，正文看网页版） */
    public static void codeSearch(String kw, String full, final ListCb cb) {
        codeSearch(kw, full, "", cb);
    }

    /**
     * v6.12.10：代码搜索加路径过滤（`path:` 限定符，和网页版「In this path」同语义）。
     * 注意 path 是**子串前缀匹配**，不是 glob；仓库里没有该路径时 GitHub 直接返回 0 条（不是报错）。
     */
    public static void codeSearch(String kw, String full, String path, final ListCb cb) {
        String k = kw == null ? "" : kw.trim();
        String p2 = path == null ? "" : path.trim().replaceAll("^/+", "").replaceAll("/+$", "");
        String query = k + " repo:" + full + (p2.length() > 0 ? " path:" + p2 : "");
        String url = API + "/search/code?q=" + q(query) + "&per_page=50";
        Http.get(url, tok(), 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(srItems(r.body), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** 我的代码片段（Gist） */
    public static void gists(final ListCb cb) {
        getList(API + "/gists?per_page=50", "gists", 60000, cb);
    }

    /* ---------- v6.12.4：我的问题聚合 / Actions / 分支 / 标签里程碑 ---------- */

    /**
     * 我参与的问题与合并请求（filter = assigned / created / mentioned / all；state = open/closed/all）。
     * 走 /issues（按 viewer 过滤），返回里带 pull_request 的条目就是 PR —— 页面按需分档展示。
     */
    public static void myIssues(String filter, String state, final ListCb cb) {
        String f = filter == null || filter.length() == 0 ? "assigned" : filter;
        String st2 = state == null || state.length() == 0 ? "open" : state;
        String url = API + "/issues?filter=" + q(f) + "&state=" + q(st2) + "&per_page=50&sort=updated";
        Http.get(url, tok(), 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(toList(r.body), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** 仓库 Actions 运行记录（最近 20 次） */
    public static void actionRuns(String full, final ListCb cb) {
        Http.get(API + "/repos/" + full + "/actions/runs?per_page=20", tok(), 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (!r.ok()) { cb.fail(r.code, errText(r.code, r.msg())); return; }
                Map<String, Object> root = Json.obj(Json.parse(r.body));
                List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
                for (Object it : Json.arr(root.get("workflow_runs"))) out.add(Json.obj(it));
                cb.ok(out, false);
            }
        });
    }

    /** 仓库分支列表（含是否受保护） */
    public static void branches(String full, final ListCb cb) {
        getList(API + "/repos/" + full + "/branches?per_page=100", "brs:" + full, 60000, cb);
    }

    /** 仓库标签 */
    public static void labels(String full, final ListCb cb) {
        getList(API + "/repos/" + full + "/labels?per_page=100", "lbls:" + full, 60000, cb);
    }

    /** 仓库里程碑（进度条用 open/closed 计数） */
    public static void milestones(String full, final ListCb cb) {
        getList(API + "/repos/" + full + "/milestones?state=all&per_page=50", "mss:" + full, 60000, cb);
    }

    /* ---------- v6.12.5：代码浏览 / 新建问题与评论 / 订阅 / 复刻 / Gist 详情 / 关注 ---------- */

    /** 目录内容（/contents/{path}）：目录返回数组；path 为空就是仓库根 */
    public static void contents(String full, String path, final ListCb cb) {
        String p = path == null ? "" : path.replaceAll("^/+", "");
        getList(API + "/repos/" + full + "/contents/" + encodePath(p), "tree:" + full + ":" + p, 60000, cb);
    }

    /** v6.12.20：按任意 ref（分支 / tag / 提交）取目录，用于「按分支看代码」 */
    public static void contentsAt(String full, String path, String ref, final ListCb cb) {
        String p = path == null ? "" : path.replaceAll("^/+", "");
        String r = ref == null ? "" : ref.trim();
        String url = API + "/repos/" + full + "/contents/" + encodePath(p)
                + (r.length() > 0 ? "?ref=" + q(r) : "");
        getList(url, "tree:" + full + ":" + p + (r.length() > 0 ? "@" + r : ""), 60000, cb);
    }

    /** 单个文件条目（含 base64 内容、sha、大小）；path 必须指向文件 */
    public static void contentOf(String full, String path, final ObjCb cb) {
        String p = path == null ? "" : path.replaceAll("^/+", "");
        getObj(API + "/repos/" + full + "/contents/" + encodePath(p), "file:" + full + ":" + p, cb);
    }

    /**
     * v6.12.16：按某个提交/分支看文件内容（`?ref=`）。
     * 提交详情里点文件要看到「那一刻的文件」，不是默认分支的最新版——两者在重构后会差很远。
     */
    public static void contentOf(String full, String path, String ref, final ObjCb cb) {
        String p = path == null ? "" : path.replaceAll("^/+", "");
        String r2 = ref == null ? "" : ref.trim();
        String url = API + "/repos/" + full + "/contents/" + encodePath(p)
                + (r2.length() > 0 ? "?ref=" + q(r2) : "");
        getObj(url, "file:" + full + ":" + p + (r2.length() > 0 ? "@" + r2 : ""), cb);
    }

    /**
     * v6.12.16：锁定 / 解锁对话（PUT / DELETE /repos/{full}/issues/{n}/lock）。
     * 注意：合并请求也用 **issues** 这一套端点（PR 在 GitHub 里就是 issue），不是 /pulls。
     * 锁定需要 push 权限；没权限时返回 403，页面要如实说，而不是按钮点了没反应。
     */
    public static void lockThread(String full, int num, boolean lock, final Http.Cb cb) {
        String url = API + "/repos/" + full + "/issues/" + num + "/lock";
        if (lock) {
            Map<String, Object> b = new LinkedHashMap<String, Object>();
            b.put("lock_reason", "resolved");        // off-topic / too_heated / resolved / spam 四选一
            Http.req("PUT", url, tok(), Json.write(b), "application/vnd.github+json", 20000,
                    new Http.Cb() {
                public void done(Http.Resp r) { noteRate(r); cb.done(r); }
            });
        } else {
            Http.req("DELETE", url, tok(), null, "application/vnd.github+json", 20000,
                    new Http.Cb() {
                public void done(Http.Resp r) { noteRate(r); cb.done(r); }
            });
        }
    }

    /**
     * v6.12.16：重跑「失败的任务」（POST /actions/runs/{id}/rerun-failed-jobs，成功 201/204）。
     * 只对真有失败 job 的运行有效；全成功的运行会 403 或 409，所以要如实报错码。
     */
    public static void rerunFailedJobs(String full, long runId, final Http.Cb cb) {
        Http.req("POST", API + "/repos/" + full + "/actions/runs/" + runId + "/rerun-failed-jobs",
                tok(), null, "application/vnd.github+json", 25000, new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /**
     * v6.12.16：单条通知线程的订阅开关（PUT / DELETE /notifications/threads/{id}/subscription）。
     * 与 v6.12.10 的「整仓静音」不是一回事：这条只管这一个线程。
     */
    public static void threadSubscription(String id, boolean on, final Http.Cb cb) {
        String url = API + "/notifications/threads/" + q(id) + "/subscription";
        if (on) {
            Map<String, Object> b = new LinkedHashMap<String, Object>();
            b.put("ignored", false);
            Http.req("PUT", url, tok(), Json.write(b), "application/vnd.github+json", 20000,
                    new Http.Cb() {
                public void done(Http.Resp r) { noteRate(r); cb.done(r); }
            });
        } else {
            Http.req("DELETE", url, tok(), null, "application/vnd.github+json", 20000,
                    new Http.Cb() {
                public void done(Http.Resp r) { noteRate(r); cb.done(r); }
            });
        }
    }

    /** 分支内相对路径要逐段编码（斜杠必须保留，空格/中文要转义） */
    private static String encodePath(String path) {
        if (path == null || path.length() == 0) return "";
        StringBuilder b = new StringBuilder();
        for (String seg : path.split("/")) {
            if (seg.length() == 0) continue;
            if (b.length() > 0) b.append('/');
            b.append(q(seg));
        }
        return b.toString();
    }

    /** 新建问题（POST /repos/{full}/issues） */
    public static void createIssue(String full, String title, String body, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("title", title == null ? "" : title);
        b.put("body", body == null ? "" : body);
        Http.post(API + "/repos/" + full + "/issues", tok(), Json.write(b), null, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** 追加评论（POST /repos/{full}/issues/{n}/comments，问题与 PR 共用） */
    public static void addComment(String full, int num, String body, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("body", body == null ? "" : body);
        Http.post(API + "/repos/" + full + "/issues/" + num + "/comments", tok(), Json.write(b), null, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** 订阅状态：GET 返回 subscribed / ignored；404 = 未订阅 */
    public static void subscription(String full, final Http.Cb cb) {
        Http.get(API + "/repos/" + full + "/subscription", tok(), 20000, new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /** 订阅 / 取消订阅（PUT 带 body；DELETE 不带） */
    public static void setWatch(String full, final boolean on, final Http.Cb cb) {
        Http.req(on ? "PUT" : "DELETE", API + "/repos/" + full + "/subscription", tok(),
                on ? "{\"subscribed\":true}" : null, null, 20000, new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /** 复刻到自己的账号（POST /repos/{full}/forks，可指定组织） */
    public static void forkRepo(String full, String org, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        if (org != null && org.length() > 0) b.put("organization", org);
        Http.post(API + "/repos/" + full + "/forks", tok(), Json.write(b), null, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /* ---------- v6.12.7：README / 组织成员与团队 / 语言限定搜索 ---------- */

    /** 仓库 README（GET /repos/{full}/readme，返回 base64 content + path + name）；没有 README 时 404 */
    public static void readme(String full, final ObjCb cb) {
        getObj(API + "/repos/" + full + "/readme", "readme:" + full, cb);
    }

    /** 组织成员（GET /orgs/{org}/members） */
    public static void orgMembers(String org, final ListCb cb) {
        getList(API + "/orgs/" + q(org) + "/members?per_page=100", "orgm:" + org, 120000, cb);
    }

    /** 组织团队（GET /orgs/{org}/teams） */
    public static void orgTeams(String org, final ListCb cb) {
        getList(API + "/orgs/" + q(org) + "/teams?per_page=100", "orgt:" + org, 120000, cb);
    }

    /** 语言限定搜索：q=关键词 language:xx（和网页版「Languages」筛选同语义） */
    public static void searchReposInLang(String kw, String lang, final ListCb cb) {
        String bb = kw == null ? "" : kw.trim();
        if (lang != null && lang.length() > 0) bb = bb + (bb.length() > 0 ? " " : "") + "language:" + lang;
        final String url = API + "/search/repositories?q=" + q(bb) + "&sort=stars&order=desc&per_page=50";
        Http.get(url, tok(), 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(srItems(r.body), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /* ---------- v6.12.6：通知线程详情 / 问题与合并开关 / 附件删除 / 关注与粉丝 ---------- */

    /** 通知线程详情（GET /notifications/threads/{id}）：subject 里带 url/title/type，latest_comment_url 可看最后一跳 */
    public static void thread(String id, final ObjCb cb) {
        getObj(API + "/notifications/threads/" + q(id), "thread:" + id, cb);
    }

    /** 关闭 / 重开问题（PATCH /repos/{full}/issues/{n}，body 只带 state） */
    public static void setIssueState(String full, int num, final String state, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("state", state);
        Http.req("PATCH", API + "/repos/" + full + "/issues/" + num, tok(), Json.write(b),
                "application/vnd.github+json", 20000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** 关闭 / 重开合并请求（PATCH /repos/{full}/pulls/{n}）；合并状态不接受重开，先看 merged_at */
    public static void setPullState(String full, int num, final String state, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("state", state);
        Http.req("PATCH", API + "/repos/" + full + "/pulls/" + num, tok(), Json.write(b),
                "application/vnd.github+json", 20000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /**
     * v6.12.14：就地改议题标题/正文（PATCH /repos/{full}/issues/{n}）。
     * 只送 title/body 两个字段——PATCH 是「送什么改什么」，不送 state 就不会误改开关状态。
     */
    public static void editIssue(String full, int num, String title, String body, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        if (title != null && title.length() > 0) b.put("title", title);
        if (body != null) b.put("body", body);
        Http.req("PATCH", API + "/repos/" + full + "/issues/" + num, tok(), Json.write(b),
                "application/vnd.github+json", 25000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** v6.12.14：就地改合并请求标题/正文（PATCH /repos/{full}/pulls/{n}，字段同议题） */
    public static void editPull(String full, int num, String title, String body, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        if (title != null && title.length() > 0) b.put("title", title);
        if (body != null) b.put("body", body);
        Http.req("PATCH", API + "/repos/" + full + "/pulls/" + num, tok(), Json.write(b),
                "application/vnd.github+json", 25000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /**
     * v6.12.14：按作者筛提交（GET /repos/{full}/commits?author=...）。
     * author 由接口侧下发过滤（GitHub 支持 login 或邮箱），不是本地过滤，所以翻页结果也是对的。
     */
    public static void commitsByAuthor(String full, String author, int page, final ListCb cb) {
        String a = author == null ? "" : author.trim();
        getList(API + "/repos/" + full + "/commits?author=" + q(a) + "&per_page=30&page=" + page,
                "cmtsa:" + full + ":" + a + ":" + page, 60000, cb);
    }

    /**
     * v6.12.15：改议题/PR 的标签（PUT /repos/{full}/issues/{n}/labels）。
     * 这条接口是「全量替换」语义——送什么就是最终标签集合，不是追加，所以调用方必须把勾选后的完整列表送来。
     */
    public static void setLabels(String full, int num, java.util.List<String> labels, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("labels", labels);
        Http.req("PUT", API + "/repos/" + full + "/issues/" + num + "/labels", tok(), Json.write(b),
                "application/vnd.github+json", 25000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** v6.12.15：加一个指派（POST /issues/{n}/assignees，只送一个人，避免一次错加一串） */
    public static void addAssignee(String full, int num, String login, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        java.util.List<String> one = new java.util.ArrayList<String>();
        one.add(login);
        b.put("assignees", one);
        Http.req("POST", API + "/repos/" + full + "/issues/" + num + "/assignees", tok(), Json.write(b),
                "application/vnd.github+json", 25000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /**
     * v6.12.15：去掉一个指派（DELETE /issues/{n}/assignees，body 里带被移除的人）。
     * DELETE 带 body 在部分代理下会被吃掉，所以失败时由页面明确提示「移除没生效」，不谎报成功。
     */
    public static void removeAssignee(String full, int num, String login, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        java.util.List<String> one = new java.util.ArrayList<String>();
        one.add(login);
        b.put("assignees", one);
        Http.req("DELETE", API + "/repos/" + full + "/issues/" + num + "/assignees", tok(), Json.write(b),
                "application/vnd.github+json", 25000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /**
     * v6.12.15：通知真按「参与」筛（`participating=true` 由接口下发）。
     * 注意 `/notifications` 只有 all / participating / since / before，**没有 assigned**——「指派给我的」
     * 属于 issue 搜索的语义（`/issues?filter=assigned`），所以那档在通知页只给入口，不假称能筛。
     */
    public static void notifications(final boolean all, final boolean onlyParticipating, final ListCb cb) {
        String url = API + "/notifications?all=" + all + "&per_page=50"
                + (onlyParticipating ? "&participating=true" : "");
        Http.get(url, tok(), 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(toList(r.body), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /**
     * v6.12.15：令牌自检。GET /user 拿 login，同时从响应头 `x-oauth-scopes` 读授权范围。
     * 令牌是 classic PAT 才有这个头；细粒度 token 不返回 scopes，此时如实说「读不到范围」而不是猜。
     */
    public static void tokenCheck(final ObjCb cb) {
        Http.req("GET", API + "/user", tok(), null, "application/vnd.github+json", 20000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (!r.ok()) { cb.fail(r.code, errText(r.code, r.msg())); return; }
                Map<String, Object> m = Json.obj(Json.parse(r.body));
                String scopes = r.head.get("x-oauth-scopes");
                m.put("_scopes", scopes == null ? "" : scopes);
                String type = r.head.get("x-oauth-client-id");
                m.put("_clientId", type == null ? "" : type);
                String limit = r.head.get("x-ratelimit-limit");
                m.put("_limit", limit == null ? "" : limit);
                cb.ok(m, false);
            }
        });
    }

    /** 删除 Release 附件（DELETE /repos/{full}/releases/assets/{id}） */
    public static void deleteAsset(String full, long assetId, final Http.Cb cb) {
        Http.req("DELETE", API + "/repos/" + full + "/releases/assets/" + assetId, tok(), null,
                "application/vnd.github+json", 20000, new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /** 他关注的人（GET /users/{login}/following） */
    public static void following(String login, final ListCb cb) {
        getList(API + "/users/" + q(login) + "/following?per_page=100", "flwing:" + login, 60000, cb);
    }

    /** 他的粉丝（GET /users/{login}/followers） */
    public static void followers(String login, final ListCb cb) {
        getList(API + "/users/" + q(login) + "/followers?per_page=100", "flwers:" + login, 60000, cb);
    }

    /** 单个 Gist 详情（含 files 全量内容） */
    public static void gist(String id, final ObjCb cb) {
        getObj(API + "/gists/" + q(id), "gist:" + id, cb);
    }

    /** 关注状态：204 = 已关注，404 = 未关注 */
    public static void followOf(String login, final Http.Cb cb) {
        Http.get(API + "/user/following/" + q(login), tok(), 20000, new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /** 关注 / 取关用户 */
    public static void follow(String login, final boolean on, final Http.Cb cb) {
        Http.req(on ? "PUT" : "DELETE", API + "/user/following/" + q(login), tok(),
                on ? "{}" : null, null, 20000, new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /** 星标状态：HTTP 204 = 已星标，404 = 未星标 */
    public static void starOf(String full, final Http.Cb cb) {
        Http.get(API + "/user/starred/" + full, tok(), 20000, new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /** 星标 / 取消星标（PUT / DELETE /user/starred/{owner}/{repo}） */
    public static void star(String full, final boolean on, final Http.Cb cb) {
        // PUT 必须带 Content-Length（传空 JSON 对象即可）；DELETE 不带 body，避免某些运行时拒绝
        Http.req(on ? "PUT" : "DELETE", API + "/user/starred/" + full, tok(), on ? "{}" : null, null, 20000, new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /** 通知列表（只看未读线程） */
    public static void notifications(final ListCb cb) { notifications(false, cb); }

    /** v6.12.7：all=true 含已读线程（"已读历史"档） */
    public static void notifications(final boolean all, final ListCb cb) {
        Http.get(API + "/notifications?all=" + all + "&per_page=50", tok(), 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(toList(r.body), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** 单个线程标已读 */
    public static void markThreadRead(String id, final Http.Cb cb) {
        Http.req("PATCH", API + "/notifications/threads/" + id, tok(), "{}", null, 20000, new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /** 全部标已读 */
    public static void markAllRead(final Http.Cb cb) {
        Http.req("PUT", API + "/notifications", tok(), "{}", null, 20000, new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /** 仓库问题列表（state = open / closed / all；排除 PR）—— 第 1 页，等价于 issuesPaged(full, state, 1, cb) */
    public static void issues(String full, String state, final ListCb cb) {
        issuesPaged(full, state, 1, cb);
    }

    /**
     * v6.12.8：问题列表分页版（per_page=30 + page）。
     * 原来列表只有第一页 30 条，「第 31 条之后的问题在原生侧根本看不到」，滚到底也无路可走。
     */
    public static void issuesPaged(String full, String state, final int page, final ListCb cb) {
        String st2 = state == null || state.length() == 0 ? "open" : state;
        String url = API + "/repos/" + full + "/issues?state=" + q(st2) + "&per_page=30&page=" + page + "&sort=updated";
        Http.get(url, tok(), 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (!r.ok()) { cb.fail(r.code, errText(r.code, r.msg())); return; }
                List<Map<String, Object>> only = new ArrayList<Map<String, Object>>();
                for (Map<String, Object> m : toList(r.body)) {
                    if (m.get("pull_request") != null) continue;      // issues 接口会混进 PR
                    only.add(m);
                }
                cb.ok(only, false);
            }
        });
    }

    /** 搜用户（搜索接口同为 items 包装） */
    public static void searchUsers(String kw, final ListCb cb) {
        String url = API + "/search/users?q=" + q(kw) + "&per_page=30";
        Http.get(url, tok(), 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(srItems(r.body), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /* ---------- v6.12.8：语言占比 / 收藏者与关注者 / 贡献日历 ---------- */

    /**
     * 仓库语言占比（GET /repos/{full}/languages，返回 {语言: 字节数}）。
     * 仓库详情里的 language 只有一个「主语言」，看不出「Java 73% + Kotlin 21%」这种分布。
     */
    public static void languages(String full, final ObjCb cb) {
        getObj(API + "/repos/" + full + "/languages", "langs:" + full, cb);
    }

    /** 收藏者（点星标的人）：GET /repos/{full}/stargazers，每页 100 */
    public static void stargazers(String full, int page, final ListCb cb) {
        getList(API + "/repos/" + full + "/stargazers?per_page=100&page=" + page,
                "stargz:" + full + ":" + page, 120000, cb);
    }

    /** 关注者（订阅动态 / watch 的人）：GET /repos/{full}/subscribers，每页 100 */
    public static void watchers(String full, int page, final ListCb cb) {
        getList(API + "/repos/" + full + "/subscribers?per_page=100&page=" + page,
                "subs:" + full + ":" + page, 120000, cb);
    }

    /**
     * 贡献日历（GraphQL contributionsCollection）。
     * REST 没有贡献日历接口，只有 GraphQL 有；老版 classic 令牌带全权限可直接调。
     * 缓存 10 分钟（日历一天才变一次，没必要每次进首页都打一枪）。
     */
    public static void contribCalendar(long ttlMs, final ObjCb cb) {
        final Store st = Store.get(com.macang.app.core.AppCtx.get());
        final String key = "contrib:cal";
        String cached = st.cache(key);
        long at = st.cacheAt(key);
        if (cached != null && cached.length() > 2) {
            final Map<String, Object> early = Json.obj(Json.parse(cached));
            if (early.size() > 0) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                    public void run() { cb.ok(early, true); }
                });
                if (System.currentTimeMillis() - at < ttlMs) return;   // 还新鲜就不重打
            }
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("query", "query{viewer{contributionsCollection{contributionCalendar{"
                + "totalContributions weeks{contributionDays{date contributionCount weekday}}}}}}");
        Http.post(API + "/graphql", tok(), Json.write(body), "application/json", new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (!r.ok()) { cb.fail(r.code, errText(r.code, r.msg())); return; }
                Map<String, Object> root = Json.obj(Json.parse(r.body));
                Map<String, Object> data = Json.obj(root.get("data"));
                if (data.size() == 0) {
                    // 令牌不支持 GraphQL / 被限流：如实失败，不编造格子
                    cb.fail(0, "GraphQL 没有返回数据（令牌可能不支持 GraphQL）");
                    return;
                }
                Map<String, Object> viewer = Json.obj(data.get("viewer"));
                Map<String, Object> col = Json.obj(viewer.get("contributionsCollection"));
                Map<String, Object> cal = Json.obj(col.get("contributionCalendar"));
                if (cal.size() == 0) { cb.fail(0, "贡献日历为空"); return; }
                st.putCache(key, Json.write(cal), System.currentTimeMillis());
                cb.ok(cal, false);
            }
        });
    }

    /* ---------- v6.12.9：问题筛选 / 问题搜索 / PR 评审 / 线程订阅 ---------- */

    /**
     * 问题列表带筛选（服务端过滤：labels 逗号分隔多标签、assignee 指派人、state）。
     * 原来列表只有 state 一档，想「只看 bug 标签且指派给我的」只能开网页版。
     */
    public static void issuesFiltered(String full, String state, String labels, String assignee,
                                     final int page, final ListCb cb) {
        String st2 = state == null || state.length() == 0 ? "open" : state;
        StringBuilder u = new StringBuilder(API + "/repos/" + full + "/issues?state=" + q(st2)
                + "&per_page=30&page=" + page + "&sort=updated");
        String lb = labels == null ? "" : labels.trim();
        if (lb.length() > 0) u.append("&labels=").append(q(lb));
        String as = assignee == null ? "" : assignee.trim();
        if (as.length() > 0) u.append("&assignee=").append(q(as));
        Http.get(u.toString(), tok(), 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (!r.ok()) { cb.fail(r.code, errText(r.code, r.msg())); return; }
                List<Map<String, Object>> only = new ArrayList<Map<String, Object>>();
                for (Map<String, Object> m : toList(r.body)) {
                    if (m.get("pull_request") != null) continue;      // issues 接口会混进 PR
                    only.add(m);
                }
                cb.ok(only, false);
            }
        });
    }

    /**
     * 关键词搜问题（GET /search/issues?q=repo:{full} is:issue 关键词）。
     * 注意：仓库问题列表接口不支持自由文本 q，只有搜索接口能按关键词过滤 —— 这是两条不同链路。
     */
    public static void searchIssues(String full, String kw, final int page, final ListCb cb) {
        String k = kw == null ? "" : kw.trim();
        String query = "repo:" + full + " is:issue" + (k.length() > 0 ? " " + k : "");
        String url = API + "/search/issues?q=" + q(query) + "&per_page=30&page=" + page
                + "&sort=updated&order=desc";
        Http.get(url, tok(), 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(srItems(r.body), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** PR 评审（GET /pulls/{n}/reviews）：谁批了、谁提了修改意见、谁只留了评论 */
    public static void pullReviews(String full, int num, final ListCb cb) {
        getList(API + "/repos/" + full + "/pulls/" + num + "/reviews?per_page=50",
                "prrev:" + full + ":" + num, 60000, cb);
    }

    /** 单条通知线程的订阅状态（GET /notifications/threads/{id}/subscription）：subscribed / ignored */
    public static void threadSubscription(String id, final Http.Cb cb) {
        Http.get(API + "/notifications/threads/" + q(id) + "/subscription", tok(), 20000, new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /** 设置线程订阅（PUT）：只改 ignored（静音）时不带 subscribed，避免把「取消订阅」又订回来 */
    public static void setThreadSubscription(String id, boolean ignored, final Http.Cb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("ignored", ignored);
        Http.req("PUT", API + "/notifications/threads/" + q(id) + "/subscription", tok(), Json.write(b),
                "application/vnd.github+json", 20000, new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /** 取消这条线程的订阅（DELETE /notifications/threads/{id}/subscription） */
    public static void deleteThreadSubscription(String id, final Http.Cb cb) {
        Http.req("DELETE", API + "/notifications/threads/" + q(id) + "/subscription", tok(), null,
                null, 20000, new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /* ---------- v6.12.12：通知线程「已完成」（GraphQL） / 各资源桶额度 ---------- */

    /**
     * 把通知线程标记为「已完成」（GraphQL markNotificationAsDone）。
     * REST 没有这个操作（只有 PATCH 标已读），所以只有这条路；任何异常都原样回报，不谎报成功。
     */
    public static void markThreadDone(String threadId, final Http.Cb cb) {
        String num = threadId == null ? "" : threadId.trim();
        if (num.length() == 0) { cb.done(emptyResp("没有线程 id")); return; }
        String gid;
        try {
            gid = "010:NotificationThread" + num;
            gid = android.util.Base64.encodeToString(gid.getBytes("UTF-8"), android.util.Base64.NO_WRAP);
        } catch (Throwable e) {
            cb.done(emptyResp("算 node id 失败：" + e));
            return;
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("query", "mutation{markNotificationAsDone(input:{id:\"" + gid + "\"}){clientMutationId}}");
        Http.post(API + "/graphql", tok(), Json.write(body), "application/json", new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (!r.ok()) { cb.done(r); return; }
                Map<String, Object> root = Json.obj(Json.parse(r.body));
                java.util.List<Object> errs = Json.arr(root.get("errors"));
                if (errs.size() > 0) {
                    // GraphQL 的错误是 200 + errors，不能当成功
                    Map<String, Object> e0 = Json.obj(errs.get(0));
                    Http.Resp bad = new Http.Resp();
                    bad.code = 0;
                    bad.err = "GraphQL：" + Json.str(e0, "message");
                    cb.done(bad);
                    return;
                }
                Map<String, Object> data = Json.obj(root.get("data"));
                if (data.size() == 0) {
                    Http.Resp bad = new Http.Resp();
                    bad.code = 0;
                    bad.err = "GraphQL 没有返回 data";
                    cb.done(bad);
                    return;
                }
                cb.done(r);
            }
        });
    }

    /* ---------- v6.12.21：GraphQL 通用入口 / 讨论区 / 团队 / Insights 统计 ---------- */

    /**
     * 通用 GraphQL 查询：**HTTP 200 + errors[] 也算失败**（GraphQL 的错误形态），
     * 所以这里显式判 errors 再判 data，不做「状态码 200 就当成功」的假设。
     */
    public static void gqlObj(String query, final ObjCb cb) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("query", query);
        Http.post(API + "/graphql", tok(), Json.write(body), "application/json", new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (!r.ok()) { cb.fail(r.code, errText(r.code, r.msg())); return; }
                Map<String, Object> root = Json.obj(Json.parse(r.body));
                java.util.List<Object> errs = Json.arr(root.get("errors"));
                if (errs.size() > 0) {
                    Map<String, Object> e0 = Json.obj(errs.get(0));
                    cb.fail(0, "GraphQL：" + Json.str(e0, "message"));
                    return;
                }
                Map<String, Object> data = Json.obj(root.get("data"));
                if (data.size() == 0) { cb.fail(0, "GraphQL 没有返回 data（令牌可能不支持 GraphQL）"); return; }
                cb.ok(data, false);
            }
        });
    }

    /** 讨论区分页（GraphQL 才给全部字段；REST 没有 discussions） */
    public static void discussions(String full, String cursor, final ListCb cb) {
        String[] o = full.split("/");
        String owner = o.length > 0 ? o[0] : full;
        String name = o.length > 1 ? o[1] : "";
        String after = cursor == null || cursor.length() == 0 ? "" : ",after:\"" + cursor + "\"";
        String query = "query{repository(owner:\"" + owner + "\",name:\"" + name + "\"){discussions("
                + "first:30" + after + ",orderBy:{field:UPDATED_AT,direction:DESC}){"
                + "pageInfo{hasNextPage endCursor} "
                + "nodes{number title updatedAt isAnswered url category{name} "
                + "comments{totalCount} author{login}}}}}";
        gqlObj(query, new ObjCb() {
            public void ok(Map<String, Object> data, boolean fromCache) {
                Map<String, Object> repo = Json.obj(Json.obj(data.get("repository")).get("discussions"));
                java.util.List<Map<String, Object>> out = new java.util.ArrayList<Map<String, Object>>();
                for (Object it : Json.arr(repo.get("nodes"))) {
                    Map<String, Object> m = Json.obj(it);
                    m.put("_hasNext", ((Map<String, Object>) Json.obj(repo.get("pageInfo"))).get("hasNextPage"));
                    m.put("_cursor", Json.obj(repo.get("pageInfo")).get("endCursor"));
                    out.add(m);
                }
                Map<String, Object> pi = Json.obj(repo.get("pageInfo"));
                if (out.size() > 0) {
                    // 把分页游标挂在最后一条上交给页面（ListCb 只回列表，没有 meta 位）
                    Map<String, Object> last = out.get(out.size() - 1);
                    last.put("_cursor", Json.str(pi, "endCursor"));
                    last.put("_hasNext", Json.str(pi, "hasNextPage"));
                }
                cb.ok(out, false);
            }

            public void fail(int code, String msg) { cb.fail(code, msg); }
        });
    }

    /** 讨论分类（筛选用；拿不到就当作没有分类，不编造） */
    public static void discussionCategories(String full, final ListCb cb) {
        String[] o = full.split("/");
        String query = "query{repository(owner:\"" + (o.length > 0 ? o[0] : "")
                + "\",name:\"" + (o.length > 1 ? o[1] : "") + "\"){discussionCategories(first:20){"
                + "nodes{name}}}}";
        gqlObj(query, new ObjCb() {
            public void ok(Map<String, Object> data, boolean fromCache) {
                Map<String, Object> repo = Json.obj(data.get("repository"));
                Map<String, Object> cats = Json.obj(repo.get("discussionCategories"));
                java.util.List<Map<String, Object>> out = new java.util.ArrayList<Map<String, Object>>();
                for (Object it : Json.arr(cats.get("nodes"))) out.add(Json.obj(it));
                cb.ok(out, false);
            }

            public void fail(int code, String msg) { cb.fail(code, msg); }
        });
    }

    /** 讨论详情（正文 + 前 30 条评论；回答标记也一并取） */
    public static void discussionDetail(String full, final int number, final ObjCb cb) {
        String[] o = full.split("/");
        String query = "query{repository(owner:\"" + (o.length > 0 ? o[0] : "")
                + "\",name:\"" + (o.length > 1 ? o[1] : "") + "\"){discussion(number:" + number + "){"
                + "number title url isAnswered createdAt bodyText "
                + "category{name} author{login} "
                + "comments(first:30){totalCount nodes{author{login} createdAt bodyText isAnswer}}}}}";
        gqlObj(query, new ObjCb() {
            public void ok(Map<String, Object> data, boolean fromCache) {
                Map<String, Object> repo = Json.obj(data.get("repository"));
                Map<String, Object> d = Json.obj(repo.get("discussion"));
                if (d.size() == 0) { cb.fail(0, "这条讨论取不到（可能已删除或编号不对）"); return; }
                cb.ok(d, false);
            }

            public void fail(int code, String msg) { cb.fail(code, msg); }
        });
    }

    /** 团队直接成员（REST /orgs/{org}/teams/{slug}/members） */
    public static void teamMembers(String org, String slug, int page, final ListCb cb) {
        getList(API + "/orgs/" + org + "/teams/" + slug + "/members?per_page=50&page=" + page,
                "team:" + org + ":" + slug + ":" + page, 60000, cb);
    }

    /**
     * Insights 统计（REST /stats/*）。注意：仓库统计首次请求会返回 202 且 body 为空 ——
     * GitHub 在后台算，几秒后再来就有了。这里如实把 202 当「还在算」，不当成零数据。
     */
    public static void repoStats(String full, String kind, final ObjCb cb) {
        Http.get(API + "/repos/" + full + "/stats/" + kind, tok(), 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.code == 202) { cb.fail(202, "GitHub 正在后台算统计，几秒后再点一次刷新"); return; }
                if (!r.ok()) { cb.fail(r.code, errText(r.code, r.msg())); return; }
                Object parsed = Json.parse(r.body);
                if (parsed == null) { cb.fail(0, "统计返回空（还在计算）"); return; }
                cb.ok(Json.obj(new java.util.LinkedHashMap<String, Object>() {{
                    put("raw", parsed);
                }}), false);
            }
        });
    }

    /* ---------- v6.12.22：包管理 / 安全告警 / Gist 编辑 / Release 编辑 / 全站代码搜索 ---------- */

    /**
     * 我的包（需要 read:packages 范围；没有就 403，页面要如实说）
     * v6.12.24（真机 v6.12.23 实测缺陷）：/user/packages 不带 package_type 会被 GitHub 直接拒
     * （422 The package_type parameter is required.），页面在任何账号上都是空页。
     * 这里按 GitHub 支持的六种类型逐个拉再合并去重。
     */
    private static final String[] PKG_TYPES = {"container", "npm", "maven", "nuget", "rubygems", "docker"};

    /** v6.12.25：包列表按类型分组 + 单类型失败隔离（某类 403/500 只在该组头标注，其它组照常出） */
    public interface PkgCb {
        void ok(java.util.LinkedHashMap<String, java.util.List<Map<String, Object>>> byType,
                java.util.LinkedHashMap<String, String> typeErr);
        void fail(int code, String msg);
    }

    public static void packagesByType(int page, final PkgCb cb) {
        fetchPkgTypes(page, 0, new java.util.LinkedHashMap<String, java.util.List<Map<String, Object>>>(),
                new java.util.LinkedHashMap<String, String>(), cb);
    }

    private static void fetchPkgTypes(final int page, final int idx,
                                      final java.util.LinkedHashMap<String, java.util.List<Map<String, Object>>> byType,
                                      final java.util.LinkedHashMap<String, String> errs,
                                      final PkgCb cb) {
        if (idx >= PKG_TYPES.length) {
            if (byType.isEmpty() && !errs.isEmpty()) {
                String k = errs.keySet().iterator().next();
                // code=0 约定：msg 已经是人话，上层别再套一层 errText
                cb.fail(0, errs.get(k));
                return;
            }
            cb.ok(byType, errs);
            return;
        }
        final String type = PKG_TYPES[idx];
        getList(API + "/user/packages?package_type=" + type + "&per_page=30&page=" + page,
                "pkgs:" + type + ":" + page, 60000, new ListCb() {
                    public void ok(List<Map<String, Object>> list, boolean fromCache) {
                        // 同 id 的包只留一次（先到的类型为准）
                        java.util.HashSet<String> seen = new java.util.HashSet<String>();
                        for (java.util.List<Map<String, Object>> v : byType.values())
                            for (Map<String, Object> m : v) seen.add(pkgKey(m));
                        java.util.List<Map<String, Object>> out = new java.util.ArrayList<Map<String, Object>>();
                        if (list != null) for (Map<String, Object> m : list) {
                            if (seen.add(pkgKey(m))) out.add(m);
                        }
                        if (!out.isEmpty()) byType.put(type, out);
                        fetchPkgTypes(page, idx + 1, byType, errs, cb);
                    }

                    public void fail(int code, String msg) {
                        // 404 = 该账号这一类型没有包（或该类型已停用），不算错
                        if (code != 404) errs.put(type, errText(code, msg));
                        fetchPkgTypes(page, idx + 1, byType, errs, cb);
                    }
                });
    }

    private static String pkgKey(Map<String, Object> m) {
        String k = String.valueOf(Json.str(m, "html_url"));
        if (k.length() == 0 || "null".equals(k)) k = Json.str(m, "name") + "|" + Json.str(m, "package_type");
        return k;
    }

    /** Dependabot 告警（/repos/{full}/dependabot/alerts，需 dependabot_alerts 权限） */
    public static void dependabotAlerts(String full, final ListCb cb) {
        getList(API + "/repos/" + full + "/dependabot/alerts?state=open&per_page=30",
                "dep:" + full, 30000, cb);
    }

    /** Secret scanning 告警（需 secret_scanning_alerts 权限） */
    public static void secretAlerts(String full, final ListCb cb) {
        getList(API + "/repos/" + full + "/secret-scanning/alerts?state=open&per_page=30",
                "sec:" + full, 30000, cb);
    }

    /** 改 Gist：描述 / 可见性 / 单个文件内容（PATCH /gists/{id}） */
    public static void patchGist(String id, String desc, Boolean pub, String fileName, String content,
                                 final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        if (desc != null) b.put("description", desc);
        if (pub != null) b.put("public", pub);
        if (fileName != null && fileName.length() > 0) {
            Map<String, Object> f = new LinkedHashMap<String, Object>();
            f.put("content", content == null ? "" : content);
            Map<String, Object> files = new LinkedHashMap<String, Object>();
            files.put(fileName, f);
            b.put("files", files);
        }
        Http.req("PATCH", API + "/gists/" + id, tok(), Json.write(b),
                "application/vnd.github+json", 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** 删 Gist（DELETE /gists/{id}，需 gist 范围；204 = 成功） */
    public static void deleteGist(String id, final Http.Cb cb) {
        Http.req("DELETE", API + "/gists/" + id, tok(), null, "application/vnd.github+json", 20000,
                new Http.Cb() {
                    public void done(Http.Resp r) { noteRate(r); cb.done(r); }
                });
    }

    /** 改 Release 的标题 / 说明 / 预发布（PATCH /releases/{id}；tag_name 也能改，但会动到引用，不在这里放开） */
    public static void patchRelease(String full, long id, String name, String body, Boolean prerelease,
                                    final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        if (name != null) b.put("name", name);
        if (body != null) b.put("body", body);
        if (prerelease != null) b.put("prerelease", prerelease);
        Http.req("PATCH", API + "/repos/" + full + "/releases/" + id, tok(), Json.write(b),
                "application/vnd.github+json", 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /**
     * v6.12.23：全站代码搜索加修饰符（`language:` / `path:`），与网页版语义一致。
     * 注意 GitHub 的代码索引**只覆盖默认分支**，且未索引的小仓库会直接 0 条 —— 这是服务端限制。
     */
    public static void searchCodeAll(String kw, String lang, String path, final ListCb cb) {
        String k = kw == null ? "" : kw.trim();
        String lg = lang == null ? "" : lang.trim();
        String pt = path == null ? "" : path.trim().replaceAll("^/+", "");
        String query = k + (lg.length() > 0 ? " language:" + lg : "") + (pt.length() > 0 ? " path:" + pt : "");
        Http.get(API + "/search/code?q=" + q(query) + "&per_page=30", tok(), 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(srItems(r.body), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /* ---------- v6.12.23：Projects v2 / SSH 公钥 / 代码搜索修饰符 ---------- */

    /** 仓库的 Projects v2（只有 GraphQL；REST 的 classic projects 已下线） */
    public static void projectsV2(String full, final ListCb cb) {
        String[] o = full.split("/");
        String query = "query{repository(owner:\"" + (o.length > 0 ? o[0] : "")
                + "\",name:\"" + (o.length > 1 ? o[1] : "") + "\"){projectsV2(first:20){"
                + "nodes{number title closed shortDescription updatedAt url}}}}";
        gqlObj(query, new ObjCb() {
            public void ok(Map<String, Object> data, boolean fromCache) {
                Map<String, Object> repo = Json.obj(data.get("repository"));
                Map<String, Object> pv = Json.obj(repo.get("projectsV2"));
                java.util.List<Map<String, Object>> out = new java.util.ArrayList<Map<String, Object>>();
                for (Object it : Json.arr(pv.get("nodes"))) out.add(Json.obj(it));
                cb.ok(out, false);
            }

            public void fail(int code, String msg) { cb.fail(code, msg); }
        });
    }

    /** 我的 SSH 公钥（只读；增删属账号安全写操作，不放开） */
    public static void sshKeys(final ListCb cb) {
        getList(API + "/user/keys?per_page=50", "sshkeys", 60000, cb);
    }

    private static Http.Resp emptyResp(String msg) {
        Http.Resp r = new Http.Resp();
        r.code = 0;
        r.err = msg;
        return r;
    }

    /** 各资源桶额度（/rate_limit 不打额度）：core / search / graphql 三条 */
    public static void rateBuckets(final ObjCb cb) {
        getObj(API + "/rate_limit", "rate:buckets", cb);
    }

    /* ---------- v6.12.11：Actions 运行语义（页面共用一份，不再各页各写） ---------- */

    /**
     * 最新一次运行（仓库页摘要卡用）：`/actions/runs?per_page=1`。
     * 仓库没跑过工作流时 total_count=0，workflow_runs 为空 —— 按「没有」处理，不当失败。
     */
    public static void latestRun(String full, final ObjCb cb) {
        getObj(API + "/repos/" + full + "/actions/runs?per_page=1", "run:" + full, cb);
    }

    /** 运行结论的中文说法（未跑完按状态说，不谎报成败） */
    public static String runVerdict(Map<String, Object> m) {
        String status = Json.str(m, "status");
        String conclusion = Json.str(m, "conclusion");
        if (!"completed".equals(status)) {
            return "in_progress".equals(status) ? "运行中" : ("queued".equals(status) ? "排队中" : status);
        }
        if ("success".equals(conclusion)) return "成功";
        if ("failure".equals(conclusion)) return "失败";
        if ("cancelled".equals(conclusion)) return "已取消";
        if ("skipped".equals(conclusion)) return "跳过";
        if ("timed_out".equals(conclusion)) return "超时";
        if ("action_required".equals(conclusion)) return "待处理";
        return conclusion.length() > 0 ? conclusion : "已完成";
    }

    /** 运行耗时（run_started_at → updated_at，秒级容错；取不到返回 0） */
    public static long runDurationMs(Map<String, Object> m) {
        String a = Json.str(m, "run_started_at");
        String b = Json.str(m, "updated_at");
        if (a.length() < 19 || b.length() < 19) return 0;
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss");
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            long t0 = f.parse(a.substring(0, 19)).getTime();
            long t1 = f.parse(b.substring(0, 19)).getTime();
            return Math.max(0, t1 - t0);
        } catch (Throwable e) {
            return 0;
        }
    }

    public static String durText(long ms) {
        if (ms <= 0) return "";
        if (ms < 60000) return (ms / 1000) + " 秒";
        return (ms / 60000) + " 分 " + ((ms % 60000) / 1000) + " 秒";
    }

    /** 结论 → 颜色档（success / fail / run），页面按这个挑主题色 */
    public static String runTone(Map<String, Object> m) {
        String c = Json.str(m, "conclusion");
        if ("success".equals(c)) return "success";
        if ("failure".equals(c) || "timed_out".equals(c)) return "fail";
        return "run";
    }

    /* ---------- v6.12.10：问题时间线 / 仓库级通知静音与退订 ---------- */

    /**
     * 问题 / 合并请求的时间线（GET /issues/{n}/timeline）：评论与事件按发生顺序混在一条流里。
     * 评论接口只给评论，看不到「什么时候被关的、谁加了标签、谁被指派」—— 这些都在 timeline 里。
     * 该接口曾需 preview 头，现在 GA，但加上不影响兼容。
     */
    public static void timeline(String full, int num, final int page, final ListCb cb) {
        String url = API + "/repos/" + full + "/issues/" + num + "/timeline?per_page=50&page=" + page;
        Http.req("GET", url, tok(), null, "application/vnd.github+json", 30000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(toList(r.body), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /**
     * 仓库级通知静音（PUT /repos/{full}/subscription，ignored=true/false）。
     * 注意与「订阅仓库动态」是同一接口的不同字段：subscribed 管订阅，ignored 管是否静音。
     */
    public static void muteRepo(String full, boolean ignored, final Http.Cb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("ignored", ignored);
        Http.req("PUT", API + "/repos/" + full + "/subscription", tok(), Json.write(b),
                "application/vnd.github+json", 20000, new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /** 退订整个仓库（DELETE /repos/{full}/subscription）：204 成功 / 404 本来就没订阅 */
    public static void unsubscribeRepo(String full, final Http.Cb cb) {
        Http.req("DELETE", API + "/repos/" + full + "/subscription", tok(), null, null, 20000,
                new Http.Cb() {
            public void done(Http.Resp r) { noteRate(r); cb.done(r); }
        });
    }

    /* ---- 接口额度：每收到响应就把 x-ratelimit-* 记下来，任何页面都能读 ---- */

    public static int rateRemain = -1, rateLimit = -1;
    public static long rateResetAt = 0;

    static void noteRate(Http.Resp r) {
        try {
            if (r == null || r.head == null) return;
            String rem = r.head.get("x-ratelimit-remaining");
            String lim = r.head.get("x-ratelimit-limit");
            String rst = r.head.get("x-ratelimit-reset");
            if (rem != null) rateRemain = Integer.parseInt(rem.trim());
            if (lim != null) rateLimit = Integer.parseInt(lim.trim());
            if (rst != null) rateResetAt = Long.parseLong(rst.trim()) * 1000L;
        } catch (Throwable ignored) { }
    }

    /**
     * v6.12.25：额度耗尽降级。
     * 剩余 0 且未到重置时刻时返回一句人话（带恢复时刻），否则返回 null。
     * 依据只来自服务器回的 x-ratelimit-* 头，不猜。
     */
    public static String rateExhaustedText() {
        // v6.12.26：调试开关打开时按「额度已耗尽」处理，用于在不烧真实额度的前提下
        // 验证降级分支（技术债 T20）。开关只由「我的 → 关于」连点 5 次解锁，默认关。
        if (mockRate()) return "API 额度已用尽（模拟 0/5000），" + hhmm(System.currentTimeMillis() + 5 * 60000L)
                + " 后恢复；这期间不出请求，恢复后点刷新即可";
        if (rateLimit < 0 || rateRemain > 0) return null;
        long d = rateResetAt - System.currentTimeMillis();
        if (rateResetAt <= 0 || d <= 0) return null;
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA);
        return "API 额度已用尽（" + rateRemain + "/" + rateLimit + "），" + f.format(new java.util.Date(rateResetAt))
                + " 后恢复；这期间不出请求，恢复后点刷新即可";
    }

    /** v6.12.26：调试用「模拟额度耗尽」开关（默认关） */
    public static boolean mockRate() {
        try {
            Store st = Store.get(com.macang.app.core.AppCtx.get());
            return st.b("macang-mock-rate", false) && st.b("macang-dev-unlocked", false);
        } catch (Throwable e) {
            return false;
        }
    }

    private static String hhmm(long ms) {
        return new java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA).format(new java.util.Date(ms));
    }

    /** 额度文案（我的页/关于页用） */
    public static String rateText() {
        if (mockRate()) return "0 / 5000（模拟耗尽）　·　" + hhmm(System.currentTimeMillis() + 5 * 60000L) + " 后重置";
        if (rateLimit < 0) return "还没请求过（进任意列表后就有数）";
        String t = rateRemain + " / " + rateLimit;
        long d = rateResetAt - System.currentTimeMillis();
        if (rateResetAt > 0 && d > 0) t += "　·　" + (d / 60000 + 1) + " 分钟后重置";
        return t;
    }

    /** 错误人话化：401/403/404/422/5xx 分别说清楚该干什么，不再把 GitHub 原文直接甩给用户 */
    public static String errText(int code, String msg) {
        String m = msg == null ? "" : msg;
        String low = m.toLowerCase();
        if (code == 429) return m.length() > 0 ? m : "请求过于频繁或额度已用尽，稍后再试";
        // v6.12.27（D8）：根本没令牌时别再说成「令牌失效」，直接说去登录（前置闸给的就是这个结论）
        if (code == 401) return noToken() ? noTokenText() : "令牌失效或未授权：去「我的 → 退出登录」换一个能用的令牌";
        if (code == 403) {
            // v6.12.27（D8）：匿名额度（60/h，按 IP）和令牌额度要分开说，别把「没登录」说成「额度用完」
            if (low.contains("unauthenticated") || low.contains("for this ip"))
                return "没带令牌，只能走匿名额度（60 次/小时，按 IP 算），已经用完了：填令牌后不受此限";
            if (low.contains("rate limit") || low.contains("abuse") || rateRemain == 0)
                return "接口额度用完了（每小时限次，等重置或换令牌）";
            return "没有权限做这个操作（令牌缺 scope，或该仓库你没写权限）";
        }
        if (code == 404) return "对象不存在或你无权访问";
        if (code == 422) return "参数被 GitHub 拒绝：" + m;
        if (code >= 500) return "GitHub 服务异常（HTTP " + code + "），稍后再试";
        if (code == 0) return "网络不通：" + (m.length() > 0 ? m : "检查连接后重试");
        return m.length() > 0 ? m : ("HTTP " + code);
    }

    /* ---------- 通用 ---------- */

    private static void getList(final String url, final String cacheKey, long ttl, final ListCb cb) {
        com.macang.app.core.Trace.noteReq(cacheKey);
        // v6.12.27（D8）：无令牌先给结论，不发匿名请求；缓存照旧可用
        if (noToken()) {
            later(new Runnable() { public void run() { cb.fail(401, noTokenText()); } });
            return;
        }
        // v6.12.25：额度已用尽且未到重置时刻，直接给结论，不再发一次注定 403 的请求
        final String exhausted = rateExhaustedText();
        if (exhausted != null) {
            later(new Runnable() { public void run() { cb.fail(429, exhausted); } });
            return;
        }
        final Store st = Store.get(com.macang.app.core.AppCtx.get());
        long at = st.cacheAt(cacheKey);
        String cached = st.cache(cacheKey);
        if (cached != null && cached.length() > 2) {
            final List<Map<String, Object>> early = toList(cached);
            if (early.size() > 0) {
                // 缓存秒开，随后仍刷新；异步投递，绝不在 build() 栈内同步回调
                new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                    public void run() { cb.ok(early, true); }
                });
            }
        }
        // v6.12.34：退避窗口内不发真请求（缓存已在上面秒开过，这里只决定要不要打网络）
        final long wait = backoffWaitMs(cacheKey);
        if (wait > 0) {
            final String msg = "这个接口刚连续失败，先不重试（约 " + ((wait + 999) / 1000) + " 秒后再试，点刷新可立即重来）";
            later(new Runnable() { public void run() { cb.fail(0, msg); } });
            return;
        }
        Http.get(url, tok(), ttl, new Http.Cb() {
            public void done(Http.Resp r) {
                if (r.ok()) {
                    backoffOk(cacheKey);
                    List<Map<String, Object>> l = toList(r.body);
                    st.putCache(cacheKey, r.body, System.currentTimeMillis());
                    cb.ok(l, false);
                } else {
                    backoffFail(cacheKey);
                    if (at == 0 || st.cache(cacheKey).length() < 3) cb.fail(r.code, r.msg());
                }
            }
        });
    }

    private static void getObj(final String url, final String cacheKey, final ObjCb cb) {
        com.macang.app.core.Trace.noteReq(cacheKey);
        if (noToken()) {
            later(new Runnable() { public void run() { cb.fail(401, noTokenText()); } });
            return;
        }
        final Store st = Store.get(com.macang.app.core.AppCtx.get());
        String cached = st.cache(cacheKey);
        if (cached != null && cached.length() > 2) {
            final Map<String, Object> m = Json.obj(Json.parse(cached));
            if (m.size() > 0) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                    public void run() { cb.ok(m, true); }
                });
            }
        }
        final long wait = backoffWaitMs(cacheKey);
        if (wait > 0) {
            final String msg = "这个接口刚连续失败，先不重试（约 " + ((wait + 999) / 1000) + " 秒后再试，点刷新可立即重来）";
            later(new Runnable() { public void run() { cb.fail(0, msg); } });
            return;
        }
        Http.get(url, tok(), 45000, new Http.Cb() {
            public void done(Http.Resp r) {
                if (r.ok()) {
                    backoffOk(cacheKey);
                    Map<String, Object> m = Json.obj(Json.parse(r.body));
                    st.putCache(cacheKey, r.body, System.currentTimeMillis());
                    cb.ok(m, false);
                } else {
                    backoffFail(cacheKey);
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

    // ================= v6.12.31：30 个网页跳转点原生化所需接口 =================

    /** 单次运行的作业与步骤（GET /repos/{full}/actions/runs/{id}/jobs） */
    public static void runJobs(String full, long runId, final ListCb cb) {
        getList(API + "/repos/" + full + "/actions/runs/" + runId + "/jobs?per_page=50",
                "runjobs:" + full + ":" + runId, 20000, cb);
    }

    /** 贡献者榜（GET /repos/{full}/contributors） */
    public static void contributors(String full, final ListCb cb) {
        getList(API + "/repos/" + full + "/contributors?per_page=30", "contrib:" + full, 120000, cb);
    }

    /** fork 列表（GET /repos/{full}/forks） */
    public static void forks(String full, final ListCb cb) {
        getList(API + "/repos/" + full + "/forks?per_page=30&sort=newest", "forks:" + full, 120000, cb);
    }

    /** 仓库协作者分页（GET /repos/{full}/collaborators?page=N） */
    public static void collaboratorsPaged(String full, int page, final ListCb cb) {
        getList(API + "/repos/" + full + "/collaborators?per_page=100&affiliation=all&page=" + page,
                "colsp:" + full + ":" + page, 60000, cb);
    }

    /** 组织成员分页（GET /orgs/{org}/members?page=N） */
    public static void orgMembersPaged(String org, int page, final ListCb cb) {
        getList(API + "/orgs/" + org + "/members?per_page=100&page=" + page,
                "orgmp:" + org + ":" + page, 60000, cb);
    }

    /** 新增公钥（POST /user/keys）—— 账号安全写操作，只在用户明确操作时调用 */
    public static void addSshKey(String title, String key, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("title", title);
        b.put("key", key);
        Http.req("POST", API + "/user/keys", tok(), Json.write(b), "application/vnd.github+json", 20000,
                new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** 删除公钥（DELETE /user/keys/{id}） */
    public static void deleteSshKey(long id, final Http.Cb cb) {
        Http.req("DELETE", API + "/user/keys/" + id, tok(), null, "application/vnd.github+json", 20000, cb);
    }

    /** 新建里程碑（POST /repos/{full}/milestones） */
    public static void createMilestone(String full, String title, String dueOn, String desc, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("title", title);
        b.put("state", "open");
        if (desc != null && desc.length() > 0) b.put("description", desc);
        if (dueOn != null && dueOn.length() >= 10) b.put("due_on", dueOn.substring(0, 10) + "T00:00:00Z");
        Http.req("POST", API + "/repos/" + full + "/milestones", tok(), Json.write(b),
                "application/vnd.github+json", 20000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** 改里程碑（PATCH /repos/{full}/milestones/{n}）：送什么改什么 */
    public static void patchMilestone(String full, int number, Map<String, Object> fields, final ObjCb cb) {
        Http.req("PATCH", API + "/repos/" + full + "/milestones/" + number, tok(), Json.write(fields),
                "application/vnd.github+json", 20000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** 删除仓库（DELETE /repos/{full}）—— 不可逆，页面必须二次确认 */
    public static void deleteRepo(String full, final Http.Cb cb) {
        Http.req("DELETE", API + "/repos/" + full, tok(), null, "application/vnd.github+json", 20000, cb);
    }

    /** 合并合并请求（PUT /repos/{full}/pulls/{n}/merge） */
    public static void mergePull(String full, int num, String method, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("merge_method", method == null || method.length() == 0 ? "merge" : method);
        Http.req("PUT", API + "/repos/" + full + "/pulls/" + num + "/merge", tok(), Json.write(b),
                "application/vnd.github+json", 20000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** 合并请求的行内评审意见（GET /pulls/{n}/comments） */
    public static void pullComments(String full, int num, final ListCb cb) {
        getList(API + "/repos/" + full + "/pulls/" + num + "/comments?per_page=50",
                "prc:" + full + ":" + num, 30000, cb);
    }

    /** 关闭 Dependabot 告警（PATCH /dependabot/alerts/{n}） */
    public static void dismissDependabot(String full, long num, String reason, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("state", "dismissed");
        b.put("dismissed_reason", reason == null || reason.length() == 0 ? "not_used" : reason);
        Http.req("PATCH", API + "/repos/" + full + "/dependabot/alerts/" + num, tok(), Json.write(b),
                "application/vnd.github+json", 20000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** 解决 Secret scanning 告警（PATCH /secret-scanning/alerts/{n}） */
    public static void resolveSecretAlert(String full, long num, String resolution, final ObjCb cb) {
        Map<String, Object> b = new LinkedHashMap<String, Object>();
        b.put("state", "resolved");
        b.put("resolution", resolution == null || resolution.length() == 0 ? "revoked" : resolution);
        Http.req("PATCH", API + "/repos/" + full + "/secret-scanning/alerts/" + num, tok(), Json.write(b),
                "application/vnd.github+json", 20000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
    }

    /** 改代码片段（PATCH /gists/{id}）—— 写操作，页面必须确认 */
    public static void patchGist(String id, Map<String, Object> fields, final ObjCb cb) {
        Http.req("PATCH", API + "/gists/" + id, tok(), Json.write(fields),
                "application/vnd.github+json", 20000, new Http.Cb() {
            public void done(Http.Resp r) {
                noteRate(r);
                if (r.ok()) cb.ok(Json.obj(Json.parse(r.body)), false);
                else cb.fail(r.code, errText(r.code, r.msg()));
            }
        });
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
