package com.daji.glassdemo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;

/**
 * 液态玻璃底栏 —— 对齐酷安截图（放大版）。
 *
 * 三层结构：
 *   ① 底栏胶囊：真正的玻璃层（采样背景 → 模糊 → 折射/色散 → 高光），上压薄白。
 *   ② 选中块（LiquidThumb）：**自带折射的滑块** —— 它采样「底栏内容（图标+文字）」，
 *      在滑块内部做圆角矩形折射，所以滑块滑过图标时图标会弯折、放大（图三效果）。
 *   ③ 内容（图标+文字）与中间绿色加号：直接画在底栏上；滑块用②盖在上面。
 *
 * 动效：
 *   · 位置：欠阻尼弹簧 → 过冲回弹（k=780, ζ=0.56）
 *   · 拖动中：宽度随速度拉伸（stretch），松手回弹
 *   · 长按：整个滑块略微放大（press）
 */
public final class TabGlassBar extends GlassLayerView {

    public interface OnTabSelected { void onTab(int index); }

    private static final int N = 5;
    private static final String[] LABELS = {"首页", "数码", "", "发现", "我的"};

    private static final int GREEN = 0xFF22B573;
    private static final int GREEN_DEEP = 0xFF1AA268;

    // 弹簧
    private float posStiffness = 780f;
    private float posDamping = 0.56f;
    private float stretchStiffness = 320f;
    private float stretchDamping = 0.80f;

    private float thumbPos = 0f, thumbVel = 0f, targetPos = 0f;
    private float stretch = 1f, stretchVel = 0f;
    private float pressP = 0f;
    private boolean dragging = false;
    private float lastTouchX = 0f;
    private long lastTouchT = 0;
    private float pressWash = 0f;      // 长按后整条底栏的白雾化 0..1
    private boolean longPressed = false;
    private long downTime = 0;
    private int selected = 0;
    private long lastTime = 0;

    private OnTabSelected listener;

    private final LiquidThumb thumb = new LiquidThumb();
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();
    private final RectF wheelRect = new RectF();
    private final Path wheelPath = new Path();
    private final Path iconPath = new Path();

    /** 底栏内容位图（图标+文字的透明底画布），给 LiquidThumb 做折射输入 */
    private Bitmap contentBmp;
    private Canvas contentCanvas;
    private int contentW, contentH;

    public TabGlassBar(Context c) {
        super(c);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
    }

    public void setOnTabSelected(OnTabSelected l) { listener = l; }

    public int getSelected() { return selected; }

    public void setSelected(int index) {
        if (index == selected || index == 2) return;
        selected = index;
        targetPos = slotCenter(index);
        invalidate();
    }

    public void setSpring(float stiffness, float damping) {
        posStiffness = stiffness;
        posDamping = damping;
        invalidate();
    }

