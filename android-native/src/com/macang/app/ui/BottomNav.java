package com.macang.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import com.macang.app.core.Theme;

/**
 * 底部导航（Canvas 自绘）
 * 硬规则：等宽齐平，无凸起中心键，不用字母缩写当图标；选中项用强调色 + 文字加粗。
 */
public class BottomNav extends View {

    public interface OnTab { void onTab(int idx); }

    public static final String[] TABS = {"仓库", "云端", "热门", "发布", "我的"};
    public static final String[] KEYS = {"home", "cloud", "trend", "rel", "mine"};

    private final Theme th;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private int cur = 0;
    private float density = 1f;
    public OnTab onTab;

    public BottomNav(Context c) {
        super(c);
        th = new Theme(c);
        density = getResources().getDisplayMetrics().density;
        line.setStrokeWidth(Math.max(1f, density * 0.8f));
        setClickable(true);
        syncDesc();
    }

    /**
     * v6.12.25 无障碍第二轮：底部导航是 Canvas 自绘的单个 View，
     * 屏幕上明明有五个可见 tab，无障碍树/自动化工具里却只有一个没有名字的 View。
     * 这里把五个 tab 名与当前项拼成描述，切换时同步更新。
     */
    private void syncDesc() {
        StringBuilder b = new StringBuilder("底部导航：");
        for (int i = 0; i < TABS.length; i++) {
            if (i > 0) b.append("，");
            b.append(TABS[i]);
            if (i == cur) b.append("（当前）");
        }
        setContentDescription(b.toString());
    }

    public void setCurrent(int i) { cur = i; invalidate(); syncDesc(); }

    public int current() { return cur; }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), (int) (density * 54));
    }

    @Override
    protected void onDraw(Canvas cv) {
        float W = getWidth(), H = getHeight();
        cv.drawColor(th.card());
        line.setColor(th.line());
        cv.drawLine(0, 0, W, 0, line);

        float cell = W / TABS.length;
        float iconS = density * 20;
        for (int i = 0; i < TABS.length; i++) {
            boolean on = i == cur;
            int col = on ? th.accent() : th.faint();
            float cx = cell * i + cell / 2f;
            float cy = density * 22;
            drawIcon(cv, KEYS[i], cx, cy, iconS, col);

            Paint tp = Ui.paint(col, Ui.sp(getContext(), th.fontSp() - 5), on);
            float tw = tp.measureText(TABS[i]);
            cv.drawText(TABS[i], cx - tw / 2f, density * 46, tp);
            if (on) {
                p.setColor(th.accent());
                float dw = density * 12;
                cv.drawRoundRect(new RectF(cx - dw / 2, H - density * 3.2f, cx + dw / 2, H - density * 1.2f),
                        density * 1, density * 1, p);
            }
        }
    }

    private void drawIcon(Canvas cv, String key, float cx, float cy, float s, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(density * 1.9f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(col);
        float r = s * 0.42f;
        if ("home".equals(key)) {
            cv.drawCircle(cx, cy, r, p);
            cv.drawLine(cx - r, cy, cx + r, cy, p);
            path.reset();
            path.addOval(new RectF(cx - r * 0.45f, cy - r, cx + r * 0.45f, cy + r), Path.Direction.CW);
            cv.drawPath(path, p);
            cv.drawArc(new RectF(cx - r, cy - r, cx + r, cy + r), -50, 100, false, p);
            cv.drawArc(new RectF(cx - r, cy - r, cx + r, cy + r), 130, 100, false, p);
        } else if ("cloud".equals(key)) {
            path.reset();
            path.addArc(new RectF(cx - r * 1.15f, cy - r * 0.55f, cx - r * 0.05f, cy + r * 0.65f), 120, 240);
            path.addArc(new RectF(cx - r * 0.45f, cy - r * 1.15f, cx + r * 0.65f, cy - r * 0.05f), 160, 240);
            path.addArc(new RectF(cx + r * 0.02f, cy - r * 0.55f, cx + r * 1.12f, cy + r * 0.65f), 180, 180);
            path.addArc(new RectF(cx - r * 1.15f, cy - r * 0.05f, cx + r * 1.12f, cy + r * 1.05f), 0, 180);
            path.close();
            cv.drawPath(path, p);
        } else if ("trend".equals(key)) {
            // 热门 = 三根递增热度柱（不再画月牙/水滴，避免与顶栏主题月混淆）
            float bw = r * 0.30f;
            float bottom = cy + r * 1.02f;
            float[] tops = {cy + r * 0.10f, cy - r * 0.30f, cy - r * 0.72f};
            float[] cxq = {cx - r * 0.80f, cx, cx + r * 0.80f};
            for (int q = 0; q < 3; q++) {
                RectF rr = new RectF(cxq[q] - bw / 2f, tops[q], cxq[q] + bw / 2f, bottom);
                cv.drawRoundRect(rr, r * 0.12f, r * 0.12f, p);
            }
        } else if ("rel".equals(key)) {
            // 发布 = 吊牌（圆角方牌 + 左上打孔 + 右下小尾巴），与「热门」柱状图区分
            RectF tag = new RectF(cx - r * 0.95f, cy - r * 0.78f, cx + r * 0.95f, cy + r * 0.78f);
            cv.drawRoundRect(tag, r * 0.30f, r * 0.30f, p);
            cv.drawCircle(cx - r * 0.52f, cy, r * 0.17f, p);
            cv.drawLine(cx - r * 0.15f, cy - r * 0.34f, cx + r * 0.58f, cy - r * 0.34f, p);
            cv.drawLine(cx - r * 0.15f, cy + r * 0.02f, cx + r * 0.58f, cy + r * 0.02f, p);
        } else if ("mine".equals(key)) {
            cv.drawCircle(cx, cy - r * 0.42f, r * 0.42f, p);
            path.reset();
            path.addArc(new RectF(cx - r * 0.92f, cy + r * 0.05f, cx + r * 0.92f, cy + r * 1.85f), 180, 180);
            cv.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP) {
            int idx = (int) (e.getX() / (getWidth() / (float) TABS.length));
            idx = Math.max(0, Math.min(TABS.length - 1, idx));
            if (idx != cur) {
                cur = idx;
                invalidate();
                syncDesc();
                if (onTab != null) onTab.onTab(idx);
            }
            return true;
        }
        return true;
    }
}
