package com.daji.glassdemo;

import android.content.Context;
import android.content.SharedPreferences;

/** 参数持久化（可选，重启后保留）。 */
public final class GlassParamStore {
    private static final String FILE = "glass_params";

    private GlassParamStore() {}

    public static void save(Context ctx, GlassConfig c) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                .putFloat("blur", c.blurRadiusDp)
                .putFloat("rh", c.refractionHeightDp)
                .putFloat("ra", c.refractionAmount)
                .putFloat("depth", c.depthEffect)
                .putFloat("ca", c.chromaticAberration)
                .putBoolean("dispersion", c.dispersion)
                .putBoolean("blurOn", c.blur)
                .putBoolean("highlight", c.highlight)
                .putFloat("tint", c.tintAlpha)
                .putFloat("halpha", c.highlightAlpha)
                .putFloat("corner", c.cornerRadiusDp)
                .apply();
    }

    public static GlassConfig load(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        GlassConfig c = new GlassConfig();
        c.blurRadiusDp = sp.getFloat("blur", c.blurRadiusDp);
        c.refractionHeightDp = sp.getFloat("rh", c.refractionHeightDp);
        c.refractionAmount = sp.getFloat("ra", c.refractionAmount);
        c.depthEffect = sp.getFloat("depth", c.depthEffect);
        c.chromaticAberration = sp.getFloat("ca", c.chromaticAberration);
        c.dispersion = sp.getBoolean("dispersion", c.dispersion);
        c.blur = sp.getBoolean("blurOn", c.blur);
        c.highlight = sp.getBoolean("highlight", c.highlight);
        c.tintAlpha = sp.getFloat("tint", c.tintAlpha);
        c.highlightAlpha = sp.getFloat("halpha", c.highlightAlpha);
        c.cornerRadiusDp = sp.getFloat("corner", c.cornerRadiusDp);
        return c;
    }
}
