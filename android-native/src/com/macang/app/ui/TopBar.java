package com.macang.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import com.macang.app.core.Theme;

import java.util.ArrayList;
import java.util.List;

/**
 * 顶栏（Canvas 自绘）
 * 硬规则：标题与图标靠栏顶对齐；栏高按字号自适应；底部常驻一条分隔线；同级 tab 根页不显示返回箭头。
 */
public class TopBar extends View {

    public interface OnAct { void onAction(String key); }

    public interface OnBack { void onBack(); }

    private final Theme th;
    private String title = "";
    private String sub = "";
    private boolean back;
    private final List<String> acts = new ArrayList<String>();
    private final List<RectF> actRect = new ArrayList<RectF>();
    private final RectF backRect = new RectF();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private float density = 1f;

    public OnAct onAct;
    public OnBack onBack;

    public TopBar(Context c) {
        super(c);
        th = new Theme(c);
        density = getResources().getDisplayMetrics().density;
        line.setStrokeWidth(Math.max(1f, density * 0.8f));
        setClickable(true);
        syncDesc();
    }

    /**
     * v6.12.25 无障碍第二轮：顶栏同样是自绘单 View。
     * 把「标题 + 副标题 + 返回 + 右侧动作」拼成描述，屏幕阅读器与 uiautomator 都能读到。
     */
    private void syncDesc() {
        StringBuilder b = new StringBuilder();
        b.append(title.length() == 0 ? "顶栏" : title);
        if (sub != null && sub.length() > 0) b.append("，").append(sub);
        if (back) b.append("；可返回");
        if (!acts.isEmpty()) {
            b.append("；右侧动作：");
            for (int i = 0; i < acts.size(); i++) {
                if (i > 0) b.append("、");
                b.append(actLabel(acts.get(i)));
            }
        }
        setContentDescription(b.toString());
    }

    private static String actLabel(String key) {
        if ("refresh".equals(key)) return "刷新";
        if ("theme".equals(key)) return "主题";
        if ("more".equals(key)) return "更多";
        if ("share".equals(key)) return "分享";
        if ("search".equals(key)) return "搜索";
        return key;
    }

    // 有副标题时栏高会变，改文案必须重新量一次，否则副标题会被栏底裁掉（v6.7.0 修复）
    public void setTitle(String t) {
        String n = t == null ? "" : t;
        if (!n.equals(title)) { title = n; requestLayout(); }
        invalidate();
        syncDesc();
    }

    public void setSub(String s) {
        String n = s == null ? "" : s;
        if (!n.equals(sub)) { sub = n; requestLayout(); }
        invalidate();
        syncDesc();
    }

    public void setBack(boolean b) {
        if (b != back) { back = b; requestLayout(); }
        invalidate();
        syncDesc();
    }

    public TopBar act(String key) {
        if (!acts.contains(key)) acts.add(key);
        invalidate();
        syncDesc();
        return this;
    }

    public void clearActs() { acts.clear(); invalidate(); syncDesc(); }

