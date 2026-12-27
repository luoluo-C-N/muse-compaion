package com.luo.musepet;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * 页面底：主题竖向渐变 + 两团极光柔光（右上强调色、左下浅强调色）。
 * 半透明玻璃卡需要底下有光可透；颜色全部来自当前主题，不写死色值。
 */
public final class AuroraDrawable extends Drawable {
    private final int top, bottom, accent, accentSoft;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public AuroraDrawable(int pageTop, int pageBottom, int accent, int accentSoft) {
        this.top = pageTop;
        this.bottom = pageBottom;
        this.accent = accent;
        this.accentSoft = accentSoft;
    }

    private static int withAlpha(int color, int alpha) {
        return ((alpha & 0xFF) << 24) | (color & 0x00FFFFFF);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        int w = b.width(), h = b.height();
        if (w <= 0 || h <= 0) return;
        // 主渐变
        paint.setShader(new LinearGradient(0, b.top, 0, b.bottom, top, bottom, Shader.TileMode.CLAMP));
        canvas.drawRect(b, paint);
        // 右上柔光（强调色）
        paint.setShader(new RadialGradient(b.left + w * 0.82f, b.top + h * 0.10f,
                Math.max(w, h) * 0.55f, withAlpha(accent, 0x3A), 0x00000000,
                Shader.TileMode.CLAMP));
        canvas.drawRect(b, paint);
        // 左下柔光（浅强调色）
        paint.setShader(new RadialGradient(b.left + w * 0.15f, b.top + h * 0.95f,
                Math.max(w, h) * 0.45f, withAlpha(accentSoft, 0x48), 0x00000000,
                Shader.TileMode.CLAMP));
        canvas.drawRect(b, paint);
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        paint.setColorFilter(cf);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
