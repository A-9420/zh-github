package com.macang.app.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 本地置顶 / 收藏（v6.12.14）。
 *
 * 定位到的缺陷：仓库里的文件、议题、合并请求三个列表都只能按接口顺序（或名字）排，
 * 常看的那个 README、那条跟踪 issue、那个还没合的 PR 每次都要翻。GitHub 侧没有「列表置顶」这种概念，
 * 网页版靠浏览器书签解决——原生版没有书签，就在本机记一份：按类型存一组 id，列表渲染时置顶的排最前。
 *
 * 硬约束：
 * - 只存本机 SharedPreferences，不上传、不同步；
 * - id 口径由调用方定（文件=仓库内路径，议题/PR=仓库全名#编号），这里不做语义解析；
 * - 自绘行没有长按，所以列表页用显式的「置顶管理」开关切换点击语义，而不是偷偷改点击行为。
 */
public final class Pin {

    public static final String FILE = "file";
    public static final String ISSUE = "issue";
    public static final String PULL = "pull";

    private static String key(String kind) { return "mc-pin-" + kind; }

    /** 某类的置顶 id 列表（按置顶先后，先置顶的在前） */
    public static List<String> list(String kind) {
        List<String> out = new ArrayList<String>();
        try {
            String raw = Store.get(AppCtx.get()).s(key(kind), "");
            if (raw != null && raw.length() > 0) {
                for (String one : raw.split("\n")) {
                    String t = one.trim();
                    if (t.length() > 0 && !out.contains(t)) out.add(t);
                }
            }
        } catch (Throwable ignored) { }
        return out;
    }

    public static boolean has(String kind, String id) {
        if (id == null || id.length() == 0) return false;
        return list(kind).contains(id);
    }

    /** 置顶 / 取消置顶，返回操作后是否处于置顶态 */
    public static boolean toggle(String kind, String id) {
        if (id == null || id.length() == 0) return false;
        List<String> cur = list(kind);
        boolean on;
        if (cur.contains(id)) { cur.remove(id); on = false; }
        else { cur.add(id); on = true; }
        save(kind, cur);
        return on;
    }

    public static int count(String kind) { return list(kind).size(); }

    public static void clear(String kind) { save(kind, new ArrayList<String>()); }

    private static void save(String kind, List<String> ids) {
        try {
            StringBuilder b = new StringBuilder();
            for (String s : ids) b.append(s).append('\n');
            Store.get(AppCtx.get()).set(key(kind), b.toString());
        } catch (Throwable ignored) { }
    }

    /**
     * 稳定排序：置顶项按置顶顺序排在前，其余保持原顺序。
     * 不给「未置顶项」重排——用户在这个列表里认的是原顺序，重排会让人找不到东西。
     */
    public static <T> List<T> reorder(final String kind, List<T> src, IdOf<T> idOf) {
        List<String> pins = list(kind);
        if (pins.isEmpty()) return src;
        List<T> out = new ArrayList<T>();
        for (String pid : pins) {
            for (T t : src) {
                if (pid.equals(idOf.id(t)) && !out.contains(t)) { out.add(t); break; }
            }
        }
        for (T t : src) if (!out.contains(t)) out.add(t);
        return out;
    }

    public interface IdOf<T> { String id(T t); }
}
