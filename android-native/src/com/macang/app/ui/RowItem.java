package com.macang.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import com.macang.app.core.Theme;

/**
 * 列表行（Canvas 自绘）
 * 硬规则：整行热区、最小 44dp；副标题两行截断；危险操作不得与其它动作挤在同一行。
 */
public class RowItem extends View {

    public interface OnRow { void onRow(RowItem r); }

    private final Theme th;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float density = 1f;

    public String emoji = "";       // 兼容旧调用：仍按文本绘制
    public String icon = "";        // v6.1.0：统一线稿图标键（LineIcon），优先于 emoji
    public int iconColor = 0;       // 0=跟随主墨色；非 0 时按该色绘制（色板/危险项用）
    public int emojiColor = 0;      // 0=跟随主墨色；非 0 时按该色绘制图标字形（色板圆点用）
    public String title = "";
    public String sub = "";
    public String right = "";         // 右侧文本（如「展开」「12」）
    public boolean arrow = true;      // 右侧箭头
    public boolean divider = true;
    public boolean danger = false;
    public Object tag;
    public OnRow onRow;

    /**
     * v6.12.26 无障碍第三轮：给每行一个「角色」。
     * v6.12.24 只是把标题/副标题/右值串成流水句，读屏念出来分不清这行是能点的链接、
     * 是个开关、还是纯信息。角色只影响朗读前缀，不改视觉。
     */
    public String role = "";          // link / button / toggle / info / expand；空=按行自身推断
    public boolean toggleOn = false;  // role=toggle 时的开关状态

    private boolean pressed = false;
    private int lines = 2;

    public RowItem(Context c) {
        super(c);
        th = new Theme(c);
        density = getResources().getDisplayMetrics().density;
        setClickable(true);
    }

    public RowItem set(String emoji, String title, String sub) {
        this.emoji = emoji == null ? "" : emoji;
        this.title = title == null ? "" : title;
        this.sub = sub == null ? "" : sub;
        // v6.12.24：整行是 Canvas 自绘，控件树里只有一个空 View ——
        // TalkBack 读不出来、uiautomator 也取不到行（真机 20 多条路由 dump 全是 0 个文本节点）。
        // 把标题/副标题/右值拼成 contentDescription，无障碍与自动化各取所需。
        applyDesc();
        invalidate();
        return this;
    }

    /** 推断角色：没显式指定时按行自身形态判断（能点的是链接，不能点的是信息） */
    private String roleOf() {
        if (role != null && role.length() > 0) return role;
        if (onRow == null && arrow == false) return "info";
        if (onRow == null && arrow) return "expand";
        return "link";
    }

    private String roleWord() {
        String r = roleOf();
        if ("button".equals(r)) return "按钮";
        if ("toggle".equals(r)) return toggleOn ? "开关，已开" : "开关，已关";
        if ("info".equals(r)) return "";
        if ("expand".equals(r)) return "可展开";
        return "链接";
    }

    /** 供 set() / right 变更后统一刷新无障碍描述 */
    public void applyDesc() {
        StringBuilder b = new StringBuilder();
        String rw = roleWord();
        if (rw.length() > 0) b.append(rw).append("，");
        if (title.length() > 0) b.append(title);
        if (sub.length() > 0) b.append(b.length() > 0 && b.charAt(b.length() - 1) != '，'
                ? "，".concat(sub) : sub);
        if (right.length() > 0) b.append(b.length() > 0 && b.charAt(b.length() - 1) != '，'
                ? "，".concat(right) : right);
        setContentDescription(b.toString());
    }

    /** 设置角色（无障碍朗读前缀），不改视觉 */
    public RowItem setRole(String r) { role = r == null ? "" : r; applyDesc(); return this; }

    /** 设置开关状态（配合 setRole("toggle")） */
    public RowItem setToggle(boolean on) { toggleOn = on; applyDesc(); return this; }

    public RowItem subLines(int n) { lines = n; invalidate(); return this; }

    /** 设置统一线稿图标（LineIcon 键名），与 set() 可任意顺序调用 */
    public RowItem setIcon(String key) { icon = key == null ? "" : key; emoji = ""; invalidate(); return this; }

