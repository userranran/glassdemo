package com.daji.glassdemo;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

/**
 * 液态玻璃「选中块」。
 *
 * 两条路径：
 *   · 静息：严格的 圆角矩形（宽=槽位*0.94，高=栏高*0.78，圆角=高/2）——
 *          用 REFRACTION（圆角矩形 SDF 折射）+ 白色玻璃层。
 *   · 拖动：SDF 液态形变（LIQUID_DROP，两团+连桥）——
 *          两团分开、连接带变细，同一 SDF 的梯度做折射。
 *
 * 判定阈值：|vel| > 260 px/s 或 |stretch-1| > 0.02 → 走液体形变路径。
 */
public final class LiquidThumb {

    private final RuntimeShader shRect;       // REFRACTION（圆角矩形）
    private final RuntimeShader shRectDisp;   // REFRACTION_DISPERSION
    private final RuntimeShader shLiq;        // LIQUID_DROP
    private final RuntimeShader shLiqDisp;    // LIQUID_DROP_DISPERSION

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint overlay = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final RectF tmp = new RectF();

    public LiquidThumb() {
        shRect = new RuntimeShader(GlassShaders.REFRACTION);
        shRectDisp = new RuntimeShader(GlassShaders.REFRACTION_DISPERSION);
        shLiq = new RuntimeShader(GlassShaders.LIQUID_DROP);
        shLiqDisp = new RuntimeShader(GlassShaders.LIQUID_DROP_DISPERSION);
    }

    /**
     * 静息：圆角矩形玻璃块。
     * @param cx,cy 中心；w,h 尺寸；radius 圆角
     */
    public void drawRest(Canvas canvas, Bitmap content,
                         float cx, float cy, float w, float h, float radius,
                         float refractAmt, float refractH, float alpha, boolean dispersion) {
        int cw = content.getWidth(), ch = content.getHeight();
        BitmapShader cs = new BitmapShader(content, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);

        rect.set(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f);
        path.reset();
        path.addRoundRect(rect, radius, radius, Path.Direction.CW);

        RuntimeShader sh = dispersion ? shRectDisp : shRect;
        sh.setInputShader("content", cs);
        sh.setFloatUniform("size", cw, ch);
        sh.setFloatUniform("offset", 0f, 0f);
        sh.setFloatUniform("cornerRadii", radius, radius, radius, radius);
        sh.setFloatUniform("refractionHeight", Math.max(1f, refractH));
        sh.setFloatUniform("refractionAmount", refractAmt);
        sh.setFloatUniform("depthEffect", 0.10f);
        if (dispersion) sh.setFloatUniform("chromaticAberration", 0.6f);
        paint.setShader(sh);
        canvas.drawPath(path, paint);
        paint.setShader(null);

        glassOverlay(canvas, rect, radius, alpha);
        // 细白描边（酷安选中块有一圈很亮的边）
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(2f, radius * 0.06f));
        edge.setColor(0xCCFFFFFF);
        edge.setShader(null);
        canvas.drawPath(path, edge);
    }

    /**
     * 拖动：SDF 液态形变（两团 + 连桥），折射也用同一 SDF 梯度。
     */
    public void drawDeform(Canvas canvas, Bitmap content,
                           float hx, float hy, float tx, float ty,
                           float r, float bridgeW,
                           float refractAmt, float refractH, float alpha, boolean dispersion) {
        int cw = content.getWidth(), ch = content.getHeight();
        BitmapShader cs = new BitmapShader(content, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);

        RuntimeShader sh = dispersion ? shLiqDisp : shLiq;
        sh.setInputShader("content", cs);
        sh.setFloatUniform("head", hx, hy);
        sh.setFloatUniform("tail", tx, ty);
        sh.setFloatUniform("headR", r);
        sh.setFloatUniform("tailR", r);
        sh.setFloatUniform("bridgeW", bridgeW);
        sh.setFloatUniform("refractionHeight", Math.max(1f, refractH));
        sh.setFloatUniform("refractionAmount", refractAmt);
        if (dispersion) sh.setFloatUniform("chromaticAberration", 0.6f);

        paint.setShader(sh);
        canvas.drawRect(0, 0, cw, ch, paint);   // SDF 外返回透明
        paint.setShader(null);

        // 白色玻璃层（用两圆+连接带的联合路径）
        path.reset();
        path.addCircle(hx, hy, r, Path.Direction.CW);
        path.addCircle(tx, ty, r, Path.Direction.CW);
        float dx = tx - hx, dy = ty - hy;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len > 1e-3f) {
            float nx = -dy / len, ny = dx / len;
            float hw = bridgeW * 0.5f;
            Path band = new Path();
            band.moveTo(hx + nx * hw, hy + ny * hw);
            band.lineTo(tx + nx * hw, ty + ny * hw);
            band.lineTo(tx - nx * hw, ty - ny * hw);
            band.lineTo(hx - nx * hw, hy - ny * hw);
            band.close();
            path.addPath(band);
            if (len > r * 0.6f) path.addCircle((hx + tx) * 0.5f, (hy + ty) * 0.5f, r * 0.72f, Path.Direction.CW);
        }
        rect.set(Math.min(hx, tx) - r, Math.min(hy, ty) - r,
                Math.max(hx, tx) + r, Math.max(hy, ty) + r);
        glassOverlay(canvas, rect, r, alpha);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(2f, r * 0.06f));
        edge.setColor(0xCCFFFFFF);
        edge.setShader(null);
        canvas.drawPath(path, edge);
    }

    /** 白色玻璃层 + 顶部亮弧（共用）。 */
    private void glassOverlay(Canvas canvas, RectF r, float radius, float alpha) {
        overlay.setStyle(Paint.Style.FILL);
        overlay.setShader(new LinearGradient(0, r.top, 0, r.bottom,
                new int[]{a(alpha * 0.95f), a(alpha * 0.82f), a(alpha * 0.60f)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, overlay);
        overlay.setShader(null);

        // 顶部亮弧
        tmp.set(r.left + radius * 0.30f, r.top + radius * 0.14f,
                r.right - radius * 0.30f, r.top + radius * 1.05f);
        overlay.setShader(new LinearGradient(0, tmp.top, 0, tmp.bottom,
                new int[]{0xFFFFFFFF, 0x55FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, overlay);
        overlay.setShader(null);

        // 顶部一线高光
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(2f, radius * 0.05f));
        edge.setShader(new LinearGradient(0, r.top, 0, r.top + radius * 1.2f,
                new int[]{0xFFFFFFFF, 0x44FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, edge);
        edge.setShader(null);
    }

    private static int a(float alpha) {
        int v = Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f);
        return (v << 24) | 0x00FFFFFF;
    }
}
