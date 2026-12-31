package com.macang.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import com.macang.app.core.Json;
import com.macang.app.core.Theme;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 贡献日历格视图（v6.12.8）。
 *
 * 定位到的缺陷：首页只有仓库列表，一年到底动了几天完全看不到 —— 想看贡献得开浏览器进网页版。
 * GitHub 的日历是 7 行（周日..周六）× N 列（周），每格按当日贡献数分 4 级。
 * REST 没有这个接口，数据来自 GraphQL contributionsCollection，这里只负责画格子。
 */
public class ContribGrid extends View {

    private final Theme th;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rr = new RectF();
    private final List<List<Map<String, Object>>> weeks = new ArrayList<List<Map<String, Object>>>();
    private int maxCount = 1;

    public ContribGrid(Context c, Theme th) {
        super(c);
        this.th = th;
    }

    /** cal：contributionCalendar 节点（totalContributions + weeks[].contributionDays[]） */
    public void setCalendar(Map<String, Object> cal) {
        weeks.clear();
        maxCount = 1;
        for (Object w : Json.arr(cal == null ? null : cal.get("weeks"))) {
            List<Map<String, Object>> ds = new ArrayList<Map<String, Object>>();
            for (Object d : Json.arr(Json.obj(w).get("contributionDays"))) {
                Map<String, Object> dm = Json.obj(d);
                ds.add(dm);
                int n = Json.i(dm, "contributionCount", 0);
                if (n > maxCount) maxCount = n;
            }
            if (ds.size() > 0) weeks.add(ds);
        }
        requestLayout();
        invalidate();
    }

    public boolean hasData() { return !weeks.isEmpty(); }

    private int cell() {
        int w = getWidth() - getPaddingLeft() - getPaddingRight();
        int cols = Math.max(1, weeks.size());
        int gap = Ui.dpi(getContext(), 3);
        int byW = (w - gap * (cols - 1)) / cols;
        int cap = Ui.dpi(getContext(), 14);      // 太宽会变成大方块，压到 14dp 封顶
        return Math.max(Ui.dpi(getContext(), 4), Math.min(byW, cap));
    }

    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int gap = Ui.dpi(getContext(), 3);
        int cs = Ui.dpi(getContext(), 14);
        int cols = Math.max(1, weeks.size());
        int byW = (w - getPaddingLeft() - getPaddingRight() - gap * (cols - 1)) / cols;
        cs = Math.max(Ui.dpi(getContext(), 4), Math.min(byW, cs));
        int h = cs * 7 + gap * 6 + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(w, resolveSize(h, hSpec));
    }

    protected void onDraw(Canvas cv) {
        if (weeks.isEmpty()) return;
        int cs = cell();
        int gap = Ui.dpi(getContext(), 3);
        int left = getPaddingLeft();
        int top = getPaddingTop();
        float rad = Math.max(1f, cs * 0.22f);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < weeks.size(); i++) {
            List<Map<String, Object>> ds = weeks.get(i);
            for (int j = 0; j < ds.size() && j < 7; j++) {
                int n = Json.i(ds.get(j), "contributionCount", 0);
                p.setColor(level(n));
                float x = left + i * (cs + gap);
                float y = top + j * (cs + gap);
                rr.set(x, y, x + cs, y + cs);
                cv.drawRoundRect(rr, rad, rad, p);
            }
        }
    }

    /** 0 次→淡线色；其余按当日数 / 峰值分三档，取强调色不同透明度（不引新色板） */
    private int level(int n) {
        if (n <= 0) return Ui.alpha(th.line(), th.dark() ? 110 : 130);
        int a = th.accent();
        double r = (double) n / (double) Math.max(1, maxCount);
        int al = r >= 0.66 ? 255 : (r >= 0.33 ? 175 : 110);
        return Ui.alpha(a, al);
    }
}
