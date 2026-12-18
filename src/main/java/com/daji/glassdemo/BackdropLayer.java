package com.daji.glassdemo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * 背景层（页面内容）。给用户看，也给底栏采样。
 *
 * 酷安的做法（逆向结果）：用 Compose 的 rememberGraphicsLayer() 建一个 layer，
 * 底栏要玻璃效果时，通过 InverseLayerScope 把「这层怎么画的」回调再执行一遍，
 * 也就是「反向重绘」——不是截屏。
 *
 * 在 View 体系里等价做法：底栏画自己时，直接把本 View 的内容再画一遍到自己的
 * Canvas（用 clip 裁成胶囊形状），然后叠 RenderEffect 模糊。
 */
public final class BackdropLayer extends View {

    private Bitmap content;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public BackdropLayer(Context c) {
        super(c);
        setWillNotDraw(false);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w > 0 && h > 0) content = GradientBackdrop.create(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (content != null) canvas.drawBitmap(content, 0, 0, paint);
    }

    /** 把页面内容重绘到给定 Canvas（底栏采样用）。 */
    public void drawContent(Canvas canvas) {
        if (content != null) canvas.drawBitmap(content, 0, 0, paint);
    }

    public Bitmap content() { return content; }
    public boolean isReady() { return content != null; }
}
