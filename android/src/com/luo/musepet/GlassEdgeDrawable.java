package com.luo.musepet;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * 液态玻璃底：半透明竖向反光填充 + 1px 内发光边 + 边缘轻微色散（青→白→品红渐变描边）。
 *
 * <p>提供 {@link #getOutline}，这样 View 的 elevation 阴影能按圆角轮廓画出来（外发光靠它）。
 */
public final class GlassEdgeDrawable extends Drawable {
    private final int fillTop, fillBottom;
    private final int edgeA, edgeMid, edgeB;
    private final float radius, strokePx;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF edgeRect = new RectF();

    public GlassEdgeDrawable(int fillTop, int fillBottom,
                             int edgeA, int edgeMid, int edgeB,
                             float radius, float strokePx) {
        this.fillTop = fillTop;
        this.fillBottom = fillBottom;
        this.edgeA = edgeA;
        this.edgeMid = edgeMid;
        this.edgeB = edgeB;
        this.radius = radius;
        this.strokePx = Math.max(1f, strokePx);
    }

    @Override
    public void draw(Canvas canvas) {
        rect.set(getBounds());
        // 半透明竖向反光填充
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                fillTop, fillBottom, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, radius, radius, fillPaint);
        // 1px 内发光 + 色散边（左上青 → 中间白 → 右下品红，低 alpha）
        float inset = strokePx / 2f;
        edgeRect.set(rect.left + inset, rect.top + inset,
                rect.right - inset, rect.bottom - inset);
        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeWidth(strokePx);
        edgePaint.setShader(new LinearGradient(edgeRect.left, edgeRect.top,
                edgeRect.right, edgeRect.bottom,
                new int[]{edgeA, edgeMid, edgeB}, new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRoundRect(edgeRect, Math.max(0f, radius - inset),
                Math.max(0f, radius - inset), edgePaint);
    }

    @Override
    public void setAlpha(int alpha) {
        // 透明度由 View 的 alpha 动画控制即可
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        fillPaint.setColorFilter(cf);
        edgePaint.setColorFilter(cf);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public void getOutline(Outline outline) {
        Rect b = getBounds();
        if (b != null && !b.isEmpty()) outline.setRoundRect(b, radius);
    }
}
