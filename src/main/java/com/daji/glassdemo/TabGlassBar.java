package com.daji.glassdemo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.view.MotionEvent;
import android.view.View;

/**
 * 液态玻璃底栏 —— 按酷安真实架构实现（RenderNode + RenderEffect）。
 *
 * 逆向结论（真 dex → smali）：
 *   · 底栏不是自己用 AGSL 画玻璃，而是「底下的层重绘一遍 + RenderEffect 模糊」
 *   · Kyant backdrop 库 (InverseLayerScope) 把「这一层怎么画」的参数收集起来，
 *     绘制时反向应用
 *   · LiquidGlassTabPanelKt 的绘制只有 drawContent()
 *
 * 本实现：
 *   1. 用 RenderNode 录制「底栏背后那一层」（页面内容）
 *   2. 给 node 设 RenderEffect.createBlurEffect → GPU 模糊
 *   3. 底栏 onDraw 里把 node 按胶囊 clip 后画进来
 *   4. 叠乳白薄层 + 选中块 + 图标文字 + 绿色加号
 */
public final class TabGlassBar extends View {

    public interface OnTabSelected { void onTab(int index); }

    private static final int N = 5;
    private static final String[] LABELS = {"首页", "数码", "", "发现", "我的"};
    private static final int GREEN = 0xFF22B573;
    private static final int GREEN_DEEP = 0xFF1AA268;

    // ── 弹簧 ────────────────────────────────────────────────────────────
    private float posStiffness = 780f, posDamping = 0.56f;
    private float thumbPos, thumbVel, targetPos;
    private float stretch = 1f, stretchVel = 0f;
    private boolean dragging = false;
    private float lastTouchX = 0f;
    private long lastTouchT = 0, lastTime = 0;
    private int selected = 0;

    private OnTabSelected listener;

    // ── 背景采样：RenderNode + RenderEffect ────────────────────────────
    private final RenderNode bgNode = new RenderNode("glass-bg");
    private int nodeW, nodeH;
    private float blurRadius = 0f;      // px
    private GlassConfig cfg;

    // ── 画笔 ────────────────────────────────────────────────────────────
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF wheelRect = new RectF();
    private final RectF pillRect = new RectF();
    private final Path wheelPath = new Path();
    private final Path iconPath = new Path();

    private BackdropLayer backdrop;     // 页面内容（录制源）

    public TabGlassBar(Context c) {
        super(c);
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        cfg = GlassParamStore.load(c);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
    }

    public void setBackdrop(BackdropLayer b) { backdrop = b; }

    public void setConfig(GlassConfig c) {
        if (c != null) cfg = c;
        applyBlur();
        invalidate();
    }

