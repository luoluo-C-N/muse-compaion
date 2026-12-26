package com.luo.musepet;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/**
 * 小屋舞台背景的装饰层：几颗星点 + 几片花瓣，用 Canvas 画。
 * 原来是用 ✿ ✦ 两个字符摆的，字体会随系统变，位置也靠 dp 死摆；
 * 这里改成按屏幕比例定位、带透明度的柔和小装饰，看起来更干净。
 */
public class StageBackdrop extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** 星点：x, y, 半径（占短边比例）, 颜色, 透明度 */
    private final float[][] stars = {
            {0.12f, 0.12f, 0.018f, 0xFFF7A8C4, 0.75f},
            {0.86f, 0.16f, 0.014f, 0xFFB79CED, 0.70f},
            {0.20f, 0.30f, 0.011f, 0xFFE56AA0, 0.55f},
            {0.78f, 0.36f, 0.016f, 0xFFB79CED, 0.65f},
            {0.92f, 0.52f, 0.012f, 0xFFF7A8C4, 0.55f},
            {0.06f, 0.44f, 0.013f, 0xFFE56AA0, 0.60f},
    };
    /** 花瓣：x, y, 长轴, 短轴, 旋转角, 颜色, 透明度 */
    private final float[][] petals = {
            {0.16f, 0.20f, 0.034f, 0.016f, 30f, 0xFFF7A8C4, 0.55f},
            {0.70f, 0.14f, 0.030f, 0.014f, -20f, 0xFFB79CED, 0.50f},
            {0.88f, 0.40f, 0.028f, 0.013f, 55f, 0xFFF7A8C4, 0.45f},
            {0.10f, 0.62f, 0.032f, 0.015f, -35f, 0xFFE56AA0, 0.45f},
            {0.60f, 0.48f, 0.026f, 0.012f, 20f, 0xFFB79CED, 0.40f},
    };

    public StageBackdrop(Context c) {
        super(c);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float unit = Math.min(w, h);

        for (float[] s : stars) {
            paint.setColor((int) s[3]);
            paint.setAlpha((int) (s[4] * 255));
            drawStar(canvas, w * s[0], h * s[1], unit * s[2]);
        }
        for (float[] p : petals) {
            paint.setColor((int) p[5]);
            paint.setAlpha((int) (p[6] * 255));
            canvas.save();
            canvas.rotate(p[4], w * p[0], h * p[1]);
            float rx = unit * p[2];
            float ry = unit * p[3];
            canvas.drawOval(w * p[0] - rx, h * p[1] - ry, w * p[0] + rx, h * p[1] + ry, paint);
            canvas.restore();
        }
    }

    /** 四角星。 */
    private void drawStar(Canvas canvas, float cx, float cy, float r) {
        Path path = new Path();
        float inner = r * 0.32f;
        path.moveTo(cx, cy - r);
        path.lineTo(cx + inner, cy - inner);
        path.lineTo(cx + r, cy);
        path.lineTo(cx + inner, cy + inner);
        path.lineTo(cx, cy + r);
        path.lineTo(cx - inner, cy + inner);
        path.lineTo(cx - r, cy);
        path.lineTo(cx - inner, cy - inner);
        path.close();
        canvas.drawPath(path, paint);
    }
}
