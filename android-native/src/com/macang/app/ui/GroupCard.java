package com.macang.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;

import com.macang.app.core.Theme;

/**
 * 分组卡片：分组头（标题 + 计数 + 可选操作键）+ 行容器。
 * 硬规则：分组头的「展开/收起」是独立 44dp 热区，绝不能与危险操作贴在一起（点展开弹归档的根因）。
 */
public class GroupCard extends LinearLayout {

    public interface OnHead { void onHead(int action); }   // action: 0=展开/收起 1=信息

    public final GroupHead head;
    public final LinearLayout body;
    private final Theme th;

    public GroupCard(Context c) {
        super(c);
        th = new Theme(c);
        setOrientation(VERTICAL);
        setBackground(Ui.round(th.card(), 12, th.line(), 0.8f, c));
        setClipToPadding(false);

        head = new GroupHead(c);
        addView(head, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, Ui.dpi(c, th.rowH())));

        body = new LinearLayout(c);
        body.setOrientation(VERTICAL);
        addView(body, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    public GroupCard title(String t, int count, boolean withToggle, boolean expanded) {
        head.title = t;
        head.count = count;
        head.toggle = withToggle;
        head.expanded = expanded;
        head.invalidate();
        return this;
    }

    public GroupCard collapsed(boolean collapsed) {
        body.setVisibility(collapsed ? View.GONE : View.VISIBLE);
        head.expanded = !collapsed;
        head.invalidate();
        return this;
    }

    public GroupCard add(RowItem r) {
        int n = body.getChildCount();
        if (n > 0) {
            View prev = body.getChildAt(n - 1);
            if (prev instanceof RowItem) { ((RowItem) prev).divider = true; prev.invalidate(); }
        }
        r.divider = false;                 // 新末行先不画线，下一次 add 时补上
        body.addView(r, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return this;
    }

    public void clearRows() { body.removeAllViews(); }

    public int rowCount() { return body.getChildCount(); }

    public static class GroupHead extends View {
        public String title = "";
        public int count = -1;
        public boolean toggle = false;
        public boolean expanded = false;
        public boolean info = false;
        public OnHead onHead;

        private final Theme th;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private float density = 1f;
        public final android.graphics.RectF toggleRect = new android.graphics.RectF();
        public final android.graphics.RectF infoRect = new android.graphics.RectF();
        private boolean pressed = false;

        public GroupHead(Context c) {
            super(c);
            th = new Theme(c);
            density = getResources().getDisplayMetrics().density;
            setClickable(true);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float W = getWidth(), H = getHeight();
            cv.drawColor(pressed ? Ui.alpha(th.text(), 10) : th.card());

            Paint tp = Ui.paint(th.text(), Ui.sp(getContext(), th.fontSp()), true);
            String label = count >= 0 ? title + "（" + count + "）" : title;
            float ty = Ui.baseline(tp, 0, H);
            cv.drawText(Ui.ellipsize(tp, label, W - density * 130), density * 16, ty, tp);

            float tw = tp.measureText(label);
            if (info) {
                float cx = density * 16 + Math.min(tw, W - density * 130) + density * 10;
                infoRect.set(cx - density * 9, H / 2f - density * 9, cx + density * 9, H / 2f + density * 9);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(density * 1.4f);
                p.setColor(th.faint());
                cv.drawCircle(cx, H / 2f, density * 7, p);
                Paint ip = Ui.paint(th.faint(), Ui.sp(getContext(), 9), true);
                cv.drawText("i", cx - ip.measureText("i") / 2f, Ui.baseline(ip, H / 2f - density * 7, density * 14), ip);
                p.setStyle(Paint.Style.FILL);
            }

            if (toggle) {
                float bw = density * 62, bh = density * 28;
                toggleRect.set(W - density * 16 - bw, (H - bh) / 2f, W - density * 16, (H + bh) / 2f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(density * 1.1f);
                p.setColor(th.line());
                cv.drawRoundRect(toggleRect, density * 8, density * 8, p);
                p.setStyle(Paint.Style.FILL);
                Paint bp = Ui.paint(th.text(), Ui.sp(getContext(), th.fontSp() - 3), false);
                String bl = expanded ? "收起" : "展开";
                float triW = density * 9;
                float blW = bp.measureText(bl);
                float startX = toggleRect.centerX() - (blW + triW + density * 4) / 2f;
                cv.drawText(bl, startX, Ui.baseline(bp, toggleRect.top, toggleRect.height()), bp);
                // 三角：文字右侧；收起朝下（提示可展开），展开朝上
                p.setColor(th.faint());
                float cx = toggleRect.centerX() - (blW + triW + density * 4) / 2f + blW + density * 4 + triW / 2f;
                float cy = toggleRect.centerY();
                path.reset();
                if (expanded) {
                    path.moveTo(cx - density * 3.5f, cy + density * 2f);
                    path.lineTo(cx + density * 3.5f, cy + density * 2f);
                    path.lineTo(cx, cy - density * 2.5f);
                } else {
                    path.moveTo(cx - density * 3.5f, cy - density * 2f);
                    path.lineTo(cx + density * 3.5f, cy - density * 2f);
                    path.lineTo(cx, cy + density * 2.5f);
                }
                path.close();
                cv.drawPath(path, p);
            }

            p.setColor(th.line());
            p.setStrokeWidth(Math.max(1f, density * 0.8f));
            cv.drawLine(0, H - 1, W, H - 1, p);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) { pressed = true; invalidate(); return true; }
            if (e.getAction() == MotionEvent.ACTION_CANCEL) { pressed = false; invalidate(); return true; }
            if (e.getAction() == MotionEvent.ACTION_UP) {
                pressed = false; invalidate();
                if (onHead == null) return true;
                // 分组头整行都是展开/收起热区：任何位置、任何落点都必须响应（不依赖小胶囊命中）
                if (info && infoRect.contains(e.getX(), e.getY())) { onHead.onHead(1); return true; }
                onHead.onHead(0);
                return true;
            }
            return true;
        }
    }

    /** 小标题（如「操作」），左右缩进与卡片对齐 */
    public static View section(Context c, String text) {
        final Theme t = new Theme(c);
        return new View(c) {
            @Override
            protected void onDraw(Canvas cv) {
                Paint p = Ui.paint(t.faint(), Ui.sp(c, t.fontSp() - 3), false);
                cv.drawText(text, Ui.dp(c, 16), Ui.baseline(p, 0, getHeight()), p);
            }
            @Override
            protected void onMeasure(int w, int h) {
                setMeasuredDimension(MeasureSpec.getSize(w), (int) (Ui.dp(c, 22) + Ui.sp(c, t.fontSp())));
            }
        };
    }

    public static LinearLayout spacer(Context c, float dpH) {
        LinearLayout v = new LinearLayout(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, Ui.dpi(c, dpH)));
        return v;
    }
}
