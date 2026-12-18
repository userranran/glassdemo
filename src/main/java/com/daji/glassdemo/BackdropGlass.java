package com.daji.glassdemo;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;

/**
 * 按酷安真实架构实现的「玻璃底栏渲染」。
 *
 * 逆向依据：
 *   LayerBackdrop.kt (Lq19/Lt19) + InverseLayerScope.kt (Lir7)
 *     —— 不是截图，而是「把底下的层重绘一遍」（inverse layer scope）
 *   LiquidGlassSurface.kt (kj9) 的 RenderPlan：
 *     useVibrancy / useBlur / useLens / useRuntimeShader / useInnerShadow
 *
 * 这里用 RenderNode + RenderEffect 实现：
 *   1. 建一个 RenderNode，录制「底栏背后那一层」的内容
 *   2. 给这个 node 设 BlurEffect（GPU 模糊）
 *   3. 底栏绘制时，clip 成胶囊形状，drawRenderNode
 *
 * 这与之前「CPU 截图 + box blur + AGSL」完全不同，是酷安的路子。
 */
public final class BackdropGlass {

    private final RenderNode node = new RenderNode("glass-backdrop");
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int w, h;
    private RenderEffect blurEffect;
    private boolean blurOn = true;

    public BackdropGlass() {
        node.setPosition(0, 0, 0, 0);
    }

    public void resize(int w, int h) {
        if (this.w == w && this.h == h) return;
        this.w = w; this.h = h;
        node.setPosition(0, 0, w, h);
    }

    public void setBlur(boolean on, float radiusPx) {
        blurOn = on;
        if (on && radiusPx > 0f) {
            blurEffect = RenderEffect.createBlurEffect(radiusPx, radiusPx,
                    android.graphics.Shader.TileMode.CLAMP);
            node.setRenderEffect(blurEffect);
        } else {
            node.setRenderEffect(null);
        }
    }

    /** 用回调把「底栏背后的层」录进 RenderNode。 */
    public void record(RenderAction action) {
        if (w <= 0 || h <= 0) return;
        node.beginRecording(w, h);
        action.draw(node);
        node.endRecording();
    }

    public interface RenderAction {
        void draw(RenderNode node);
    }

    /**
     * 底栏绘制时调用：把录好的 RenderNode 按给定形状裁切后画到本 Canvas 上。
     * 这就是 InverseLayerScope 的「反向重绘」。
     */
    public void drawInto(Canvas canvas, Path clipShape, float cornerRadius) {
        int save = canvas.save();
        canvas.clipPath(clipShape);
        canvas.drawRenderNode(node);
        canvas.restoreToCount(save);
    }

    public RenderNode node() { return node; }
}
