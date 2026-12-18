package com.daji.glassdemo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * 玻璃面板底座：在硬件 Canvas 上用 RuntimeShader 绘制。
 *
 * 每帧：
 *   1. provider.snapshot() 拿到整张背景位图（父坐标系）；
 *   2. 按自己位置裁出自己大小的区域（像素拷贝）；
 *   3. CPU 高斯模糊（三次 box 近似）；
 *   4. 交给 GlassRenderer 用 AGSL 画折身/色散/高光。
 */
public class GlassLayerView extends View {

    public interface Provider {
        Bitmap snapshot();
        float left();
        float top();
    }

    protected Provider provider;
    protected GlassConfig cfg;
    protected final GlassRenderer renderer = new GlassRenderer();
    private final Paint pnt = new Paint(Paint.FILTER_BITMAP_FLAG);
    private int[] srcPixels;
    private int[] tmpPixels;
    private Bitmap sample;
    private int lastW, lastH;

    public GlassLayerView(Context c) {
        super(c);
        cfg = GlassParamStore.load(c);
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
    }

    public void setBackdrop(Provider p) { provider = p; }

    protected int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    public void setConfig(GlassConfig c) {
        if (c != null) cfg = c;
        invalidate();
    }

    public GlassConfig getConfig() { return cfg; }

    public boolean isReady() { return provider != null; }

    @Override
    protected void onDraw(Canvas canvas) {
        drawGlass(canvas);
    }

    /** 把背景采样 → 模糊 → 折射/高光，画到 canvas 的整个 View 区域。 */
    protected final void drawGlass(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (provider == null) { canvas.drawColor(0x55101418); return; }
        Bitmap bg = provider.snapshot();
        if (bg == null) { canvas.drawColor(0x55101418); return; }

        if (w != lastW || h != lastH) {
            lastW = w; lastH = h;
            srcPixels = new int[w * h];
            tmpPixels = new int[w * h];
            sample = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        }

        float left = getLeft() + getTranslationX();
        float top = getTop() + getTranslationY();
        int bgW = bg.getWidth(), bgH = bg.getHeight();
        int sx = Math.round(left - provider.left());
        int sy = Math.round(top - provider.top());

        int[] bgPix = new int[bgW * bgH];
        bg.getPixels(bgPix, 0, bgW, 0, 0, bgW, bgH);

        int minX = Math.max(0, sx), maxX = Math.min(bgW, sx + w);
        int minY = Math.max(0, sy), maxY = Math.min(bgH, sy + h);
        int edge = bgPix[(Math.min(bgH - 1, Math.max(0, minY)) * bgW) + Math.min(bgW - 1, Math.max(0, minX))];
        java.util.Arrays.fill(srcPixels, edge);
        int copyW = maxX - minX;
        if (copyW > 0) {
            for (int y = minY; y < maxY; y++) {
                System.arraycopy(bgPix, y * bgW + minX, srcPixels, (y - sy) * w + (minX - sx), copyW);
            }
        }

        int[] src = srcPixels;
        if (cfg.blur && cfg.blurRadiusDp > 0.1f) {
            blur(srcPixels, tmpPixels, w, h, cfg.blurRadiusDp * getResources().getDisplayMetrics().density);
            src = tmpPixels;
        }
        sample.setPixels(src, 0, w, 0, 0, w, h);

        renderer.renderCard(canvas, sample, w, h, cfg, 0f);
    }

    private static void blur(int[] src, int[] dst, int w, int h, float radius) {
        int r = Math.max(1, Math.round(radius));
        if (r > 24) r = 24;
        for (int iter = 0; iter < 3; iter++) {
            boxPass(src, dst, w, h, r, true);
            boxPass(dst, src, w, h, r, false);
        }
        System.arraycopy(src, 0, dst, 0, src.length);
    }

    private static void boxPass(int[] src, int[] dst, int w, int h, int r, boolean horizontal) {
        int n = horizontal ? w : h;
        int lines = horizontal ? h : w;
        int win = r * 2 + 1;
        for (int line = 0; line < lines; line++) {
            int row = line * w;
            int a = 0, rr = 0, gg = 0, bb = 0;
            for (int j = -r; j <= r; j++) {
                int idx = Math.max(0, Math.min(n - 1, j));
                int p = horizontal ? (row + idx) : (idx * w + line);
                int c = src[p];
                a += (c >>> 24) & 255; rr += (c >>> 16) & 255; gg += (c >>> 8) & 255; bb += c & 255;
            }
            for (int i = 0; i < n; i++) {
                int p = horizontal ? (row + i) : (i * w + line);
                dst[p] = ((a / win) << 24) | ((rr / win) << 16) | ((gg / win) << 8) | (bb / win);
                int outIdx = Math.max(0, Math.min(n - 1, i - r));
                int inIdx = Math.max(0, Math.min(n - 1, i + r + 1));
                int pOut = horizontal ? (row + outIdx) : (outIdx * w + line);
                int pIn = horizontal ? (row + inIdx) : (inIdx * w + line);
                int cOut = src[pOut], cIn = src[pIn];
                a += ((cIn >>> 24) & 255) - ((cOut >>> 24) & 255);
                rr += ((cIn >>> 16) & 255) - ((cOut >>> 16) & 255);
                gg += ((cIn >>> 8) & 255) - ((cOut >>> 8) & 255);
                bb += (cIn & 255) - (cOut & 255);
            }
        }
    }

    @Override
    public boolean performClick() { super.performClick(); return true; }
}
