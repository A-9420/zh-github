package com.macang.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;

/** 统一尺寸/基线/圆角/文本工具。硬规则：所有垂直居中文字用 FontMetrics 算基线，禁止手填 y 偏移。 */
public final class Ui {

    public static float dp(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    public static int dpi(Context c, float v) {
        return Math.round(dp(c, v));
    }

    public static float sp(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, c.getResources().getDisplayMetrics());
    }

    /** 在 [top, top+h] 区间里垂直居中文字所需的基线 y */
    public static float baseline(Paint p, float top, float h) {
        Paint.FontMetrics fm = p.getFontMetrics();
        return top + h / 2f - (fm.ascent + fm.descent) / 2f;
    }

    /** 在 [top, top+h] 区间里按字顶/字底留白居中（副标题用） */
    public static float baselineTop(Paint p, float top, float h) {
        Paint.FontMetrics fm = p.getFontMetrics();
        return top + h / 2f - (fm.top + fm.bottom) / 2f;
    }

    public static Paint paint(int color, float sizePx, boolean bold) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setTextSize(sizePx);
        p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        return p;
    }

    /** 按宽度截断加省略号 */
    public static String ellipsize(Paint p, String s, float maxW) {
        if (s == null) return "";
        if (p.measureText(s) <= maxW) return s;
        String el = "…";
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (p.measureText(s.substring(0, mid)) + p.measureText(el) <= maxW) lo = mid; else hi = mid - 1;
        }
        return s.substring(0, lo) + el;
    }

    public static GradientDrawable round(int fill, float radiusDp, int stroke, float strokeDp, Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) d.setStroke(Math.max(1, dpi(c, strokeDp)), stroke);
        return d;
    }

    public static GradientDrawable round(int fill, float radiusDp, Context c) {
        return round(fill, radiusDp, 0, 0, c);
    }

    public static GradientDrawable pill(int fill, float radiusDp, int stroke, float strokeDp, Context c) {
        GradientDrawable d = round(fill, radiusDp, stroke, strokeDp, c);
        return d;
    }

    /** 画圆角矩形背景（底色 + 可选描边） */
    public static void bgRect(Canvas cv, RectF r, float radPx, int fill, int stroke, float strokeW, Paint p) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill);
        cv.drawRoundRect(r, radPx, radPx, p);
        if (stroke != 0 && strokeW > 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(strokeW);
            p.setColor(stroke);
            cv.drawRoundRect(r, radPx, radPx, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    /** 给 View 套一层内边距（不覆盖外层 margin） */
    public static void pad(View v, int l, int t, int r, int b) {
        v.setPadding(l, t, r, b);
    }

    public static ViewGroup.LayoutParams lp(int w, int h) {
        return new ViewGroup.LayoutParams(w, h);
    }

    public static int alpha(int color, int a) {
        return (color & 0x00FFFFFF) | ((a & 0xFF) << 24);
    }

    /** 十六进制色（#RRGGBB / #AARRGGBB），失败回退 */
    public static int color(String hex, int def) {
        try { return Color.parseColor(hex); } catch (Throwable e) { return def; }
    }

    public static String num(int n) {
        if (n >= 10000) return String.format(java.util.Locale.US, "%.1fw", n / 10000.0);
        if (n >= 1000) return String.format(java.util.Locale.US, "%.1fk", n / 1000.0);
        return String.valueOf(n);
    }

    /** 统一滚动容器：关掉滚动条与过滚动阴影，界面不允许出现系统滚动条残影 */
    public static android.widget.ScrollView scroll(android.content.Context c) {
        android.widget.ScrollView s = new android.widget.ScrollView(c);
        s.setVerticalScrollBarEnabled(false);
        s.setHorizontalScrollBarEnabled(false);
        s.setScrollBarStyle(android.view.View.SCROLLBARS_INSIDE_OVERLAY);
        s.setOverScrollMode(android.view.View.OVER_SCROLL_NEVER);
        return s;
    }

    /** 表单输入框：卡片底 + 分隔线描边，占位色用 faint，墨色跟随主题（不自造光照效果） */
    public static android.widget.EditText edit(Context c, com.macang.app.core.Theme th, String hint) {
        android.widget.EditText e = new android.widget.EditText(c);
        e.setTextSize(th.fontSp());
        e.setTextColor(th.text());
        e.setHintTextColor(th.faint());
        e.setHint(hint);
        e.setBackground(round(th.card(), 10, th.line(), 0.8f, c));
        e.setPadding(dpi(c, 12), dpi(c, 10), dpi(c, 10), dpi(c, 10));
        e.setSingleLine(true);
        return e;
    }

    /** 表单多行输入框 */
    public static android.widget.EditText editMulti(Context c, com.macang.app.core.Theme th, String hint, int lines) {
        android.widget.EditText e = edit(c, th, hint);
        e.setSingleLine(false);
        e.setMinLines(lines);
        e.setGravity(android.view.Gravity.TOP | android.view.Gravity.LEFT);
        return e;
    }

    /** 主按钮：强调色实底 + 白字，高度 48dp（不做描边二态，避免与行卡片混淆） */
    public static android.widget.TextView button(Context c, com.macang.app.core.Theme th, String text) {
        android.widget.TextView b = new android.widget.TextView(c);
        b.setText(text);
        b.setTextSize(th.fontSp());
        b.setTextColor(0xFFFFFFFF);
        b.setGravity(android.view.Gravity.CENTER);
        b.setBackground(round(th.accent(), 10, c));
        b.setPadding(dpi(c, 12), dpi(c, 14), dpi(c, 12), dpi(c, 14));
        b.setClickable(true);
        return b;
    }

    /** 小标题（表单分组用） */
    public static android.widget.TextView label(Context c, com.macang.app.core.Theme th, String text) {
        android.widget.TextView t = new android.widget.TextView(c);
        t.setText(text);
        t.setTextSize(th.fontSp() - 3);
        t.setTextColor(th.faint());
        t.setPadding(dpi(c, 6), dpi(c, 10), dpi(c, 6), dpi(c, 6));
        return t;
    }
}
