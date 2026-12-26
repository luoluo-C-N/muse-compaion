package com.luo.musepet;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/**
 * 交代页空状态的小插画：一只纸船 + 水波，奶油粉线条。
 * 自己画，不用素材（参考实现也是线条插画）。
 */
public class BoatView extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wave = new Paint(Paint.ANTI_ALIAS_FLAG);

    public BoatView(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2.5f * d);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setColor(0xFFF7A8C4);
        wave.setStyle(Paint.Style.STROKE);
        wave.setStrokeWidth(2f * d);
        wave.setStrokeCap(Paint.Cap.ROUND);
        wave.setColor(0xFFE7DBFF);
    }

    /** 跟随主题：船身用强调色，水波用弱化色，暗色下才不会突然冒出一块粉。 */
    public void setColors(int hull, int water) {
        line.setColor(hull);
        wave.setColor(water);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        // 船身：上沿 + 弧形船底
        Path hull = new Path();
        hull.moveTo(w * 0.18f, h * 0.58f);
        hull.lineTo(w * 0.82f, h * 0.58f);
        hull.lineTo(w * 0.68f, h * 0.72f);
        hull.lineTo(w * 0.32f, h * 0.72f);
        hull.close();
        canvas.drawPath(hull, line);

        // 帆：两个三角
        Path sail = new Path();
        sail.moveTo(w * 0.50f, h * 0.16f);
        sail.lineTo(w * 0.50f, h * 0.58f);
        canvas.drawPath(sail, line);
        Path sail2 = new Path();
        sail2.moveTo(w * 0.50f, h * 0.22f);
        sail2.lineTo(w * 0.72f, h * 0.52f);
        sail2.lineTo(w * 0.50f, h * 0.52f);
        canvas.drawPath(sail2, line);

        // 水波：两行
        for (int row = 0; row < 2; row++) {
            float y = h * (0.80f + row * 0.08f);
            Path p = new Path();
            p.moveTo(w * 0.12f, y);
            p.cubicTo(w * 0.28f, y - h * 0.05f, w * 0.38f, y + h * 0.05f, w * 0.52f, y);
            p.cubicTo(w * 0.64f, y - h * 0.05f, w * 0.78f, y + h * 0.05f, w * 0.88f, y);
            canvas.drawPath(p, wave);
        }
    }
}