    private float barInset() { return getWidth() * 0.0f; }
    private float slotW() { return (getWidth() - barInset() * 2f) / N; }
    private float slotCenter(int i) { return barInset() + slotW() * (i + 0.5f); }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (lastTime == 0) {
            thumbPos = slotCenter(selected);
            targetPos = thumbPos;
        }
        contentW = w;
        contentH = h;
        if (w > 0 && h > 0) {
            contentBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            contentCanvas = new Canvas(contentBmp);
        }
    }

    private void stepSpring(float dt) {
        if (dt <= 0f) return;
        if (dt > 0.032f) dt = 0.032f;
        final int SUB = 4;
        float h = dt / SUB;
        for (int s = 0; s < SUB; s++) {
            float k = posStiffness;
            float c = 2f * posDamping * (float) Math.sqrt(k);
            thumbVel += (-k * (thumbPos - targetPos) - c * thumbVel) * h;
            thumbPos += thumbVel * h;

            float ks = stretchStiffness;
            float cs = 2f * stretchDamping * (float) Math.sqrt(ks);
            float targetStretch = dragging
                    ? 1f + Math.min(0.5f, Math.abs(thumbVel) / 5200f) : 1f;
            stretchVel += (-ks * (stretch - targetStretch) - cs * stretchVel) * h;
            stretch += stretchVel * h;
        }
        float min = slotCenter(0) - slotW() * 0.3f;
        float max = slotCenter(N - 1) + slotW() * 0.3f;
        if (thumbPos < min) { thumbPos = min; if (thumbVel < 0) thumbVel = 0; }
        if (thumbPos > max) { thumbPos = max; if (thumbVel > 0) thumbVel = 0; }
        stretch = Math.max(0.88f, Math.min(1.6f, stretch));
        float targetPress = dragging ? 1f : 0f;
        pressP += (targetPress - pressP) * Math.min(1f, h * 16f);
        float targetWash = longPressed ? 1f : 0f;
        pressWash += (targetWash - pressWash) * Math.min(1f, dt * 14f);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                lastTouchX = e.getX();
                lastTouchT = System.nanoTime();
                downTime = System.nanoTime();
                longPressed = false;
                thumbVel = 0f;
                lastTime = System.nanoTime();
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!dragging) return true;
                float x = e.getX();
                if (!longPressed && System.nanoTime() - downTime > 260_000_000L
                        && Math.abs(x - lastTouchX) < 12f) {
                    longPressed = true;
                }
                long now = System.nanoTime();
                float dtT = (now - lastTouchT) / 1e9f;
                if (dtT > 0.001f) {
                    float v = (x - lastTouchX) / dtT;
                    v = Math.max(-6500f, Math.min(6500f, v));
                    thumbVel = v;
                    stretchVel = v / 6000f;
                }
                lastTouchX = x;
                lastTouchT = now;
                targetPos = x;
                thumbPos = x;
                stretch = 1f + Math.min(0.5f, Math.abs(thumbVel) / 5200f);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                dragging = false;
                longPressed = false;
                int t = slotAt(e.getX());
                if (t == 2) { thumbVel = 0f; invalidate(); return true; }
                selected = t;
                targetPos = slotCenter(t);
                invalidate();
                if (listener != null) listener.onTab(t);
                return true;
            }
        }
        return true;
    }

    private int slotAt(float x) {
        int i = (int) ((x - barInset()) / slotW());
        return Math.max(0, Math.min(N - 1, i));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        long now = System.nanoTime();
        float dt = lastTime == 0 ? 0f : (now - lastTime) / 1e9f;
        lastTime = now;
        stepSpring(dt);

        boolean allNeutral = Math.abs(thumbPos - slotCenter(0)) < 0.5f
                && Math.abs(thumbVel) < 1f && Math.abs(stretch - 1f) < 0.003f;

        // ── ① 底栏玻璃胶囊 ────────────────────────────────────────────
        canvas.save();
        wheelRect.set(barInset(), 0, w - barInset(), h);
        wheelPath.reset();
        wheelPath.addRoundRect(wheelRect, h * 0.5f, h * 0.5f, Path.Direction.CW);
        canvas.clipPath(wheelPath);
        drawGlass(canvas);
        pillPaint.setStyle(Paint.Style.FILL);
        pillPaint.setShader(null);
        pillPaint.setColor(0xC8FFFFFF);      // 乳白半透 —— 抑制背景染色，保持中性白
        canvas.drawRect(wheelRect, pillPaint);
        if (pressWash > 0.001f) {
            pillPaint.setColor((int) (0x99 * pressWash) << 24 | 0x00FFFFFF);
            canvas.drawRect(wheelRect, pillPaint);
        }
        canvas.restore();

        // ── ② 内容（图标+文字）画到 contentBmp（只是给"滑块里显示什么"做参考，不用于折射）
        contentCanvas.save();
        contentCanvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR);
        drawCenterPlus(contentCanvas, h);
        drawIconsAndLabels(contentCanvas, h, true);
        contentCanvas.restore();

        // ②b 准备「背景采样位图」—— 滑块真正要折射的是它（底下的页面内容），不是图标
        Bitmap glassBmp = buildGlassSample(w, h);

        // ── ③ 选中块：静息 = 严格圆角矩形；拖动 = SDF 液态形变 ──────
        //    注意层序：先把滑块（玻璃）画掉，再画图标/文字，保证选中项内容永远在最上层。
        float slot = slotW();
        float pillH = h * 0.72f;
        float pillW = Math.min(slot * 1.02f, w - 2 * barInset());
        float speed = Math.abs(thumbVel);
        float cx0 = clamp(thumbPos, barInset() + pillW * 0.5f, w - barInset() - pillW * 0.5f);
        float cy0 = h * 0.5f;
        float radius = pillH * 0.5f;

        boolean deforming = (dragging && speed > 150f) && glassBmp != null;

        if (glassBmp != null) {
            if (!deforming) {
                // 静息：圆角矩形玻璃块（宽=槽位*0.94、高=栏高*0.78、圆角=半高）
                thumb.drawRest(canvas, glassBmp, cx0, cy0, pillW, pillH, radius,
                        44f, pillH * 0.34f, 0.5f, false);
            } else {
                // 拖动：液态形变（两团分开 + 连桥变细），形变量随速度
                float deform = Math.min(1f, Math.max(speed / 4200f, (stretch - 1f) * 2.2f));
                float lag = deform * slot * 0.34f;
                float dir = thumbVel >= 0 ? 1f : -1f;
                float gap = Math.max(0f, pillW - pillH) + lag;
                float hx = cx0 + dir * gap * 0.5f;
                float tx = cx0 - dir * gap * 0.5f;
                float r = pillH * 0.5f * (1f - deform * 0.14f);
                float bridgeW = pillH * (1f - deform * 0.42f);
                thumb.drawDeform(canvas, glassBmp, hx, cy0, tx, cy0, r, bridgeW,
                        44f * (1f + deform * 0.5f), pillH * 0.34f * (1f - deform * 0.2f),
                        0.5f, false);
            }
        }

        // ④ 图标 + 文字 + 加号，画在滑块之上（选中项用绿色，其余黑）
        canvas.save();
        canvas.clipPath(wheelPath);
        drawCenterPlus(canvas, h);
        drawIconsAndLabels(canvas, h, true);
        canvas.restore();

        boolean animating = !allNeutral
                || Math.abs(thumbPos - targetPos) > 0.3f
                || Math.abs(stretch - 1f) > 0.002f
                || Math.abs(pressP - (dragging ? 1f : 0f)) > 0.002f
                || Math.abs(pressWash - (longPressed ? 1f : 0f)) > 0.002f;
        if (animating) invalidate();
    }

    /** 缓存的背景采样位图（滑块折射用） */
    private Bitmap glassSample;
    private int glassW, glassH;

    /**
     * 从 provider（整屏背景位图）裁出「本组件区域」，做模糊，作为滑块折射的输入。
     * 返回的位图与本 View 同尺寸同坐标，所以 shader 里的 coord 坐标系一致。
     */
    private Bitmap buildGlassSample(int w, int h) {
        if (provider == null) return null;
        Bitmap bg = provider.snapshot();
        if (bg == null) return null;
        if (glassSample == null || glassW != w || glassH != h) {
            glassSample = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            glassW = w; glassH = h;
        }
        // 本 View 在父坐标系里的位置
        float left = getLeft() + getTranslationX();
        float top = getTop() + getTranslationY();
        int bgW = bg.getWidth(), bgH = bg.getHeight();
        int sx = Math.round(left - provider.left());
        int sy = Math.round(top - provider.top());

        int[] bgPix = new int[bgW * bgH];
        bg.getPixels(bgPix, 0, bgW, 0, 0, bgW, bgH);
        int[] dst = new int[w * h];
        int minX = Math.max(0, sx), maxX = Math.min(bgW, sx + w);
        int minY = Math.max(0, sy), maxY = Math.min(bgH, sy + h);
        int edge = bgPix[(Math.min(bgH - 1, Math.max(0, minY)) * bgW) + Math.min(bgW - 1, Math.max(0, minX))];
        java.util.Arrays.fill(dst, edge);
        int copyW = maxX - minX;
        if (copyW > 0) {
            for (int y = minY; y < maxY; y++) {
                System.arraycopy(bgPix, y * bgW + minX, dst, (y - sy) * w + (minX - sx), copyW);
            }
        }
        // 模糊（滑块内透出来的应是模糊后的背景）
        if (cfg.blur && cfg.blurRadiusDp > 0.1f) {
            int[] tmp = new int[w * h];
            blurArray(dst, tmp, w, h, cfg.blurRadiusDp * getResources().getDisplayMetrics().density);
        }
        glassSample.setPixels(dst, 0, w, 0, 0, w, h);
        return glassSample;
    }

    /** 分离式 box blur（3 次近似高斯），与 GlassLayerView 里的算法一致。 */
    private static void blurArray(int[] src, int[] dst, int w, int h, float radius) {
        int r = Math.max(1, Math.round(radius));
        if (r > 24) r = 24;
        int[] a = src.clone(), b = new int[src.length];
        for (int iter = 0; iter < 3; iter++) {
            boxPass(a, b, w, h, r, true);
            boxPass(b, a, w, h, r, false);
        }
        System.arraycopy(a, 0, dst, 0, src.length);
    }

    private static void boxPass(int[] src, int[] dst, int w, int h, int r, boolean horizontal) {
        int n = horizontal ? w : h;
        int lines = horizontal ? h : w;
        int win = r * 2 + 1;
        for (int line = 0; line < lines; line++) {
            int row = line * w;
            int aa = 0, rr = 0, gg = 0, bb = 0;
            for (int j = -r; j <= r; j++) {
                int idx = Math.max(0, Math.min(n - 1, j));
                int p = horizontal ? (row + idx) : (idx * w + line);
                int c = src[p];
                aa += (c >>> 24) & 255; rr += (c >>> 16) & 255; gg += (c >>> 8) & 255; bb += c & 255;
            }
            for (int i = 0; i < n; i++) {
                int p = horizontal ? (row + i) : (i * w + line);
                dst[p] = ((aa / win) << 24) | ((rr / win) << 16) | ((gg / win) << 8) | (bb / win);
                int outIdx = Math.max(0, Math.min(n - 1, i - r));
                int inIdx = Math.max(0, Math.min(n - 1, i + r + 1));
                int pOut = horizontal ? (row + outIdx) : (outIdx * w + line);
                int pIn = horizontal ? (row + inIdx) : (inIdx * w + line);
                int cOut = src[pOut], cIn = src[pIn];
                aa += ((cIn >>> 24) & 255) - ((cOut >>> 24) & 255);
                rr += ((cIn >>> 16) & 255) - ((cOut >>> 16) & 255);
                gg += ((cIn >>> 8) & 255) - ((cOut >>> 8) & 255);
                bb += (cIn & 255) - (cOut & 255);
            }
        }
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /** 中间固定绿色扁椭圆 + 白色加号。 */
    private void drawCenterPlus(Canvas canvas, int h) {
        float cx = slotCenter(2);
        float cy = h * 0.5f;
        float rx = h * 0.32f;      // 横向半径（实测 147/230）
        float ry = h * 0.226f;     // 实测 104/230
        circlePaint.setStyle(Paint.Style.FILL);
        circlePaint.setShader(new LinearGradient(cx, cy - ry, cx, cy + ry,
                new int[]{GREEN, GREEN_DEEP},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(cx - rx, cy - ry, cx + rx, cy + ry, ry, ry, circlePaint);
        circlePaint.setShader(null);

        circlePaint.setColor(0xFFFFFFFF);
        float bar = rx * 0.42f, thick = ry * 0.17f;
        canvas.drawRoundRect(cx - bar, cy - thick, cx + bar, cy + thick, thick, thick, circlePaint);
        canvas.drawRoundRect(cx - thick, cy - bar, cx + thick, cy + bar, thick, thick, circlePaint);
    }

    /**
     * 图标 + 文字。
     * @param colored true 时按选中态着色（绿/黑）；false 时全部黑色（给 contentBmp 用，
     *                因为滑块里的颜色会由折射 + 白色蒙版混合出来）
     */
    private void drawIconsAndLabels(Canvas canvas, int h, boolean colored) {
        float textSize = h * 0.145f;
        for (int i = 0; i < N; i++) {
            if (i == 2) continue;
            float x = slotCenter(i);
            boolean sel = Math.abs(thumbPos - x) < slotW() * 0.5f;

            drawIcon(canvas, i, x, h * 0.34f, colored && sel);

            labelPaint.setTextSize(textSize);
            labelPaint.setColor(colored ? (sel ? GREEN : 0xFF111111) : 0xFF111111);
            Paint.FontMetrics fm = labelPaint.getFontMetrics();
            float baseY = h * 0.70f - (fm.descent + fm.ascent) * 0.5f;
            canvas.drawText(LABELS[i], x, baseY, labelPaint);
        }
    }

    private void drawIcon(Canvas canvas, int idx, float cx, float cy, boolean green) {
        float r = getHeight() * 0.125f;
        iconPath.reset();
        switch (idx) {
            case 0: // 首页：房子
                iconPath.addRoundRect(cx - r * 0.78f, cy - r * 0.10f, cx + r * 0.78f, cy + r * 0.86f,
                        r * 0.30f, r * 0.30f, Path.Direction.CW);
                iconPath.moveTo(cx - r * 0.92f, cy + r * 0.02f);
                iconPath.lineTo(cx, cy - r * 0.92f);
                iconPath.lineTo(cx + r * 0.92f, cy + r * 0.02f);
                iconPath.close();
                break;
            case 1: // 数码：圆角方块
                iconPath.addRoundRect(cx - r * 0.86f, cy - r * 0.86f, cx + r * 0.86f, cy + r * 0.86f,
                        r * 0.30f, r * 0.30f, Path.Direction.CW);
                break;
            case 3: // 发现：罗盘
                iconPath.addCircle(cx, cy, r * 0.92f, Path.Direction.CW);
                break;
            default: // 我的：人像
                iconPath.addCircle(cx, cy - r * 0.34f, r * 0.58f, Path.Direction.CW);
                iconPath.addRoundRect(cx - r * 0.92f, cy + r * 0.16f, cx + r * 0.92f, cy + r * 1.15f,
                        r * 0.92f, r * 0.92f, Path.Direction.CW);
                break;
        }
        int color = green ? GREEN : 0xFF111111;
        labelPaint.setColor(color);
        labelPaint.setStyle(Paint.Style.FILL);
        canvas.drawPath(iconPath, labelPaint);

        // 图标内部的孔（用白色再画一遍）
        int hole = 0xFFFDFDFD;
        circlePaint.setStyle(Paint.Style.FILL);
        circlePaint.setShader(null);
        circlePaint.setColor(hole);
        switch (idx) {
            case 0:
                canvas.drawRoundRect(cx - r * 0.22f, cy + r * 0.30f, cx + r * 0.22f, cy + r * 0.86f,
                        r * 0.16f, r * 0.16f, circlePaint);
                break;
            case 1:
                canvas.drawCircle(cx, cy, r * 0.30f, circlePaint);
                break;
            case 3:
                canvas.drawCircle(cx, cy, r * 0.62f, circlePaint);
                circlePaint.setColor(color);
                canvas.save();
                canvas.rotate(-45f, cx, cy);
                Path p = new Path();
                p.moveTo(cx, cy - r * 0.52f);
                p.lineTo(cx + r * 0.16f, cy + r * 0.10f);
                p.lineTo(cx - r * 0.16f, cy + r * 0.10f);
                p.close();
                canvas.drawPath(p, circlePaint);
                canvas.restore();
                break;
            default:
                break;
        }
    }
}
