package com.luo.musepet;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;

/**
 * 液态玻璃材质（iOS 26 风格）的令牌与绘制。
 *
 * <p>要点：半透明低饱和填充（上亮下暗一点反光）、1px 内发光白边、
 * 24–32 圆角、400ms 形变入场、按下形变 0.96、弹窗用系统 blur-behind 做背景模糊。
 *
 * <p>纯数值 + 一个 drawable 构造，不依赖具体页面；深色主题会自动加深玻璃（alpha 更高）。
 */
public final class Glass {
    /** 卡片圆角（24–32 档）。 */
    public static final int CARD_RX = 24;
    /** 弹窗玻璃卡圆角。 */
    public static final int DIALOG_RX = 28;
    /** 背景模糊半径（dp）——系统 blur-behind，API 31+ 生效，浅色可略低。 */
    public static final int BLUR_DP = 20;
    /** 1px 内发光白边：浅色 30% 白，暗色 20% 白。 */
    public static final int STROKE_LIGHT = 0x4DFFFFFF;
    public static final int STROKE_DARK = 0x33FFFFFF;
    /** 全屏磨砂遮罩。 */
    public static final int SCRIM = 0x66000000;

    /** 形变/入场时长（ms）与按下形变比例。 */
    public static final int MORPH_MS = 400;
    /** 收起动画时长。 */
    public static final int EXIT_MS = 160;
    public static final int PRESS_MS = 110;
    public static final float PRESS_SCALE = 0.96f;

    private Glass() {}

    /** 半透明玻璃填充：浅色 ~72%，暗色 ~80%（深色更实，避免发灰）。 */
    public static int fill(int cardColor, boolean dark) {
        int a = dark ? 0xCC : 0xB8;
        return (a << 24) | (cardColor & 0x00FFFFFF);
    }

    public static int stroke(boolean dark) {
        return dark ? STROKE_DARK : STROKE_LIGHT;
    }

    /** 换 alpha（保留 RGB）。 */
    public static int withAlpha(int color, int alpha) {
        return ((alpha & 0xFF) << 24) | (color & 0x00FFFFFF);
    }

    /**
     * 一张玻璃卡：竖向轻微反光渐变 + 1px 内发光白边。
     *
     * @param radiusPx  圆角像素
     * @param strokePx  边宽像素（传 dp(1)）
     */
    public static GradientDrawable card(int cardColor, boolean dark, float radiusPx, float strokePx) {
        GradientDrawable g = new GradientDrawable();
        int fill = fill(cardColor, dark);
        int a = Color.alpha(fill);
        int top = withAlpha(fill, Math.min(255, a + 16));
        int bottom = withAlpha(fill, Math.max(0, a - 10));
        g.setColors(new int[]{top, bottom});
        g.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
        g.setCornerRadius(radiusPx);
        g.setStroke(Math.max(1, Math.round(strokePx)), stroke(dark));
        return g;
    }
}
