package com.daji.glassdemo;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;

/**
 * 液态玻璃 Demo（纯 Android View 实现，不依赖 Compose）。
 *
 * 底层是「背景层」：一张可拖动的程序化位图（渐变+光斑+文字），
 * 玻璃层每帧从它当前画面里裁出自己所在区域，模糊后交给 AGSL 着色器做折射/色散/高光。
 */
public final class MainActivity extends Activity implements View.OnTouchListener {

    private FrameLayout root;
    private BackdropView backdrop;
    private TabGlassBar bottomBar;

    private GlassConfig cfg;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cfg = GlassParamStore.load(this);

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0A0E12);

        backdrop = new BackdropView(this);
        backdrop.setDragEnabled(false);
        root.addView(backdrop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        GlassLayerView.Provider provider = new GlassLayerView.Provider() {
            @Override public Bitmap snapshot() { return backdrop.snapshot(); }
            @Override public float left() { return 0f; }
            @Override public float top() { return 0f; }
        };

        // 底部胶囊导航条（液玻 Tab，带弹簧滑块）
        bottomBar = new TabGlassBar(this);
        bottomBar.setBackdrop(provider);
        bottomBar.setOnTabSelected(i -> { /* 可切换内容页 */ });
        bottomBar.setConfig(cfg);
        root.addView(bottomBar, lp(ViewGroup.LayoutParams.MATCH_PARENT, (int) dp(68), Gravity.BOTTOM,
                (int) dp(16), (int) dp(20)));

        // 提示文字
        TextView tip = new TextView(this);
        tip.setText("点底栏 Tab 看弹簧回弹");
        tip.setTextColor(0xCCFFFFFF);
        tip.setTextSize(12);
        root.addView(tip, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START, (int) dp(16), (int) dp(20)));

        // 参数按钮
        TextView gear = new TextView(this);
        gear.setText("⚙");
        gear.setTextColor(0xFFFFFFFF);
        gear.setTextSize(22);
        gear.setPadding(dp(10), dp(4), dp(10), dp(4));
        gear.setOnClickListener(v -> openPanel());
        root.addView(gear, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END, (int) dp(8), (int) dp(8)));

        setContentView(root);
    }

    private FrameLayout.LayoutParams lp(int width, int height, int gravity, int marginX, int marginY) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(width, height);
        p.gravity = gravity;
        p.leftMargin = marginX;
        p.rightMargin = marginX;
        p.topMargin = marginY;
        p.bottomMargin = marginY;
        return p;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    public boolean onTouch(View v, MotionEvent e) { return false; }

    // ── 参数抽屉 ────────────────────────────────────────────────────────
    private void openPanel() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0x66000000);
        overlay.setOnClickListener(v -> {
            GlassParamStore.save(MainActivity.this, cfg);
            root.removeView(overlay);
        });

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xEE12171D);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(20), dp(16), dp(20));
        sv.addView(col);

        addTitle(col, "玻璃参数");
        addSlider(col, "模糊半径 (dp)", 0f, 24f, cfg.blurRadiusDp, v -> { cfg.blurRadiusDp = v; apply(); });
        addSlider(col, "折射带厚度 (dp)", 0f, 40f, cfg.refractionHeightDp, v -> { cfg.refractionHeightDp = v; apply(); });
        addSlider(col, "折射位移 (px)", 0f, 48f, cfg.refractionAmount, v -> { cfg.refractionAmount = v; apply(); });
        addSlider(col, "depthEffect", 0f, 1f, cfg.depthEffect, v -> { cfg.depthEffect = v; apply(); });
        addSlider(col, "色散强度", 0f, 3f, cfg.chromaticAberration, v -> { cfg.chromaticAberration = v; apply(); });
        addSlider(col, "染色 alpha", 0f, 0.5f, cfg.tintAlpha, v -> { cfg.tintAlpha = v; apply(); });
        addSlider(col, "高光 alpha", 0f, 1f, cfg.highlightAlpha, v -> { cfg.highlightAlpha = v; apply(); });
        addSlider(col, "圆角 (dp)", 0f, 80f, cfg.cornerRadiusDp, v -> { cfg.cornerRadiusDp = v; apply(); });

        addSwitch(col, "启用模糊", cfg.blur, b -> { cfg.blur = b; apply(); });
        addSwitch(col, "启用 7 通道色散", cfg.dispersion, b -> { cfg.dispersion = b; apply(); });
        addSwitch(col, "启用边缘高光", cfg.highlight, b -> { cfg.highlight = b; apply(); });

        addTitle(col, "Tab 滑块弹簧");
        addSlider(col, "位置刚度 stiffness", 200f, 2400f, 780f, v -> bottomBar.setSpring(v, 0.56f));
        addSlider(col, "位置阻尼 ratio", 0.2f, 1.2f, 0.56f, v -> bottomBar.setSpring(780f, v));

        TextView close = new TextView(this);
        close.setText("关闭 / 保存");
        close.setTextColor(0xFFFFFFFF);
        close.setPadding(dp(12), dp(12), dp(12), dp(12));
        close.setOnClickListener(v -> {
            GlassParamStore.save(MainActivity.this, cfg);
            root.removeView(overlay);
        });
        col.addView(close);

        overlay.addView(sv, new FrameLayout.LayoutParams((int) dp(320), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
        root.addView(overlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void apply() {
        bottomBar.setConfig(cfg);
        bottomBar.invalidate();
    }

    private static GlassConfig cloneCfg(GlassConfig s) {
        GlassConfig c = new GlassConfig();
        c.blurRadiusDp = s.blurRadiusDp;
        c.refractionHeightDp = s.refractionHeightDp;
        c.refractionAmount = s.refractionAmount;
        c.depthEffect = s.depthEffect;
        c.chromaticAberration = s.chromaticAberration;
        c.dispersion = s.dispersion;
        c.blur = s.blur;
        c.highlight = s.highlight;
        c.tintAlpha = s.tintAlpha;
        c.highlightAlpha = s.highlightAlpha;
        c.cornerRadiusDp = s.cornerRadiusDp;
        return c;
    }

    private void addTitle(LinearLayout col, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(18);
        t.setPadding(0, 0, 0, dp(12));
        col.addView(t);
    }

    private interface Fn { void set(float v); }

    private void addSlider(LinearLayout col, String label, float min, float max, float value, Fn fn) {
        TextView tv = new TextView(this);
        tv.setTextColor(0xCCFFFFFF);
        tv.setTextSize(13);
        tv.setText(label + "：" + format(value));
        col.addView(tv);
        SeekBar sb = new SeekBar(this);
        sb.setMax(1000);
        sb.setProgress((int) ((value - min) / (max - min) * 1000));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float v = min + (max - min) * progress / 1000f;
                tv.setText(label + "：" + format(v));
                fn.set(v);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        col.addView(sb);
    }

    private static String format(float v) {
        return String.format(Locale.US, "%.3f", v);
    }

    private interface BFn { void set(boolean b); }

    private void addSwitch(LinearLayout col, String label, boolean value, BFn fn) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setTextColor(0xFFFFFFFF);
        sw.setChecked(value);
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> fn.set(isChecked));
        col.addView(sw);
    }

    // ── 背景层：可拖动 + 可快照 ──────────────────────────────────────
    public static final class BackdropView extends View {
        private Bitmap content;
        private float dx = 0, dy = 0;
        private float downX, downY;
        private boolean dragging;
        private boolean dragEnabled = true;

        public void setDragEnabled(boolean b) { dragEnabled = b; }

        public BackdropView(Activity ctx) {
            super(ctx);
            setWillNotDraw(false);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (w > 0 && h > 0) content = GradientBackdrop.create(w, h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (content == null) return;
            canvas.save();
            canvas.translate(dx, dy);
            canvas.drawBitmap(content, 0, 0, null);
            canvas.restore();
        }

        /** 把当前画面（含拖动位移）画到一张缓存位图并返回。 */
        public Bitmap snapshot() {
            if (content == null) return null;
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return null;
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawColor(0xFF0A0E12);
            c.save();
            c.translate(dx, dy);
            c.drawBitmap(content, 0, 0, null);
            c.restore();
            return out;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (!dragEnabled) return false;
                    dragging = true;
                    downX = e.getX() - dx;
                    downY = e.getY() - dy;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging) {
                        dx = e.getX() - downX;
                        dy = e.getY() - downY;
                        invalidate();
                        notifyGlass();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
            }
            return super.onTouchEvent(e);
        }

        private void notifyGlass() {
            if (getParent() instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) getParent();
                for (int i = 0; i < g.getChildCount(); i++) {
                    View v = g.getChildAt(i);
                    if (v instanceof GlassLayerView) v.invalidate();
                }
            }
        }
    }
}
