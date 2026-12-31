package com.macang.app.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;

/**
 * 主题引擎（原生）
 * 键名与 H5 版 storage-schema 对齐：macang-theme / -accent / -density / -fs / -mono / -wrap。
 * 铁律：底色被调亮时墨色自动转深（对比度自适应），否则用户调亮底色后整屏文字看不见。
 */
public final class Theme {

    public static final String PREF = "macang_native_kv";

    /** 6 套配色（与 H5 的 AC: 预设一一对应，值按 H5 取） */
    private static final String[][] PRESET = {
            // key,     accent,    亮底?, 卡片亮, 线
            {"绿", "FF1A7F37"},
            {"蓝", "FF0969DA"},
            {"紫", "FF8250DF"},
            {"橙", "FFBC4C00"},
            {"青", "FF1B7C83"},
            {"玫", "FFBF3989"},
    };
    public static final String[] ACCENT_NAMES = {"绿", "蓝", "紫", "橙", "青", "玫"};

    private final SharedPreferences sp;
    private final Context ctx;

    public Theme(Context c) {
        ctx = c;
        sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** light / dark / auto（v6.12.13 补 auto：跟随系统夜间模式） */
    public String mode() {
        String v = sp.getString("macang-theme", "light");
        if ("dark".equals(v) || "auto".equals(v)) return v;
        return "light";
    }

    /** 系统当前是否夜间模式（auto 档据此定深浅） */
    public boolean systemNight() {
        try {
            int ui = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return ui == Configuration.UI_MODE_NIGHT_YES;
        } catch (Throwable e) {
            return false;
        }
    }

    public String modeLabel() {
        String m = mode();
        if ("auto".equals(m)) return "跟随系统（" + (systemNight() ? "当前夜" : "当前日") + "）";
        return "dark".equals(m) ? "深色" : "浅色";
    }

    public void setMode(String m) { sp.edit().putString("macang-theme", m).apply(); }

    public boolean dark() {
        String m = mode();
        if ("dark".equals(m)) return true;
        if ("auto".equals(m)) return systemNight();
        return false;
    }

    public int accentIdx() {
        return Math.max(0, Math.min(ACCENT_NAMES.length - 1, sp.getInt("macang-accent-idx", 0)));
    }

    public void setAccentIdx(int i) { sp.edit().putInt("macang-accent-idx", Math.max(0, i)).apply(); }

    /** 任意预设强调色（设置页色板要用真实色绘制，不能统一白点） */
    public static int accentColorOf(int i) {
        int k = Math.max(0, Math.min(PRESET.length - 1, i));
        return Color.parseColor("#" + PRESET[k][1]);
    }

    public int accent() { return accentColorOf(accentIdx()); }

    public String accentHex() { return "#" + PRESET[accentIdx()][1]; }

    /** 底 */
    public int bg() { return dark() ? 0xFF0D1117 : 0xFFF6F8FA; }
    /** 卡片 / 列表底 */
    public int card() { return dark() ? 0xFF161B22 : 0xFFFFFFFF; }
    /** 分隔线 */
    public int line() { return dark() ? 0xFF30363D : 0xFFD0D7DE; }
    /** 主墨色 */
    public int text() { return dark() ? 0xFFE6EDF3 : 0xFF1F2328; }
    /** 次墨色 */
    public int sub() { return dark() ? 0xFF8B949E : 0xFF656D76; }
    /** 分组标题等极淡字 */
    public int faint() { return dark() ? 0xFF6E7681 : 0xFF8C959F; }

    /** 危险/失败文案色（v6.12.0：错误提示不再用正文墨色，一眼能区分） */
    public int danger() { return dark() ? 0xFFF85149 : 0xFFD1242F; }

    /** 成功/通过文案色 */
    public int ok_() { return dark() ? 0xFF3FB950 : 0xFF1A7F37; }
    /** 选中态底（浅色强调） */
    public int accentSoft() {
        int a = accent();
        return (a & 0x00FFFFFF) | (dark() ? 0x33000000 : 0x14000000);
    }

    /** 行高密度 1.0 标准；0 紧凑 / 1 标准 / 2 宽松 */
    public int density() { return Math.max(0, Math.min(2, sp.getInt("macang-density", 1))); }

    public void setDensity(int d) { sp.edit().putInt("macang-density", d).apply(); }

    public int rowH() {
        int d = density();
        return d == 0 ? 44 : (d == 2 ? 60 : 52);   // dp
    }

    /** 正文字号 sp：13 / 15 / 17 */
    public int fontSp() {
        int f = sp.getInt("macang-fs", 1);
        return f == 0 ? 13 : (f == 2 ? 17 : 15);
    }

    public void setFontIdx(int f) { sp.edit().putInt("macang-fs", Math.max(0, Math.min(2, f))).apply(); }

    public int fontIdx() { return Math.max(0, Math.min(2, sp.getInt("macang-fs", 1))); }

    public boolean mono() { return sp.getBoolean("macang-mono", false); }
    public void setMono(boolean b) { sp.edit().putBoolean("macang-mono", b).apply(); }

    public boolean wrap() { return sp.getBoolean("macang-wrap", true); }
    public void setWrap(boolean b) { sp.edit().putBoolean("macang-wrap", b).apply(); }

    /** 每次主题变更 +1，页面据此判断要不要重建 */
    public int rev() { return sp.getInt("macang-native-rev", 0) + 1; }
    public void bump() { sp.edit().putInt("macang-native-rev", rev()).apply(); }
}
