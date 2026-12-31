package com.macang.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import com.macang.app.core.Theme;

/**
 * 离线横幅（v6.12.2）。
 *
 * 定位到的缺陷：断网时每个页面各自起请求、各自报红字（「取仓库失败：网络不通」「取问题失败：网络不通」…），
 * 说法还不一样，用户无法判断到底是网断了还是接口坏了，也没有统一的重试入口。
 * 宿主在顶栏下挂这一条：断网就显示，点一下统一重试；联网就自动收起（不留空条占位）。
 */
public class NetBanner extends View {

    public interface OnRetry { void onRetry(); }

    public OnRetry onRetry;
    private final Theme th;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String text = "网络没连上 · 点这里重试";
    private boolean pressed = false;

    public NetBanner(Context c) {
        super(c);
        th = new Theme(c);
        setClickable(true);
    }

    public void setText(String s) { text = s == null ? "" : s; invalidate(); }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Ui.dpi(getContext(), 34));
    }

    @Override
    protected void onDraw(Canvas cv) {
        float W = getWidth(), H = getHeight();
        int warn = 0xFF9A6700;                             // 琥珀：提示不是报错，不用红
        cv.drawColor(Ui.alpha(pressed ? 0xFFBF8700 : warn, pressed ? 40 : 26));
        Paint tp = Ui.paint(warn, Ui.sp(getContext(), th.fontSp() - 2), false);
        cv.drawText(Ui.ellipsize(tp, text, W - Ui.dp(getContext(), 32)), Ui.dp(getContext(), 16),
                Ui.baseline(tp, 0, H), tp);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) { pressed = true; invalidate(); return true; }
        if (e.getAction() == MotionEvent.ACTION_CANCEL) { pressed = false; invalidate(); return true; }
        if (e.getAction() == MotionEvent.ACTION_UP) {
            pressed = false; invalidate();
            if (onRetry != null) onRetry.onRetry();
            return true;
        }
        return true;
    }
}
