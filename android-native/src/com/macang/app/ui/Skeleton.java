package com.macang.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.LinearLayout;

import com.macang.app.core.Theme;

/**
 * v6.12.34：骨架屏（Skeleton）。
 *
 * 为什么要有：首次进页面时数据还没回来，原来只有一行「正在取…」的小字，整页大片空白，
 * 用户体感是「卡住了」。骨架屏先把结构画出来（列表行 / 卡片 / 正文行），数据到了就地换成真内容，
 * 视觉上是「页面已经在了，内容在填」，不是「页面还没来」。
 *
 * 口径：
 * - 只在「第一次取数、手里一条数据都没有」时出现（busy && 列表为空）；
 * - 不是 spinner，不阻塞操作，不含动画以外的副作用；
 * - 颜色只用主题的 faint/line 两档，跟随深浅色；
 * - 一律由页面在 build() 里同步添加，不自己发请求、不持有 Context 之外的引用。
 */
public final class Skeleton {

    private Skeleton() { }

    /** 列表骨架：rows 行，每行「方块图标 + 两条短条」，贴近仓库/问题列表的行结构 */
    public static View list(Context c, Theme th, int rows) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 14), Ui.dpi(c, 10), Ui.dpi(c, 14), Ui.dpi(c, 10));
        for (int i = 0; i < rows; i++) {
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, Ui.dpi(c, 8), 0, Ui.dpi(c, 8));
            bar(row, c, th, 34, 34, 6, 0.55f);                 // 图标块
            LinearLayout mid = new LinearLayout(c);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setPadding(Ui.dpi(c, 10), 0, Ui.dpi(c, 10), 0);
            bar(mid, c, th, -1, 13, 4, 0.8f);                   // 标题条（整行宽）
            bar(mid, c, th, -1, 10, 3, 0.45f);                  // 副标题条
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
            bar(row, c, th, 42, 10, 3, 0.4f);                   // 右侧数字/标签条
            col.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        col.setTag("skeleton");
        sonar(col, 0.35f, 1f);
        return col;
    }

    /** 卡片骨架：rows 张卡片，每张「标题条 + 两行正文条」，用于详情页（仓库总览 / 运行详情） */
    public static View cards(Context c, Theme th, int rows) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 10));
        for (int i = 0; i < rows; i++) {
            LinearLayout card = new LinearLayout(c);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.round(th.card(), 12, th.line(), 1, c));
            card.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 12), Ui.dpi(c, 12), Ui.dpi(c, 12));
            bar(card, c, th, (int) (c.getResources().getDisplayMetrics().widthPixels * 0.42f), 13, 4, 0.8f);
            bar(card, c, th, -1, 10, 3, 0.45f);
            bar(card, c, th, (int) (c.getResources().getDisplayMetrics().widthPixels * 0.62f), 10, 3, 0.35f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dpi(c, 10);
            col.addView(card, lp);
        }
        col.setTag("skeleton");
        sonar(col, 0.35f, 1f);
        return col;
    }

    /** 正文骨架：lines 行文字条，用于 README / 差异 / 长文（宽度交替，避免像条形码） */
    public static View lines(Context c, Theme th, int lines) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 14), Ui.dpi(c, 12), Ui.dpi(c, 14), Ui.dpi(c, 12));
        int w = c.getResources().getDisplayMetrics().widthPixels;
        int[] ratios = {100, 88, 95, 72, 100, 64, 90, 80};
        for (int i = 0; i < lines; i++) {
            int pct = ratios[i % ratios.length];
            bar(col, c, th, (int) (w * pct / 100f), 10, 3, 0.5f);
        }
        col.setTag("skeleton");
        sonar(col, 0.35f, 1f);
        return col;
    }

    /** 一根灰条：widthDp 传 -1 表示撑满 */
    private static void bar(LinearLayout parent, Context c, Theme th, int widthDp, int hDp, int radDp, float a) {
        SkeletonBar b = new SkeletonBar(c, th, Ui.dpi(c, radDp), a);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                widthDp < 0 ? -1 : Ui.dpi(c, widthDp), Ui.dpi(c, hDp));
        lp.bottomMargin = Ui.dpi(c, hDp >= 12 ? 8 : 6);
        parent.addView(b, lp);
    }

    /** 整块「呼吸」：alpha 在 lo→hi 之间来回，速度慢，不抢注意力 */
    private static void sonar(View v, float lo, float hi) {
        try {
            ValueAnimator a = ValueAnimator.ofFloat(lo, hi);
            a.setDuration(900);
            a.setRepeatMode(ValueAnimator.REVERSE);
            a.setRepeatCount(ValueAnimator.INFINITE);
            a.setInterpolator(new LinearInterpolator());
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                public void onAnimationUpdate(ValueAnimator an) {
                    v.setAlpha(((Float) an.getAnimatedValue()).floatValue());
                }
            });
            a.start();
        } catch (Throwable ignored) {
            // 动画失败不影响骨架本身显示
        }
    }

    /** 单根灰条：圆角矩形，颜色取主题 faint 与 line 的混合，深浅色都看得见 */
    static final class SkeletonBar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final int fill;
        private final float rad;

        SkeletonBar(Context c, Theme th, float radPx, float tone) {
            super(c);
            rad = radPx;
            int base = th.dark() ? th.line() : th.line();
            fill = Ui.alpha(base, th.dark() ? 210 : 160);
            p.setColor(fill);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            setAlpha(tone);
        }

        @Override protected void onDraw(Canvas cv) {
            r.set(0, 0, getWidth(), getHeight());
            cv.drawRoundRect(r, rad, rad, p);
        }
    }
}