    /** 二分求「放得进 maxW 的最长前缀字数」——用于两行副标题精确折行 */
    private static int fitChars(Paint p, String s, float maxW) {
        int lo = 1, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (p.measureText(s, 0, mid) <= maxW) lo = mid; else hi = mid - 1;
        }
        return lo;
    }

    /** v6.12.24：外部直接改 right / danger 后描述会滞后，绘制前补一次（开销极小） */
    private void syncDesc() {
        String cur = getContentDescription() == null ? "" : getContentDescription().toString();
        String rw = roleWord();
        String want = (rw.length() > 0 ? rw + "，" : "")
                + (title.length() > 0 ? title : "")
                + (sub.length() > 0 ? (title.length() > 0 || rw.length() > 0 ? "，" + sub : sub) : "")
                + (right.length() > 0 ? ((title.length() > 0 || sub.length() > 0 || rw.length() > 0) ? "，" + right : right) : "");
        if (!want.equals(cur)) setContentDescription(want);
    }

    private int h() {
        int base = Math.round(density * th.rowH());
        if (sub != null && sub.length() > 0 && lines > 1) base += Math.round(Ui.sp(getContext(), th.fontSp() - 3) * 1.35f);
        return base;
    }

    @Override
    protected void onMeasure(int w, int hh) {
        setMeasuredDimension(MeasureSpec.getSize(w), h());
    }

    @Override
    protected void onDraw(Canvas cv) {
        syncDesc();
        float W = getWidth(), H = getHeight();
        cv.drawColor(pressed ? Ui.alpha(th.text(), 14) : th.card());

        float left = density * 16;
        int icol = danger ? 0xFFCF222E : (iconColor != 0 ? iconColor : th.text());
        if (icon != null && icon.length() > 0) {
            float is = LineIcon.size(Ui.sp(getContext(), th.fontSp()));
            LineIcon.draw(cv, p, icon, left + is / 2f, H / 2f, is, icol, density);
            left += is + density * 10;
        } else if (emoji != null && emoji.length() > 0) {
            Paint ep = Ui.paint(emojiColor != 0 ? emojiColor : th.text(), Ui.sp(getContext(), 18), false);
            cv.drawText(emoji, left, Ui.baseline(ep, 0, H), ep);
            left += ep.measureText(emoji) + density * 10;
        }

        float rightW = 0;
        Paint rp = Ui.paint(danger ? 0xFFCF222E : th.faint(), Ui.sp(getContext(), th.fontSp() - 2), false);
        if (right != null && right.length() > 0) rightW = rp.measureText(right) + density * 12;
        float arrowW = arrow ? density * 22 : 0;
        float maxW = W - left - density * 16 - rightW - arrowW;

        Paint tp = Ui.paint(danger ? 0xFFCF222E : th.text(), Ui.sp(getContext(), th.fontSp()), false);
        float ty;
        Paint sp = Ui.paint(th.sub(), Ui.sp(getContext(), th.fontSp() - 3), false);
        boolean hasSub = sub != null && sub.length() > 0;
        if (hasSub) {
            float block = Ui.sp(getContext(), th.fontSp()) * 1.30f + (lines > 1 ? Ui.sp(getContext(), th.fontSp() - 3) * 1.30f : 0);
            float top = (H - block) / 2f;
            ty = top + Ui.sp(getContext(), th.fontSp()) * 0.95f;
            cv.drawText(Ui.ellipsize(tp, title, maxW), left, ty, tp);
            float sy = ty + Ui.sp(getContext(), th.fontSp() - 3) * 1.30f;
            if (lines > 1) {
                // 真两行：先按字宽算出第一行能放下的最长前缀，剩余部分整段进第二行
                // （旧实现「截断后再截剩余」会跳字，出现「仓库管…/理、本地文件…」这种断词）
                float lineStep = Ui.sp(getContext(), th.fontSp() - 3) * 1.30f;
                int k = fitChars(sp, sub, maxW - sp.measureText("…"));
                if (k >= sub.length()) {
                    cv.drawText(sub, left, sy, sp);
                } else {
                    cv.drawText(sub.substring(0, Math.max(1, k)) + "…", left, sy, sp);
                    cv.drawText(Ui.ellipsize(sp, sub.substring(Math.max(1, k)), maxW), left, sy + lineStep, sp);
                }
            } else {
                cv.drawText(Ui.ellipsize(sp, sub, maxW), left, sy, sp);
            }
        } else {
            ty = Ui.baseline(tp, 0, H);
            cv.drawText(Ui.ellipsize(tp, title, maxW), left, ty, tp);
        }

        if (rightW > 0) {
            cv.drawText(right, W - density * 16 - arrowW - rp.measureText(right), ty, rp);
        }
        if (arrow) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(density * 1.8f);
            p.setColor(th.faint());
            p.setStrokeCap(Paint.Cap.ROUND);
            float cx = W - density * 16 - density * 3, cy = H / 2f;
            cv.drawLine(cx - density * 3, cy - density * 4.5f, cx + density * 1.5f, cy, p);
            cv.drawLine(cx + density * 1.5f, cy, cx - density * 3, cy + density * 4.5f, p);
            p.setStyle(Paint.Style.FILL);
        }
        if (divider) {
            p.setColor(th.line());
            p.setStrokeWidth(Math.max(1f, density * 0.8f));
            cv.drawLine(left, H - 1, W, H - 1, p);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            pressed = true; invalidate(); return true;
        }
        if (e.getAction() == MotionEvent.ACTION_CANCEL) {
            pressed = false; invalidate(); return true;
        }
        if (e.getAction() == MotionEvent.ACTION_UP) {
            pressed = false; invalidate();
            if (onRow != null) onRow.onRow(this);
            return true;
        }
        return true;
    }
}