    private int fillH() {
        float fs = Ui.sp(getContext(), th.fontSp() + 2);
        float extra = (sub != null && sub.length() > 0) ? Ui.sp(getContext(), th.fontSp()) * 1.2f : 0;
        return (int) (density * 10 + fs * 1.35f + extra + density * 10);
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), fillH() + (int) Math.max(1, density * 0.8f));
    }

    @Override
    protected void onDraw(Canvas cv) {
        float W = getWidth(), H = getHeight() - 1;
        cv.drawColor(th.dark() ? 0xFF0D1117 : 0xFFF6F8FA);

        float iconS = density * 20;
        float gap = density * 12;
        float top = density * 10;                     // 栏顶对齐起点
        float cy = top + iconS / 2f;

        float left = density * 14;
        if (back) {
            backRect.set(left - density * 6, cy - iconS / 2 - density * 4,
                    left + iconS + density * 6, cy + iconS / 2 + density * 4);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(density * 2.2f);
            p.setColor(th.text());
            p.setStrokeCap(Paint.Cap.ROUND);
            path.reset();
            float ax = left + iconS * 0.22f, ay = cy;
            path.moveTo(ax + iconS * 0.34f, ay - iconS * 0.34f);
            path.lineTo(ax, ay);
            path.lineTo(ax + iconS * 0.34f, ay + iconS * 0.34f);
            cv.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            left = backRect.right + gap * 0.4f;
        }

        // 右侧动作先量宽，给标题留空间
        actRect.clear();
        float rightX = W - density * 16;
        for (int i = acts.size() - 1; i >= 0; i--) {
            RectF r = new RectF(rightX - iconS - density * 10, cy - iconS / 2 - density * 6,
                    rightX, cy + iconS / 2 + density * 6);
            actRect.add(0, r);
            rightX = r.left - density * 2;
        }

        float titleMax = Math.max(density * 40, rightX - left - gap * 0.5f);
        Paint tp = Ui.paint(th.text(), Ui.sp(getContext(), th.fontSp() + 2), true);
        String t = Ui.ellipsize(tp, title, titleMax);
        float ty = Ui.baseline(tp, top, iconS);        // 与图标同带、靠顶对齐，不居中整栏
        cv.drawText(t, left, ty, tp);

        if (sub != null && sub.length() > 0) {
            Paint sp2 = Ui.paint(th.sub(), Ui.sp(getContext(), th.fontSp() - 3), false);
            cv.drawText(Ui.ellipsize(sp2, sub, titleMax), left, ty + Ui.sp(getContext(), th.fontSp()) * 1.15f, sp2);
        }

        for (int i = 0; i < acts.size(); i++) {
            drawIcon(cv, acts.get(i), actRect.get(i), iconS);
        }

        line.setColor(th.line());
        cv.drawLine(0, getHeight() - 1, W, getHeight() - 1, line);
    }

    private void drawIcon(Canvas cv, String key, RectF r, float s) {
        float cx = r.centerX(), cy = r.centerY();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(density * 2f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(th.text());
        if ("search".equals(key)) {
            cv.drawCircle(cx - s * 0.06f, cy - s * 0.06f, s * 0.30f, p);
            cv.drawLine(cx + s * 0.16f, cy + s * 0.16f, cx + s * 0.32f, cy + s * 0.32f, p);
        } else if ("theme".equals(key)) {
            RectF o = new RectF(cx - s * 0.34f, cy - s * 0.34f, cx + s * 0.34f, cy + s * 0.34f);
            RectF o2 = new RectF(cx - s * 0.02f, cy - s * 0.46f, cx + s * 0.62f, cy + s * 0.18f);
            path.reset();
            path.addOval(o, Path.Direction.CW);
            path.addOval(o2, Path.Direction.CW);
            path.setFillType(Path.FillType.EVEN_ODD);     // 月牙：挖掉右侧，不再叠色块
            p.setStyle(Paint.Style.FILL);
            p.setColor(th.text());
            cv.drawPath(path, p);
            path.setFillType(Path.FillType.WINDING);
        } else if ("add".equals(key)) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(th.accent());
            cv.drawCircle(cx, cy, s * 0.62f, p);
            p.setColor(0xFFFFFFFF);
            p.setStrokeWidth(density * 2f);
            cv.drawLine(cx - s * 0.2f, cy, cx + s * 0.2f, cy, p);
            cv.drawLine(cx, cy - s * 0.2f, cx, cy + s * 0.2f, p);
        } else if ("refresh".equals(key)) {
            RectF arc = new RectF(cx - s * 0.30f, cy - s * 0.30f, cx + s * 0.30f, cy + s * 0.30f);
            path.reset();
            path.addArc(arc, -40, 280);
            cv.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(cx + s * 0.28f, cy - s * 0.16f, density * 2.4f, p);
        } else if ("more".equals(key)) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(th.text());
            for (int k = -1; k <= 1; k++) cv.drawCircle(cx + k * s * 0.26f, cy, density * 2.1f, p);
        } else if ("close".equals(key)) {
            p.setStyle(Paint.Style.STROKE);
            p.setColor(th.text());
            p.setStrokeWidth(density * 2f);
            cv.drawLine(cx - s * 0.24f, cy - s * 0.24f, cx + s * 0.24f, cy + s * 0.24f, p);
            cv.drawLine(cx + s * 0.24f, cy - s * 0.24f, cx - s * 0.24f, cy + s * 0.24f, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP) {
            float x = e.getX(), y = e.getY();
            if (back && backRect.contains(x, y)) {
                if (onBack != null) onBack.onBack();
                return true;
            }
            for (int i = 0; i < acts.size(); i++) {
                if (i < actRect.size() && actRect.get(i).contains(x, y)) {
                    if (onAct != null) onAct.onAction(acts.get(i));
                    return true;
                }
            }
        }
        return true;
    }
}
