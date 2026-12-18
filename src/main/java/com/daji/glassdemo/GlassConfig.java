package com.daji.glassdemo;

/** 玻璃参数，对应酷安 LiquidGlassStyle/Optics 里的字段。 */
public final class GlassConfig {
    public float blurRadiusDp = 9f;       // 模糊半径
    public float refractionHeightDp = 16f; // 折射带厚度（从边缘往内多少像素算作“弯曲区”）
    public float refractionAmount = 18f;   // 边缘最大位移（px）
    public float depthEffect = 0.18f;      // 向中心的额外偏移权重
    public float chromaticAberration = 0.9f; // 色散强度
    public boolean dispersion = true;      // 是否启用 7 通道色散
    public boolean blur = true;            // 是否先模糊
    public boolean highlight = true;       // 是否叠边缘高光
    public float tintAlpha = 0.10f;        // 玻璃整体染色
    public float highlightAlpha = 0.55f;   // 边缘高光强度
    public float cornerRadiusDp = 28f;
}
