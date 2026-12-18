package com.daji.glassdemo;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

/**
 * 把 AGSL 着色器串起来：模糊后的采样位图 -> SDF 折射(+7 通道色散) -> 染色 -> 边缘高光。
 *
 * 注意：RuntimeShader 只能在硬件加速的 Canvas 上使用（软件 Canvas 会抛
 * "Software rendering doesn't support RuntimeShader"）。
 */
public final class GlassRenderer {

    private final RuntimeShader refraction;
    private final RuntimeShader refractionDispersion;
    private final RuntimeShader highlight;
    private final Paint contentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    public GlassRenderer() {
        refraction = new RuntimeShader(GlassShaders.REFRACTION);
        refractionDispersion = new RuntimeShader(GlassShaders.REFRACTION_DISPERSION);
        highlight = new RuntimeShader(GlassShaders.EDGE_HIGHLIGHT);
    }

    /**
     * @param canvas 目标 Canvas（必须是硬件加速的）
     * @param sample 已按本组件大小裁好、已模糊的背景采样（BitmapShader 采样坐标 = 组件局部坐标）
     */
    public void renderCard(Canvas canvas, Bitmap sample, int w, int h, GlassConfig cfg, float timePhase) {
        float density = sample.getDensity() > 0 ? sample.getDensity() / 160f : 3f;
        float radius = cfg.cornerRadiusDp * density;
        if (radius > Math.min(w, h) * 0.5f) radius = Math.min(w, h) * 0.5f;
        float refractionHeight = cfg.refractionHeightDp * density;

        path.reset();
        rect.set(0, 0, w, h);
        path.addRoundRect(rect, radius, radius, Path.Direction.CW);

        BitmapShader contentShader = new BitmapShader(sample, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);

        // ── 折射 / 色散 ──────────────────────────────────────────────
        RuntimeShader rs = cfg.dispersion ? refractionDispersion : refraction;
        rs.setInputShader("content", contentShader);
        rs.setFloatUniform("size", w, h);
        float ox = (float) Math.sin(timePhase * Math.PI * 2f) * 6f;
        float oy = (float) Math.cos(timePhase * Math.PI * 2f) * 6f;
        rs.setFloatUniform("offset", ox, oy);
        rs.setFloatUniform("cornerRadii", radius, radius, radius, radius);
        rs.setFloatUniform("refractionHeight", refractionHeight);
        rs.setFloatUniform("refractionAmount", cfg.refractionAmount);
        rs.setFloatUniform("depthEffect", cfg.depthEffect);
        if (cfg.dispersion) {
            rs.setFloatUniform("chromaticAberration", cfg.chromaticAberration);
        }
        contentPaint.setShader(rs);
        canvas.drawPath(path, contentPaint);

        // ── 染色 ────────────────────────────────────────────────────────
        fillPaint.setShader(null);
        fillPaint.setColor(Color.argb((int) (255 * cfg.tintAlpha), 255, 255, 255));
        canvas.drawPath(path, fillPaint);

        // ── 边缘高光 ────────────────────────────────────────────────────
        if (cfg.highlight) {
            highlight.setFloatUniform("size", w, h);
            highlight.setFloatUniform("cornerRadii", radius, radius, radius, radius);
            highlight.setFloatUniform("angle", (float) (-Math.PI * 0.75f));
            highlight.setFloatUniform("falloff", 2.6f);
            edgePaint.setShader(highlight);
            edgePaint.setAlpha((int) (255 * cfg.highlightAlpha));
            canvas.drawPath(path, edgePaint);

            // 细亮边描边
            edgePaint.setShader(null);
            edgePaint.setStyle(Paint.Style.STROKE);
            edgePaint.setColor(Color.argb(150, 255, 255, 255));
            edgePaint.setStrokeWidth(density * 1.2f);
            canvas.drawPath(path, edgePaint);
            edgePaint.setStyle(Paint.Style.FILL);
            edgePaint.setShader(null);
            edgePaint.setAlpha(255);
        }
    }
}
