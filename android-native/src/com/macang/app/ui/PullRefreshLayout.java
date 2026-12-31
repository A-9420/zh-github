package com.macang.app.ui;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * 页面下拉刷新容器（v6.12.4）。
 *
 * 定位到的缺陷：全 App 只有顶栏右上那个 ⟳ 能刷新，单手拿手机时够不到；
 * 而且用户对「列表页」的默认预期是往下拉一下就该重取 —— 现在下拉只会在 ScrollView 顶部弹一下回弹，
 * 什么都不会发生。
 *
 * 实现要点（避免误伤点击）：
 * 1) 只在「内容已经滚到顶」时才开始算下拉，免得翻长列表时误触；
 * 2) 位移超过阈值（默认 64dp）才 onInterceptTouchEvent 抢事件，之前一律保持子 View 正常点击；
 * 3) 抢到后不再把 ACTION_UP 转发给子 View，抬手只触发一次刷新，绝不会顺带点开某一行。
 */
public class PullRefreshLayout extends FrameLayout {

    public interface OnPull { void onPull(); }

    public OnPull onPull;
    private final float density;
    private final float thresholdPx;
    private float downY = -1;
    private boolean armed = false;      // 已判定为下拉手势
    private View scrollable;

    public PullRefreshLayout(Context c) {
        super(c);
        density = getResources().getDisplayMetrics().density;
        thresholdPx = 64f * density;
    }

    /** 找内容里第一个可滚动（ScrollView / ListView）子 View，用于判断是否已在顶部 */
    private boolean atTop() {
        if (scrollable == null || scrollable.getParent() == null) scrollable = findScrollable(this);
        if (scrollable == null) return true;                       // 无滚动容器 → 视为可下拉
        if (scrollable instanceof android.widget.ScrollView) {
            return ((android.widget.ScrollView) scrollable).getScrollY() <= 0;
        }
        return !scrollable.canScrollVertically(-1);
    }

    private View findScrollable(ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View ch = g.getChildAt(i);
            if (ch instanceof android.widget.ScrollView) return ch;
            if (ch instanceof ViewGroup) {
                View inner = findScrollable((ViewGroup) ch);
                if (inner != null) return inner;
            }
        }
        return null;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (onPull == null) return false;
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                downY = e.getY();
                armed = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                if (downY < 0) return false;
                float dy = e.getY() - downY;
                if (!armed && dy > thresholdPx && atTop()) {
                    armed = true;                    // 从这里开始由本容器接管，子 View 不会再收到事件
                    return true;
                }
                return false;
            case MotionEvent.ACTION_CANCEL:
                downY = -1;
                armed = false;
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
            boolean fire = armed && e.getAction() == MotionEvent.ACTION_UP;
            armed = false;
            downY = -1;
            if (fire && onPull != null) onPull.onPull();
            return true;
        }
        return true;
    }
}