    private void applyBlur() {
        float r = cfg.blurRadiusDp * getResources().getDisplayMetrics().density;
        if (r <= 0.01f) {
            bgNode.setRenderEffect(null);
        } else {
            bgNode.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
                    r, r, android.graphics.Shader.TileMode.CLAMP));
        }
        blurRadius = r;
    }

    public void setOnTabSelected(OnTabSelected l) { listener = l; }

    public void setSpring(float stiffness, float damping) {
        posStiffness = stiffness;
        posDamping = damping;
        invalidate();
    }
    public int getSelected() { return selected; }

    private float barInset() { return getWidth() * 0.048f; }
    private float slotW() { return (getWidth() - barInset() * 2f) / N; }
    private float slotCenter(int i) { return barInset() + slotW() * (i + 0.5f); }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (lastTime == 0) {
            thumbPos = slotCenter(selected);
            targetPos = thumbPos;
        }
        nodeW = w; nodeH = h;
        bgNode.setPosition(0, 0, w, h);
        applyBlur();
    }

    // ── 弹簧 ────────────────────────────────────────────────────────────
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

            float ks = 320f;
            float cs = 2f * 0.80f * (float) Math.sqrt(ks);
            float targetStretch = dragging ? 1f + Math.min(0.5f, Math.abs(thumbVel) / 5200f) : 1f;
            stretchVel += (-ks * (stretch - targetStretch) - cs * stretchVel) * h;
            stretch += stretchVel * h;
        }
        float min = slotCenter(0) - slotW() * 0.3f;
        float max = slotCenter(N - 1) + slotW() * 0.3f;
        if (thumbPos < min) { thumbPos = min; if (thumbVel < 0) thumbVel = 0; }
        if (thumbPos > max) { thumbPos = max; if (thumbVel > 0) thumbVel = 0; }
        stretch = Math.max(0.88f, Math.min(1.6f, stretch));
    }

    // ── 触摸 ────────────────────────────────────────────────────────────
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                lastTouchX = e.getX();
                lastTouchT = System.nanoTime();
                thumbVel = 0f;
                lastTime = System.nanoTime();
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!dragging) return true;
                float x = e.getX();
                long now = System.nanoTime();
                float dtT = (now - lastTouchT) / 1e9f;
                if (dtT > 0.001f) {
                    float v = (x - lastTouchX) / dtT;
                    thumbVel = Math.max(-6500f, Math.min(6500f, v));
                    stretchVel = thumbVel / 6000f;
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

    // ── 绘制 ────────────────────────────────────────────────────────────
    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        long now = System.nanoTime();
        float dt = lastTime == 0 ? 0f : (now - lastTime) / 1e9f;
        lastTime = now;
        stepSpring(dt);

        // ── ① 录制背景到 RenderNode（含 RenderEffect 模糊） ───────────
        recordBackdrop();

        // ── ② 胶囊形状 ────────────────────────────────────────────────
        wheelRect.set(barInset(), 0, w - barInset(), h);
        wheelPath.reset();
        wheelPath.addRoundRect(wheelRect, h * 0.5f, h * 0.5f, Path.Direction.CW);

        // ── ③ 画背景玻璃（RenderNode 重绘 + 模糊） ───────────────────
        canvas.save();
        canvas.clipPath(wheelPath);
        canvas.drawRenderNode(bgNode);
        // 乳白薄层（酷安底栏偏白）
        pillPaint.setStyle(Paint.Style.FILL);
        pillPaint.setShader(null);
        pillPaint.setColor(0x5CFFFFFF);
        canvas.drawRect(wheelRect, pillPaint);
        canvas.restore();

        // ── ④ 选中块 ──────────────────────────────────────────────────
        float slot = slotW();
        float pillH = h * 0.72f;
        float pillW = slot * 1.02f * stretch;
        float cx0 = clamp(thumbPos, barInset() + pillW * 0.5f, w - barInset() - pillW * 0.5f);
        float cy0 = h * 0.5f;
        pillRect.set(cx0 - pillW * 0.5f, cy0 - pillH * 0.5f,
                cx0 + pillW * 0.5f, cy0 + pillH * 0.5f);
        drawSelection(canvas, pillRect, pillH);

        // ── ⑤ 图标文字 + 加号 ────────────────────────────────────────
        canvas.save();
        canvas.clipPath(wheelPath);
        drawCenterPlus(canvas, h);
        drawIconsAndLabels(canvas, h);
        canvas.restore();

        boolean animating = Math.abs(thumbPos - targetPos) > 0.3f
                || Math.abs(thumbVel) > 1f
                || Math.abs(stretch - 1f) > 0.002f;
        if (animating) invalidate();
    }

    /** 把 backdrop 的内容录进 RenderNode（这一步就是「抓底下那层」）。 */
    private void recordBackdrop() {
        if (backdrop == null || !backdrop.isReady() || nodeW <= 0 || nodeH <= 0) return;
        android.graphics.RecordingCanvas rc = bgNode.beginRecording(nodeW, nodeH);
        backdrop.drawContent(rc);          // 把页面内容画进 RenderNode
        bgNode.endRecording();
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private void drawSelection(Canvas canvas, RectF pill, float pillH) {
        float r = pillH * 0.5f;
        Path p = new Path();
        p.addRoundRect(pill, r, r, Path.Direction.CW);

        // ① 背景重绘（裁成滑块形状）—— 酷安的 inverse-layer 重绘
        canvas.save();
        canvas.clipPath(p);
        canvas.drawRenderNode(bgNode);
        canvas.restore();

        // ② 白色玻璃层：上亮下沉，透出一点背景
        pillPaint.setStyle(Paint.Style.FILL);
        pillPaint.setShader(new android.graphics.LinearGradient(0, pill.top, 0, pill.bottom,
                new int[]{0x66FFFFFF, 0x55FFFFFF, 0x44FFFFFF},
                new float[]{0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        canvas.drawRoundRect(pill, r, r, pillPaint);
        pillPaint.setShader(null);

        // ③ 顶部亮弧（玻璃曲面高光，不是整圈描边）
        RectF arc = new RectF(pill.left + r * 0.45f, pill.top + r * 0.10f,
                pill.right - r * 0.45f, pill.top + r * 1.05f);
        pillPaint.setShader(new android.graphics.LinearGradient(0, arc.top, 0, arc.bottom,
                new int[]{0xFFFFFFFF, 0x66FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.4f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        canvas.drawRoundRect(arc, r, r, pillPaint);
        pillPaint.setShader(null);

        // ④ 外沿：极淡（避免"脏圈"）
        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeWidth(Math.max(2f, pillH * 0.03f));
        edgePaint.setColor(0x33FFFFFF);
        canvas.drawRoundRect(pill, r, r, edgePaint);

        // ⑤ 底部内阴影（玻璃厚度感）
        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeWidth(Math.max(2f, pillH * 0.05f));
        edgePaint.setColor(0x1A000000);
        RectF inner = new RectF(pill.left + 1, pill.top + 1, pill.right - 1, pill.bottom - 1);
        canvas.drawRoundRect(inner, r, r, edgePaint);
    }

    private void drawCenterPlus(Canvas canvas, int h) {
        float cx = slotCenter(2), cy = h * 0.5f;
        float rx = h * 0.32f, ry = h * 0.226f;
        circlePaint.setStyle(Paint.Style.FILL);
        circlePaint.setShader(new android.graphics.LinearGradient(cx, cy - ry, cx, cy + ry,
                new int[]{GREEN, GREEN_DEEP}, new float[]{0f, 1f},
                android.graphics.Shader.TileMode.CLAMP));
        canvas.drawRoundRect(cx - rx, cy - ry, cx + rx, cy + ry, ry, ry, circlePaint);
        circlePaint.setShader(null);
        circlePaint.setColor(0xFFFFFFFF);
        float bar = rx * 0.42f, thick = ry * 0.17f;
        canvas.drawRoundRect(cx - bar, cy - thick, cx + bar, cy + thick, thick, thick, circlePaint);
        canvas.drawRoundRect(cx - thick, cy - bar, cx + thick, cy + bar, thick, thick, circlePaint);
    }

    private void drawIconsAndLabels(Canvas canvas, int h) {
        float textSize = h * 0.145f;
        for (int i = 0; i < N; i++) {
            if (i == 2) continue;
            float x = slotCenter(i);
            boolean sel = Math.abs(thumbPos - x) < slotW() * 0.5f;
            drawIcon(canvas, i, x, h * 0.34f, sel);
            labelPaint.setTextSize(textSize);
            labelPaint.setColor(sel ? GREEN : 0xFF111111);
            Paint.FontMetrics fm = labelPaint.getFontMetrics();
            float baseY = h * 0.70f - (fm.descent + fm.ascent) * 0.5f;
            canvas.drawText(LABELS[i], x, baseY, labelPaint);
        }
    }

    private void drawIcon(Canvas canvas, int idx, float cx, float cy, boolean sel) {
        float r = getHeight() * 0.115f;
        int col = sel ? GREEN : 0xFF111111;
        // 用描边画笔（Stroke）画圆润线条图标，比实心几何更像酷安
        labelPaint.setStyle(Paint.Style.STROKE);
        labelPaint.setStrokeCap(Paint.Cap.ROUND);
        labelPaint.setStrokeJoin(Paint.Join.ROUND);
        labelPaint.setStrokeWidth(r * 0.26f);
        labelPaint.setColor(col);

        iconPath.reset();
        switch (idx) {
            case 0: {   // 首页：圆角房子（描边）
                iconPath.moveTo(cx - r * 0.95f, cy - r * 0.05f);
                iconPath.lineTo(cx, cy - r * 0.95f);
                iconPath.lineTo(cx + r * 0.95f, cy - r * 0.05f);
                iconPath.lineTo(cx + r * 0.95f, cy + r * 0.85f);
                iconPath.lineTo(cx - r * 0.95f, cy + r * 0.85f);
                iconPath.close();
                canvas.drawPath(iconPath, labelPaint);
                // 门
                canvas.drawRoundRect(cx - r * 0.28f, cy + r * 0.28f, cx + r * 0.28f, cy + r * 0.85f,
                        r * 0.2f, r * 0.2f, labelPaint);
                break;
            }
            case 1: {   // 数码：手机（描边圆角矩形 + 底部小圆）
                canvas.drawRoundRect(cx - r * 0.62f, cy - r * 0.95f, cx + r * 0.62f, cy + r * 0.95f,
                        r * 0.36f, r * 0.36f, labelPaint);
                labelPaint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy + r * 0.55f, r * 0.13f, labelPaint);
                break;
            }
            case 3: {   // 发现：罗盘（圆 + 斜指针）
                canvas.drawCircle(cx, cy, r * 0.92f, labelPaint);
                labelPaint.setStyle(Paint.Style.FILL);
                canvas.save();
                canvas.rotate(-45f, cx, cy);
                iconPath.reset();
                iconPath.moveTo(cx, cy - r * 0.55f);
                iconPath.lineTo(cx + r * 0.18f, cy + r * 0.12f);
                iconPath.lineTo(cx - r * 0.18f, cy + r * 0.12f);
                iconPath.close();
                canvas.drawPath(iconPath, labelPaint);
                canvas.restore();
                break;
            }
            default: {  // 我的：圆头 + 圆肩（描边）
                canvas.drawCircle(cx, cy - r * 0.35f, r * 0.5f, labelPaint);
                iconPath.reset();
                iconPath.moveTo(cx - r * 0.95f, cy + r * 1.0f);
                iconPath.quadTo(cx, cy + r * 0.22f, cx + r * 0.95f, cy + r * 1.0f);
                canvas.drawPath(iconPath, labelPaint);
                break;
            }
        }
        labelPaint.setStyle(Paint.Style.FILL);
    }
}
