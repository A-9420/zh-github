package com.macang.app.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * 统一单色线稿图标（纯 Canvas，零图片资源）。
 * v6.1.0 起行图标不再用 emoji：同一套几何 + 同一描边宽度，深色/浅色都按当前墨色上色，
 * 与自绘线稿体系一致（emoji 是彩色位图，跟界面风格永远打不平）。
 * 所有图标在 [cx-s/2, cx+s/2] 的方形内绘制，s 为图标边长。
 */
public final class LineIcon {

    public static void draw(Canvas cv, Paint p, String key, float cx, float cy, float s, int color, float d) {
        if (key == null || key.length() == 0) return;
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, d * 1.55f));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);

        float r = s * 0.5f;
        float x = cx, y = cy;
        Path path = new Path();
        RectF rf;

        if ("folder".equals(key)) {
            rf = new RectF(x - r * 0.92f, y - r * 0.62f, x + r * 0.92f, y + r * 0.68f);
            cv.drawRoundRect(rf, r * 0.22f, r * 0.22f, p);
            cv.drawLine(x - r * 0.92f, y - r * 0.20f, x + r * 0.92f, y - r * 0.20f, p);
            path.reset();
            path.moveTo(x - r * 0.92f, y - r * 0.62f);
            path.lineTo(x - r * 0.92f, y - r * 0.86f);
            path.lineTo(x - r * 0.10f, y - r * 0.86f);
            path.lineTo(x + r * 0.12f, y - r * 0.62f);
            cv.drawPath(path, p);
        } else if ("lock".equals(key)) {
            rf = new RectF(x - r * 0.66f, y - r * 0.10f, x + r * 0.66f, y + r * 0.86f);
            cv.drawRoundRect(rf, r * 0.20f, r * 0.20f, p);
            path.reset();
            path.addArc(new RectF(x - r * 0.40f, y - r * 0.80f, x + r * 0.40f, y + r * 0.24f), 180, 180);
            cv.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(x, y + r * 0.38f, Math.max(1.2f, d * 1.2f), p);
        } else if ("fork".equals(key)) {
            cv.drawCircle(x - r * 0.56f, y + r * 0.62f, r * 0.26f, p);
            cv.drawCircle(x + r * 0.56f, y + r * 0.62f, r * 0.26f, p);
            cv.drawCircle(x, y - r * 0.66f, r * 0.26f, p);
            path.reset();
            path.moveTo(x, y - r * 0.40f);
            path.lineTo(x, y + r * 0.06f);
            path.moveTo(x - r * 0.56f, y + r * 0.36f);
            path.lineTo(x - r * 0.56f, y + r * 0.10f);
            path.lineTo(x + r * 0.56f, y + r * 0.10f);
            path.lineTo(x + r * 0.56f, y + r * 0.36f);
            cv.drawPath(path, p);
        } else if ("archive".equals(key)) {
            rf = new RectF(x - r * 0.92f, y - r * 0.40f, x + r * 0.92f, y + r * 0.84f);
            cv.drawRoundRect(rf, r * 0.16f, r * 0.16f, p);
            rf = new RectF(x - r * 0.80f, y - r * 0.82f, x + r * 0.80f, y - r * 0.40f);
            cv.drawRoundRect(rf, r * 0.12f, r * 0.12f, p);
            cv.drawLine(x - r * 0.34f, y + r * 0.20f, x + r * 0.34f, y + r * 0.20f, p);
        } else if ("box".equals(key)) {
            path.reset();
            path.moveTo(x, y - r * 0.82f);
            path.lineTo(x + r * 0.86f, y - r * 0.40f);
            path.lineTo(x + r * 0.86f, y + r * 0.40f);
            path.lineTo(x, y + r * 0.84f);
            path.lineTo(x - r * 0.86f, y + r * 0.40f);
            path.lineTo(x - r * 0.86f, y - r * 0.40f);
            path.close();
            cv.drawPath(path, p);
            path.reset();
            path.moveTo(x - r * 0.86f, y - r * 0.40f);
            path.lineTo(x, y + r * 0.02f);
            path.lineTo(x + r * 0.86f, y - r * 0.40f);
            path.moveTo(x, y + r * 0.02f);
            path.lineTo(x, y + r * 0.84f);
            cv.drawPath(path, p);
        } else if ("zip".equals(key)) {
            rf = new RectF(x - r * 0.78f, y - r * 0.92f, x + r * 0.78f, y + r * 0.92f);
            cv.drawRoundRect(rf, r * 0.16f, r * 0.16f, p);
            p.setStyle(Paint.Style.FILL);
            float zx = x, zy = y - r * 0.70f;
            for (int i = 0; i < 4; i++) {
                cv.drawRect(zx - r * 0.14f, zy + i * r * 0.26f, zx + r * 0.14f, zy + i * r * 0.26f + r * 0.14f, p);
            }
            cv.drawRect(zx - r * 0.22f, y + r * 0.10f, zx + r * 0.22f, y + r * 0.58f, p);
        } else if ("dna".equals(key)) {
            path.reset();
            path.moveTo(x - r * 0.60f, y - r * 0.84f);
            path.cubicTo(x + r * 0.62f, y - r * 0.40f, x - r * 0.62f, y + r * 0.40f, x + r * 0.60f, y + r * 0.84f);
            cv.drawPath(path, p);
            path.reset();
            path.moveTo(x + r * 0.60f, y - r * 0.84f);
            path.cubicTo(x - r * 0.62f, y - r * 0.40f, x + r * 0.62f, y + r * 0.40f, x - r * 0.60f, y + r * 0.84f);
            cv.drawPath(path, p);
            cv.drawLine(x - r * 0.42f, y - r * 0.30f, x + r * 0.42f, y - r * 0.30f, p);
            cv.drawLine(x - r * 0.42f, y + r * 0.30f, x + r * 0.42f, y + r * 0.30f, p);
        } else if ("plus".equals(key)) {
            cv.drawCircle(x, y, r * 0.92f, p);
            cv.drawLine(x - r * 0.36f, y, x + r * 0.36f, y, p);
            cv.drawLine(x, y - r * 0.36f, x, y + r * 0.36f, p);
        } else if ("search".equals(key)) {
            cv.drawCircle(x - r * 0.14f, y - r * 0.14f, r * 0.62f, p);
            cv.drawLine(x + r * 0.30f, y + r * 0.30f, x + r * 0.82f, y + r * 0.82f, p);
        } else if ("cloud".equals(key)) {
            path.reset();
            path.addArc(new RectF(x - r * 0.96f, y - r * 0.22f, x - r * 0.06f, y + r * 0.68f), 100, 230);
            path.addArc(new RectF(x - r * 0.42f, y - r * 0.86f, x + r * 0.48f, y + r * 0.04f), 150, 250);
            path.addArc(new RectF(x - r * 0.06f, y - r * 0.22f, x + r * 0.84f, y + r * 0.68f), 180, 200);
            cv.drawPath(path, p);
        } else if ("org".equals(key)) {
            path.reset();
            path.moveTo(x - r * 0.72f, y + r * 0.84f);
            path.lineTo(x - r * 0.72f, y - r * 0.34f);
            path.lineTo(x - r * 0.16f, y - r * 0.34f);
            path.lineTo(x - r * 0.16f, y + r * 0.84f);
            path.moveTo(x + r * 0.10f, y + r * 0.84f);
            path.lineTo(x + r * 0.10f, y - r * 0.72f);
            path.lineTo(x + r * 0.72f, y - r * 0.72f);
            path.lineTo(x + r * 0.72f, y + r * 0.84f);
            path.moveTo(x - r * 0.90f, y + r * 0.84f);
            path.lineTo(x + r * 0.90f, y + r * 0.84f);
            cv.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawRect(x - r * 0.56f, y - r * 0.12f, x - r * 0.34f, y + r * 0.10f, p);
            cv.drawRect(x + r * 0.26f, y - r * 0.50f, x + r * 0.48f, y - r * 0.28f, p);
            cv.drawRect(x + r * 0.26f, y - r * 0.06f, x + r * 0.48f, y + r * 0.16f, p);
        } else if ("star".equals(key)) {
            path.reset();
            for (int i = 0; i < 10; i++) {
                double ang = -Math.PI / 2 + i * Math.PI / 5;
                float rr = (i % 2 == 0) ? r * 0.90f : r * 0.38f;
                float px = x + (float) (Math.cos(ang) * rr);
                float py = y + (float) (Math.sin(ang) * rr);
                if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            path.close();
            cv.drawPath(path, p);
        } else if ("trend".equals(key)) {
            cv.drawLine(x - r * 0.86f, y + r * 0.78f, x + r * 0.86f, y + r * 0.78f, p);
            path.reset();
            path.moveTo(x - r * 0.72f, y + r * 0.30f);
            path.lineTo(x - r * 0.20f, y - r * 0.24f);
            path.lineTo(x + r * 0.16f, y + r * 0.10f);
            path.lineTo(x + r * 0.74f, y - r * 0.62f);
            cv.drawPath(path, p);
        } else if ("user".equals(key)) {
            cv.drawCircle(x, y - r * 0.40f, r * 0.40f, p);
            path.reset();
            path.addArc(new RectF(x - r * 0.86f, y + r * 0.02f, x + r * 0.86f, y + r * 1.80f), 180, 180);
            cv.drawPath(path, p);
        } else if ("book".equals(key)) {
            rf = new RectF(x - r * 0.80f, y - r * 0.86f, x + r * 0.80f, y + r * 0.86f);
            cv.drawRoundRect(rf, r * 0.14f, r * 0.14f, p);
            cv.drawLine(x - r * 0.30f, y - r * 0.86f, x - r * 0.30f, y + r * 0.86f, p);
        } else if ("palette".equals(key)) {
            cv.drawCircle(x, y, r * 0.86f, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(x - r * 0.36f, y - r * 0.20f, Math.max(1.4f, d * 1.4f), p);
            cv.drawCircle(x + r * 0.02f, y - r * 0.48f, Math.max(1.4f, d * 1.4f), p);
            cv.drawCircle(x + r * 0.40f, y - r * 0.06f, Math.max(1.4f, d * 1.4f), p);
        } else if ("broom".equals(key)) {
            path.reset();
            path.moveTo(x + r * 0.62f, y - r * 0.82f);
            path.lineTo(x - r * 0.06f, y - r * 0.14f);
            cv.drawPath(path, p);
            path.reset();
            path.moveTo(x - r * 0.10f, y - r * 0.18f);
            path.lineTo(x + r * 0.30f, y + r * 0.22f);
            path.lineTo(x - r * 0.02f, y + r * 0.58f);
            path.lineTo(x - r * 0.44f, y + r * 0.16f);
            path.close();
            cv.drawPath(path, p);
            cv.drawLine(x - r * 0.02f, y + r * 0.58f, x - r * 0.30f, y + r * 0.82f, p);
        } else if ("globe".equals(key)) {
            cv.drawCircle(x, y, r * 0.86f, p);
            cv.drawLine(x - r * 0.86f, y, x + r * 0.86f, y, p);
            path.reset();
            path.addArc(new RectF(x - r * 0.40f, y - r * 0.86f, x + r * 0.40f, y + r * 0.86f), 90, 360);
            cv.drawPath(path, p);
        } else if ("key".equals(key)) {
            cv.drawCircle(x - r * 0.46f, y - r * 0.16f, r * 0.40f, p);
            path.reset();
            path.moveTo(x - r * 0.18f, y + r * 0.10f);
            path.lineTo(x + r * 0.74f, y + r * 0.10f);
            path.moveTo(x + r * 0.44f, y + r * 0.10f);
            path.lineTo(x + r * 0.44f, y + r * 0.44f);
            path.moveTo(x + r * 0.74f, y + r * 0.10f);
            path.lineTo(x + r * 0.74f, y + r * 0.36f);
            cv.drawPath(path, p);
        } else if ("door".equals(key)) {
            rf = new RectF(x - r * 0.62f, y - r * 0.86f, x + r * 0.62f, y + r * 0.86f);
            cv.drawRoundRect(rf, r * 0.12f, r * 0.12f, p);
            cv.drawLine(x + r * 0.24f, y - r * 0.10f, x + r * 0.42f, y - r * 0.10f, p);
        } else if ("info".equals(key)) {
            cv.drawCircle(x, y, r * 0.86f, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(x, y - r * 0.44f, Math.max(1.4f, d * 1.4f), p);
            p.setStyle(Paint.Style.STROKE);
            cv.drawLine(x, y - r * 0.12f, x, y + r * 0.46f, p);
        } else if ("upload".equals(key)) {
            cv.drawLine(x, y + r * 0.82f, x, y - r * 0.28f, p);
            path.reset();
            path.moveTo(x - r * 0.42f, y + r * 0.10f);
            path.lineTo(x, y - r * 0.32f);
            path.lineTo(x + r * 0.42f, y + r * 0.10f);
            cv.drawPath(path, p);
            path.reset();
            path.moveTo(x - r * 0.82f, y + r * 0.36f);
            path.lineTo(x - r * 0.82f, y + r * 0.82f);
            path.lineTo(x + r * 0.82f, y + r * 0.82f);
            path.lineTo(x + r * 0.82f, y + r * 0.36f);
            cv.drawPath(path, p);
        } else if ("download".equals(key)) {
            cv.drawLine(x, y - r * 0.82f, x, y + r * 0.28f, p);
            path.reset();
            path.moveTo(x - r * 0.42f, y - r * 0.10f);
            path.lineTo(x, y + r * 0.32f);
            path.lineTo(x + r * 0.42f, y - r * 0.10f);
            cv.drawPath(path, p);
            path.reset();
            path.moveTo(x - r * 0.82f, y + r * 0.36f);
            path.lineTo(x - r * 0.82f, y + r * 0.82f);
            path.lineTo(x + r * 0.82f, y + r * 0.82f);
            path.lineTo(x + r * 0.82f, y + r * 0.36f);
            cv.drawPath(path, p);
        } else if ("refresh".equals(key)) {
            path.reset();
            path.addArc(new RectF(x - r * 0.66f, y - r * 0.66f, x + r * 0.66f, y + r * 0.66f), -50, 280);
            cv.drawPath(path, p);
            path.reset();
            path.moveTo(x + r * 0.16f, y - r * 0.92f);
            path.lineTo(x + r * 0.72f, y - r * 0.52f);
            path.lineTo(x + r * 0.10f, y - r * 0.24f);
            cv.drawPath(path, p);
        } else if ("tag".equals(key)) {
            path.reset();
            path.moveTo(x - r * 0.86f, y - r * 0.20f);
            path.lineTo(x - r * 0.86f, y - r * 0.86f);
            path.lineTo(x - r * 0.20f, y - r * 0.86f);
            path.lineTo(x + r * 0.86f, y + r * 0.20f);
            path.lineTo(x + r * 0.20f, y + r * 0.86f);
            path.close();
            cv.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(x - r * 0.46f, y - r * 0.46f, Math.max(1.4f, d * 1.3f), p);
        } else if ("code".equals(key)) {
            path.reset();
            path.moveTo(x - r * 0.20f, y - r * 0.62f);
            path.lineTo(x - r * 0.82f, y);
            path.lineTo(x - r * 0.20f, y + r * 0.62f);
            path.moveTo(x + r * 0.20f, y - r * 0.62f);
            path.lineTo(x + r * 0.82f, y);
            path.lineTo(x + r * 0.20f, y + r * 0.62f);
            cv.drawPath(path, p);
        } else if ("issue".equals(key)) {
            cv.drawCircle(x, y, r * 0.86f, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(x, y - r * 0.34f, Math.max(1.4f, d * 1.3f), p);
            p.setStyle(Paint.Style.STROKE);
            cv.drawLine(x, y + r * 0.02f, x, y + r * 0.46f, p);
        } else if ("link".equals(key)) {
            path.reset();
            path.addArc(new RectF(x - r * 0.92f, y - r * 0.34f, x + r * 0.06f, y + r * 0.40f), 60, 250);
            path.addArc(new RectF(x - r * 0.06f, y - r * 0.40f, x + r * 0.92f, y + r * 0.34f), 240, 250);
            cv.drawPath(path, p);
            cv.drawLine(x - r * 0.30f, y + r * 0.06f, x + r * 0.30f, y + r * 0.06f, p);
        } else if ("sun".equals(key)) {
            cv.drawCircle(x, y, r * 0.36f, p);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4;
                float x1 = x + (float) (Math.cos(a) * r * 0.60f), y1 = y + (float) (Math.sin(a) * r * 0.60f);
                float x2 = x + (float) (Math.cos(a) * r * 0.88f), y2 = y + (float) (Math.sin(a) * r * 0.88f);
                cv.drawLine(x1, y1, x2, y2, p);
            }
        } else if ("moon".equals(key)) {
            path.reset();
            path.addArc(new RectF(x - r * 0.82f, y - r * 0.82f, x + r * 0.82f, y + r * 0.82f), 60, 250);
            path.addArc(new RectF(x - r * 0.34f, y - r * 0.86f, x + r * 1.16f, y + r * 0.64f), 120, 190);
            p.setStyle(Paint.Style.STROKE);
            cv.drawPath(path, p);
        } else if ("commit".equals(key)) {
            cv.drawCircle(x, y, r * 0.46f, p);
            cv.drawLine(x - r * 0.92f, y, x - r * 0.46f, y, p);
            cv.drawLine(x + r * 0.46f, y, x + r * 0.92f, y, p);
        } else if ("pull".equals(key)) {
            cv.drawCircle(x - r * 0.58f, y + r * 0.60f, r * 0.24f, p);
            cv.drawCircle(x + r * 0.58f, y - r * 0.60f, r * 0.24f, p);
            path.reset();
            path.moveTo(x - r * 0.58f, y + r * 0.34f);
            path.lineTo(x - r * 0.58f, y - r * 0.30f);
            path.lineTo(x + r * 0.58f, y - r * 0.30f);
            cv.drawPath(path, p);
            path.reset();
            path.moveTo(x + r * 0.30f, y - r * 0.52f);
            path.lineTo(x + r * 0.60f, y - r * 0.26f);
            path.lineTo(x + r * 0.30f, y);
            cv.drawPath(path, p);
        } else if ("bolt".equals(key)) {
            path.reset();
            path.moveTo(x + r * 0.16f, y - r * 0.86f);
            path.lineTo(x - r * 0.46f, y + r * 0.10f);
            path.lineTo(x - r * 0.02f, y + r * 0.10f);
            path.lineTo(x - r * 0.16f, y + r * 0.86f);
            path.lineTo(x + r * 0.48f, y - r * 0.10f);
            path.lineTo(x + r * 0.04f, y - r * 0.10f);
            path.close();
            cv.drawPath(path, p);
        } else if ("gear".equals(key)) {
            cv.drawCircle(x, y, r * 0.30f, p);
            path.reset();
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4;
                float cx1 = x + (float) (Math.cos(a) * r * 0.44f), cy1 = y + (float) (Math.sin(a) * r * 0.44f);
                float cx2 = x + (float) (Math.cos(a) * r * 0.84f), cy2 = y + (float) (Math.sin(a) * r * 0.84f);
                cv.drawLine(cx1, cy1, cx2, cy2, p);
            }
        } else if ("close".equals(key)) {
            cv.drawLine(x - r * 0.52f, y - r * 0.52f, x + r * 0.52f, y + r * 0.52f, p);
            cv.drawLine(x + r * 0.52f, y - r * 0.52f, x - r * 0.52f, y + r * 0.52f, p);
        } else if ("check".equals(key)) {
            path.reset();
            path.moveTo(x - r * 0.72f, y + r * 0.04f);
            path.lineTo(x - r * 0.16f, y + r * 0.62f);
            path.lineTo(x + r * 0.76f, y - r * 0.62f);
            cv.drawPath(path, p);
        } else if ("server".equals(key)) {
            cv.drawRoundRect(new RectF(x - r * 0.82f, y - r * 0.82f, x + r * 0.82f, y - r * 0.10f), r * 0.14f, r * 0.14f, p);
            cv.drawRoundRect(new RectF(x - r * 0.82f, y + r * 0.10f, x + r * 0.82f, y + r * 0.82f), r * 0.14f, r * 0.14f, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(x - r * 0.52f, y - r * 0.46f, Math.max(1.3f, d * 1.3f), p);
            cv.drawCircle(x - r * 0.52f, y + r * 0.46f, Math.max(1.3f, d * 1.3f), p);
        } else if ("bell".equals(key)) {
            // v6.12.0：通知——钟体 + 下垂小圆，纯几何两笔
            path.reset();
            path.moveTo(x - r * 0.58f, y + r * 0.34f);
            path.lineTo(x - r * 0.58f, y - r * 0.22f);
            path.quadTo(x - r * 0.58f, y - r * 0.86f, x, y - r * 0.86f);
            path.quadTo(x + r * 0.58f, y - r * 0.86f, x + r * 0.58f, y - r * 0.22f);
            path.lineTo(x + r * 0.58f, y + r * 0.34f);
            path.close();
            cv.drawPath(path, p);
            cv.drawLine(x - r * 0.68f, y + r * 0.34f, x + r * 0.68f, y + r * 0.34f, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(x, y + r * 0.62f, Math.max(1.4f, d * 1.4f), p);
        } else {
            // 未知键：画一个小圆点占位，避免破坏行内对齐
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(x, y, Math.max(1.6f, d * 1.6f), p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    /** 行图标边长（与字号联动，不写死像素） */
    public static float size(float fontPx) {
        return fontPx * 1.30f;
    }
}
