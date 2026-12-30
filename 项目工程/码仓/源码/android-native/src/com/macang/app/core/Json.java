package com.macang.app.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 极简 JSON：只做 GitHub REST 用得到的部分，零第三方依赖。 */
public final class Json {

    private final String s;
    private int i;

    private Json(String s) { this.s = s; this.i = 0; }

    public static Object parse(String text) {
        Json p = new Json(text == null ? "" : text);
        p.ws();
        Object v = p.value();
        p.ws();
        return v;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<String, Object>();
    }

    @SuppressWarnings("unchecked")
    public static List<Object> arr(Object o) {
        return o instanceof List ? (List<Object>) o : new ArrayList<Object>();
    }

    /** 安全取字符串，缺失/null 返回 def */
    public static String str(Object o, String key, String def) {
        Object v = obj(o).get(key);
        return v == null ? def : String.valueOf(v);
    }

    public static String str(Object o, String key) { return str(o, key, ""); }

    public static int i(Object o, String key, int def) {
        Object v = obj(o).get(key);
        if (v instanceof Double) return (int) ((Double) v).doubleValue();
        if (v instanceof Long) return ((Long) v).intValue();
        try { return Integer.parseInt(String.valueOf(v)); } catch (Exception e) { return def; }
    }

    public static long l(Object o, String key, long def) {
        Object v = obj(o).get(key);
        if (v instanceof Double) return (long) ((Double) v).doubleValue();
        if (v instanceof Long) return (Long) v;
        try { return Long.parseLong(String.valueOf(v)); } catch (Exception e) { return def; }
    }

    public static boolean bool(Object o, String key, boolean def) {
        Object v = obj(o).get(key);
        if (v instanceof Boolean) return (Boolean) v;
        return def;
    }

    private void ws() {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t') i++; else break;
        }
    }

    private Object value() {
        if (i >= s.length()) return null;
        char c = s.charAt(i);
        if (c == '{') return object();
        if (c == '[') return array();
        if (c == '"') return string();
        if (c == 't') { i += 4; return Boolean.TRUE; }
        if (c == 'f') { i += 5; return Boolean.FALSE; }
        if (c == 'n') { i += 4; return null; }
        return number();
    }

    private Map<String, Object> object() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        i++; // {
        ws();
        if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
        while (i < s.length()) {
            ws();
            String k = string();
            ws();
            if (i < s.length() && s.charAt(i) == ':') i++;
            ws();
            Object v = value();
            m.put(k, v);
            ws();
            if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
            if (i < s.length() && s.charAt(i) == '}') { i++; break; }
            if (i >= s.length()) break;
            i++;
        }
        return m;
    }

    private List<Object> array() {
        List<Object> l = new ArrayList<Object>();
        i++; // [
        ws();
        if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
        while (i < s.length()) {
            ws();
            l.add(value());
            ws();
            if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
            if (i < s.length() && s.charAt(i) == ']') { i++; break; }
            if (i >= s.length()) break;
            i++;
        }
        return l;
    }

    private String string() {
        StringBuilder b = new StringBuilder();
        if (i < s.length() && s.charAt(i) == '"') i++;
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '"') break;
            if (c == '\\' && i < s.length()) {
                char e = s.charAt(i++);
                switch (e) {
                    case 'n': b.append('\n'); break;
                    case 't': b.append('\t'); break;
                    case 'r': b.append('\r'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case 'u':
                        if (i + 4 <= s.length()) {
                            try { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); } catch (Exception ex) { }
                            i += 4;
                        }
                        break;
                    default: b.append(e);
                }
            } else b.append(c);
        }
        return b.toString();
    }

    private Object number() {
        int st = i;
        while (i < s.length()) {
            char c = s.charAt(i);
            if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') i++; else break;
        }
        String t = s.substring(st, i);
        try {
            if (t.indexOf('.') < 0 && t.indexOf('e') < 0 && t.indexOf('E') < 0) return Long.parseLong(t);
            return Double.parseDouble(t);
        } catch (Exception e) {
            return null;
        }
    }

    /** 把 Map/Iterable/String/Number/Boolean 序列化成 JSON（写请求体用） */
    public static String write(Object o) {
        StringBuilder b = new StringBuilder();
        writeTo(b, o);
        return b.toString();
    }

    private static void writeTo(StringBuilder b, Object o) {
        if (o == null) { b.append("null"); return; }
        if (o instanceof String) { b.append(q((String) o)); return; }
        if (o instanceof Boolean || o instanceof Number) { b.append(String.valueOf(o)); return; }
        if (o instanceof Map) {
            b.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) {
                if (!first) b.append(',');
                first = false;
                b.append(q(String.valueOf(e.getKey()))).append(':');
                writeTo(b, e.getValue());
            }
            b.append('}');
            return;
        }
        if (o instanceof Iterable) {
            b.append('[');
            boolean first = true;
            for (Object it : (Iterable<?>) o) {
                if (!first) b.append(',');
                first = false;
                writeTo(b, it);
            }
            b.append(']');
            return;
        }
        b.append(q(String.valueOf(o)));
    }

    /** 字符串转义（写请求体用） */
    public static String q(String v) {
        if (v == null) return "\"\"";
        StringBuilder b = new StringBuilder("\"");
        for (int k = 0; k < v.length(); k++) {
            char c = v.charAt(k);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
            }
        }
        return b.append('"').toString();
    }
}
