package com.macang.app.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 补丁（unified diff）解析（v6.12.10）。
 *
 * GitHub 的 `/pulls/{n}/files` 与 `/commits/{sha}` 每个文件都带 `patch` 字段，内容是一段 unified diff。
 * 原生不做 diff 着色，但 hunk 头 `@@ -a,b +c,d @@` 本身就是**定位信息**（改动在原文第几行到第几行、
 * 映射到新文件第几行），这在「这个改动到底动了哪块」上比整段 diff 更有用。
 *
 * 只解析 hunk 头，不解析内容；二进制文件 / 超大改动（GitHub 不下发 patch）由调用方判空串处理。
 */
public final class Patch {

    /**
     * 从 patch 里抽 hunk 头，翻译成「原第 a 起 b 行 → 新第 c 起 d 行 · +x -y」。
     *
     * @param max 最多返回多少条（<=0 表示不限）
     */
    public static List<String> hunks(String patch, int max) {
        List<String> out = new ArrayList<String>();
        if (patch == null || patch.length() == 0) return out;
        String[] ls = patch.split("\n");
        for (int i = 0; i < ls.length; i++) {
            if (max > 0 && out.size() >= max) break;
            String ln = ls[i];
            if (!ln.startsWith("@@")) continue;
            int oa = -1, ob = 1, na = -1, nb = 1;
            try {
                int end = ln.lastIndexOf("@@");
                String core = ln.substring(2, end > 0 ? end : ln.length());
                for (String part : core.trim().split(" ")) {
                    if (part.length() < 2) continue;
                    if (part.charAt(0) == '-') {
                        String[] ab = part.substring(1).split(",");
                        oa = Integer.parseInt(ab[0].trim());
                        ob = ab.length > 1 ? Integer.parseInt(ab[1].trim()) : 1;
                    } else if (part.charAt(0) == '+') {
                        String[] ab = part.substring(1).split(",");
                        na = Integer.parseInt(ab[0].trim());
                        nb = ab.length > 1 ? Integer.parseInt(ab[1].trim()) : 1;
                    }
                }
            } catch (Throwable e) {
                continue;       // 头残缺就跳过这一处，不因一处脏数据整页崩
            }
            if (oa <= 0 || na <= 0) continue;
            int plus = 0, minus = 0;
            for (int j = i + 1; j < ls.length; j++) {
                String d = ls[j];
                if (d.startsWith("@@")) break;
                if (d.startsWith("+")) plus++;
                else if (d.startsWith("-")) minus++;
            }
            out.add("原第 " + oa + " 起 " + ob + " 行　→　新第 " + na + " 起 " + nb
                    + " 行　·　+" + plus + " -" + minus);
        }
        return out;
    }

    /** 一处改动 = 一个 @@ 头（二进制/过大时返回 0） */
    public static int count(String patch) {
        return hunks(patch, Integer.MAX_VALUE).size();
    }
}
