package com.macang.app.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 本机草稿箱（v6.12.14 之前不存在，v6.12.16 补上）。
 *
 * 定位到的缺陷：写了一半的评论、写了一半的议题正文，只要切页或杀进程就没了。
 * 原生回复框只在内存里存 `draft` 字段，重建界面还能救回来，一旦退出页面就彻底丢。
 * 更糟的是断网时点发送失败，用户辛苦写的几百字直接留在输入框里，一转身就没了。
 *
 * 做法：每条草稿一行，存在本机 SharedPreferences（键 `mc-drafts`），
 * 格式 `kind|key|标题|正文`，正文里的换行用 \\n 转义。只在本机，不上传。
 */
public final class Drafts {

    public static final String COMMENT = "comment";   // 议题/PR 评论
    public static final String ISSUE = "issue";       // 新建议题
    private static final String KEY = "mc-drafts";

    /** 一条草稿 */
    public static final class D {
        public String kind = "";
        public String key = "";       // comment: full#num；issue: full
        public String title = "";
        public String body = "";
        public long at = 0;

        public String label() {
            if (COMMENT.equals(kind)) return "评论 · " + key;
            if (ISSUE.equals(kind)) return "新议题 · " + key;
            return kind + " · " + key;
        }
    }

    /** 保存 / 覆盖同 kind+key 的草稿；正文为空则删除（不攒垃圾） */
    public static synchronized void save(String kind, String key, String title, String body) {
        if (key == null || key.length() == 0) return;
        List<D> all = list();
        for (int i = all.size() - 1; i >= 0; i--) {
            D d = all.get(i);
            if (kind.equals(d.kind) && key.equals(d.key)) all.remove(i);
        }
        if (body != null && body.trim().length() > 0) {
            D d = new D();
            d.kind = kind;
            d.key = key;
            d.title = title == null ? "" : title;
            d.body = body;
            d.at = System.currentTimeMillis();
            all.add(0, d);
        }
        persist(all);
    }

    public static synchronized void remove(String kind, String key) {
        List<D> all = list();
        for (int i = all.size() - 1; i >= 0; i--) {
            if (kind.equals(all.get(i).kind) && key.equals(all.get(i).key)) all.remove(i);
        }
        persist(all);
    }

    public static synchronized D get(String kind, String key) {
        for (D d : list()) if (kind.equals(d.kind) && key.equals(d.key)) return d;
        return null;
    }

    public static synchronized int count() { return list().size(); }

    public static synchronized void clear() { persist(new ArrayList<D>()); }

    /** 解析全文。字段用 | 分隔，正文里的换行与 | 都做了转义，避免再引 JSON 依赖 */
    public static synchronized List<D> list() {
        List<D> out = new ArrayList<D>();
        try {
            String raw = Store.get(AppCtx.get()).s(KEY, "");
            if (raw == null || raw.length() == 0) return out;
            for (String one : raw.split("\n")) {
                if (one.length() == 0) continue;
                String[] f = one.split("\\|", -1);
                if (f.length < 5) continue;
                D d = new D();
                d.kind = f[0];
                d.key = f[1];
                d.title = unesc(f[2]);
                d.body = unesc(f[3]);
                try { d.at = Long.parseLong(f[4]); } catch (Throwable e) { d.at = 0; }
                out.add(d);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    private static void persist(List<D> all) {
        try {
            StringBuilder b = new StringBuilder();
            for (D d : all) {
                b.append(d.kind).append('|').append(d.key).append('|')
                        .append(esc(d.title)).append('|').append(esc(d.body)).append('|')
                        .append(d.at).append('\n');
            }
            Store.get(AppCtx.get()).set(KEY, b.toString());
        } catch (Throwable ignored) { }
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "").replace("|", "\\p");
    }

    private static String unesc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < s.length()) {
                char n = s.charAt(i + 1);
                if (n == 'n') { b.append('\n'); i++; continue; }
                if (n == 'p') { b.append('|'); i++; continue; }
                if (n == '\\') { b.append('\\'); i++; continue; }
            }
            b.append(ch);
        }
        return b.toString();
    }
}
