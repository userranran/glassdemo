package com.daji.glassdemo;

import android.graphics.Canvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;

/**
 * 按酷安 / Kyant backdrop 的真实架构实现的「背景采样层」。
 *
 * 逆向依据（真 dex → smali）：
 *   · LayerBackdrop.kt    (Lt19 / Lq19) 用 Compose 的 rememberGraphicsLayer() 建层
 *   · InverseLayerScope.kt (Lir7)       实现 GraphicsLayerScope，收集「怎么画这一层」的参数
 *                                       （renderEffect / shape / rotation / scale），
 *                                       画的时候反向应用
 *   · LiquidGlassTabPanelKt             底栏绘制只有 drawContent()，玻璃效果全部来自
 *                                       backdrop 层 + RenderEffect
 *
 * 在 View 体系里的等价做法：
 *   1. RenderNode 录制「底栏背后那一层」的内容
 *   2. 给 RenderNode 设置 RenderEffect（BlurEffect）
 *   3. 底栏绘制时，把录制好的 RenderNode 裁切后画进自己的 Canvas
 *
 * 得到的是「透出底下内容 + GPU 模糊」，而不是之前那种 CPU 截图 + 手写 blur + AGSL 假折射。
 */
public final class RenderBackdrop {

    private final RenderNode node = new RenderNode("glass-backdrop");
    private int width, height;
    private RenderEffect blurEffect;
    private float blurRadius;

    public RenderBackdrop(int w, int h, float blurRadiusPx) {
        width = w;
        height = h;
        blurRadius = blurRadiusPx;
        node.setPosition(0, 0, w, h);
        setBlur(blurRadiusPx);
    }

    public RenderNode getNode() { return node; }

    public void setBlur(float radiusPx) {
        blurRadius = radiusPx;
        if (radiusPx <= 0f) {
            node.setRenderEffect(null);
        } else {
            blurEffect = RenderEffect.createBlurEffect(radiusPx, radiusPx,
                    android.graphics.Shader.TileMode.CLAMP);
            node.setRenderEffect(blurEffect);
        }
    }

    public float getBlurRadius() { return blurRadius; }

    public void resize(int w, int h) {
        if (width == w && height == h) return;
        width = w; height = h;
        node.setPosition(0, 0, w, h);
    }

    /** 用回调把「底栏背后那一层」的内容画进这个 RenderNode。 */
    public void record(DrawAction action) {
        node.beginRecording(width, height);
        action.draw(node);
        node.endRecording();
    }

    public interface DrawAction {
        void draw(RenderNode node);
    }

    /** 把录制好（且带 RenderEffect 模糊）的 RenderNode 画到目标 canvas。 */
    public void draw(Canvas canvas) {
        canvas.drawRenderNode(node);
    }

    public int width() { return width; }
    public int height() { return height; }
}
