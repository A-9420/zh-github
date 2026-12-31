package com.macang.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import com.macang.app.core.Theme;

import java.util.ArrayList;
import java.util.List;

/**
 * v6.12.31：横向条形图（零三方依赖）。
 *
 * 用途：Insights 的语言占比、贡献者提交数。只用 Canvas 画，不做动画、不做手势，
 * 每根条固定 26dp 高 + 8dp 间距，标签左对齐、数值右对齐，超长文字按宽度截断。
 */
public class BarsView extends View {

    private final Theme th;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rr = new RectF();
    private final List<String> labels = new ArrayList<String>();
    private final List<float[]> values = new ArrayList<float[]>();
    private float max = 1f;

    public BarsView(Context c, Theme th) {
        super(c);
        this.th = th;
    }

    /** label + value（可再带一个 0..1 的颜色索引） */
    public void setData(List<String> ls, List<Float> vs) {
        labels.clear();
        values.clear();
        max = 1f;
        for (int i = 0; i < ls.size() && i < vs.size(); i++) {
            labels.add(ls.get(i));
            float v = vs.get(i);
            values.add(new float[]{v});
            if (v > max) max = v;
        }
        requestLayout();
        invalidate();
    }

    public boolean hasData() { return !labels.isEmpty(); }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int rowH = Ui.dpi(getContext(), 26) + Ui.dpi(getContext(), 10);
        int h = Math.max(Ui.dpi(getContext(), 8), labels.size() * rowH + Ui.dpi(getContext(), 4));
        setMeasuredDimension(w <= 0 ? Ui.dpi(getContext(), 320) : w, h);
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth();
        float padL = Ui.dpi(getContext(), 2), padR = Ui.dpi(getContext(), 2);
        float rowH = Ui.dpi(getContext(), 26), gap = Ui.dpi(getContext(), 10);
        p.setTextSize(Ui.sp(getContext(), 12));
        for (int i = 0; i < labels.size(); i++) {
            float top = i * (rowH + gap) + gap / 2f;
            String lab = labels.get(i);
            p.setColor(th.text());
            String shown = Ui.ellipsize(p, lab, w * 0.5f);
            cv.drawText(shown, padL, Ui.baseline(p, top, rowH), p);

            float barLeft = padL;
            float barRight = w - padR;
            rr.set(barLeft, top + rowH - Ui.dpi(getContext(), 6), barRight, top + rowH);
            p.setColor(th.line());
            cv.drawRoundRect(rr, Ui.dp(getContext(), 3), Ui.dp(getContext(), 3), p);

            float ratio = Math.max(0.02f, values.get(i)[0] / max);
            rr.right = barLeft + (barRight - barLeft) * ratio;
            p.setColor(th.accent());
            cv.drawRoundRect(rr, Ui.dp(getContext(), 3), Ui.dp(getContext(), 3), p);

            p.setColor(th.sub());
            String num = Ui.num((int) values.get(i)[0]);
            float nw = p.measureText(num);
            cv.drawText(num, w - padR - nw, Ui.baseline(p, top, rowH), p);
        }
    }
}
