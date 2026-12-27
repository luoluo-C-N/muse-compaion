package com.luo.musepet;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.widget.FrameLayout;

/**
 * 玻璃卡容器：在内容之上叠一层「动态高光」——一条斜向白带横扫卡面。
 * 用 dispatchDraw 画，避免在 WRAP_CONTENT 的 FrameLayout 里塞 MATCH_PARENT 子视图把高度撑开。
 */
public final class GlassCardView extends FrameLayout {
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float bandW;
    private float sheenX = Float.NaN;

    public GlassCardView(Context c, float bandWidthPx) {
        super(c);
        this.bandW = Math.max(1f, bandWidthPx);
    }

    /** 高光带的左缘 x（像素）。NaN = 不画。 */
    public void setSheenX(float x) {
        sheenX = x;
        invalidate();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (Float.isNaN(sheenX)) return;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (sheenX > w || sheenX + bandW < 0) return;
        sheen.setShader(new LinearGradient(sheenX, 0, sheenX + bandW, h,
                new int[]{0x00FFFFFF, 0x33FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, sheen);
    }
}
