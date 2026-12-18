package com.daji.glassdemo;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * 程序化背景：用于给玻璃提供有细节、有文字、有高对比的采样内容，
 * 以便看出折射/色散/模糊的效果。
 */
public final class GradientBackdrop {

    private GradientBackdrop() {}

    public static Bitmap create(int w, int h) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);

        // 斜向渐变底
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, w, h,
                new int[]{0xFF0F2027, 0xFF203A43, 0xFF2C5364, 0xFF7B4397, 0xFFFF5E62},
                new float[]{0f, 0.3f, 0.55f, 0.8f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);

        // 几团彩色光斑
        int[][] blobs = {
                {0xFFFFB86B, (int) (w * 0.18f), (int) (h * 0.12f), (int) (w * 0.45f)},
                {0xFF4ECDC4, (int) (w * 0.78f), (int) (h * 0.26f), (int) (w * 0.42f)},
                {0xFFFF6B6B, (int) (w * 0.30f), (int) (h * 0.60f), (int) (w * 0.50f)},
                {0xFFC084FC, (int) (w * 0.85f), (int) (h * 0.72f), (int) (w * 0.48f)},
                {0xFF00E5FF, (int) (w * 0.10f), (int) (h * 0.88f), (int) (w * 0.40f)},
        };
        for (int[] b : blobs) {
            Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
            bp.setShader(new RadialGradient(b[1], b[2], b[3],
                    new int[]{b[0] & 0xCCFFFFFF, b[0] & 0x33FFFFFF, 0x00000000},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(b[1], b[2], b[3], bp);
        }

        // 细网格，让折射位移可见
        Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
        grid.setColor(0x22FFFFFF);
        grid.setStrokeWidth(1.5f);
        int step = Math.max(24, w / 22);
        for (int x = 0; x < w; x += step) c.drawLine(x, 0, x, h, grid);
        for (int y = 0; y < h; y += step) c.drawLine(0, y, w, y, grid);

        // 圆环装饰
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(w * 0.018f);
        for (int i = 0; i < 5; i++) {
            ring.setColor(0x55FFFFFF);
            float r = w * (0.12f + i * 0.09f);
            c.drawCircle(w * 0.72f, h * 0.42f, r, ring);
        }

        // 大字号文字，折射最容易看出
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(0xE6FFFFFF);
        tp.setTextSize(w * 0.16f);
        tp.setFakeBoldText(true);
        c.drawText("LIQUID", w * 0.05f, h * 0.30f, tp);
        c.drawText("GLASS", w * 0.20f, h * 0.46f, tp);
        tp.setTextSize(w * 0.06f);
        tp.setColor(0xB3FFFFFF);
        c.drawText("AGSL · RenderEffect · Refraction", w * 0.06f, h * 0.55f, tp);

        // 底部条纹，增强底部玻璃的对比
        Paint stripe = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 14; i++) {
            stripe.setColor((i % 2 == 0) ? 0x33FFFFFF : 0x22000000);
            c.drawRect(new RectF(0, h * 0.70f + i * h * 0.018f, w, h * 0.70f + (i + 1) * h * 0.018f), stripe);
        }
        return bmp;
    }
}
