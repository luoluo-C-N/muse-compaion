package com.luo.musepet;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * 自绘简洁线条图标（不用 emoji 当图标）：24 单位网格，圆头线条，糖果贴纸配色由调用方给。
 */
class IconView extends View {
    static final int CHAT = 1, HOME = 2, EYE = 3, MOON = 4, MIC = 5,
            SEND = 6, HEART = 7, BOOK = 8, BELL = 9, PERSON = 10,
            SMILE = 11, CLOCK = 12, MUSIC = 13, PALETTE = 14, PENCIL = 15, PLUS = 16;

    private int kind;
    private int color;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    IconView(Context ctx, int kind, int color) {
        super(ctx);
        this.kind = kind;
        this.color = color;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    void setKind(int k) { kind = k; invalidate(); }
    void setColor(int c) { color = c; invalidate(); }

    @Override
    protected void onDraw(Canvas canvas) {
        float s = Math.min(getWidth(), getHeight()) / 24f;
        canvas.translate((getWidth() - 24 * s) / 2f, (getHeight() - 24 * s) / 2f);
        canvas.scale(s, s);
        paint.setColor(color);
        paint.setStrokeWidth(1.9f);
        Path p = new Path();
        switch (kind) {
            case CHAT: // 圆角气泡 + 小尾巴 + 两点
                p.moveTo(4.5f, 5f);
                p.lineTo(19.5f, 5f);
                p.quadTo(21f, 5f, 21f, 6.5f);
                p.lineTo(21f, 14f);
                p.quadTo(21f, 15.5f, 19.5f, 15.5f);
                p.lineTo(10f, 15.5f);
                p.lineTo(6f, 19.5f);
                p.lineTo(6f, 15.5f);
                p.lineTo(4.5f, 15.5f);
                p.quadTo(3f, 15.5f, 3f, 14f);
                p.lineTo(3f, 6.5f);
                p.quadTo(3f, 5f, 4.5f, 5f);
                p.close();
                canvas.drawPath(p, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(8.5f, 10.2f, 1.15f, paint);
                canvas.drawCircle(12f, 10.2f, 1.15f, paint);
                canvas.drawCircle(15.5f, 10.2f, 1.15f, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case HOME: // 小屋：屋顶 + 屋身 + 小门
                p.moveTo(4f, 11f);
                p.lineTo(12f, 4.5f);
                p.lineTo(20f, 11f);
                canvas.drawPath(p, paint);
                p.reset();
                p.moveTo(6.5f, 9.5f);
                p.lineTo(6.5f, 19f);
                p.quadTo(6.5f, 20f, 7.5f, 20f);
                p.lineTo(16.5f, 20f);
                p.quadTo(17.5f, 20f, 17.5f, 19f);
                p.lineTo(17.5f, 9.5f);
                canvas.drawPath(p, paint);
                p.reset();
                p.moveTo(10f, 20f);
                p.lineTo(10f, 15f);
                p.quadTo(10f, 14f, 11f, 14f);
                p.lineTo(13f, 14f);
                p.quadTo(14f, 14f, 14f, 15f);
                p.lineTo(14f, 20f);
                canvas.drawPath(p, paint);
                break;
            case EYE: // 邪王真眼：眼眶 + 瞳孔
                p.moveTo(2.5f, 12f);
                p.quadTo(7f, 5.5f, 12f, 5.5f);
                p.quadTo(17f, 5.5f, 21.5f, 12f);
                p.quadTo(17f, 18.5f, 12f, 18.5f);
                p.quadTo(7f, 18.5f, 2.5f, 12f);
                p.close();
                canvas.drawPath(p, paint);
                canvas.drawCircle(12f, 12f, 3.4f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12f, 12f, 1.3f, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case MOON: // 月亮 + 小星
                p.moveTo(19f, 15.5f);
                p.arcTo(new RectF(4f, 3.5f, 20.5f, 20f), 55f, 250f, false);
                p.quadTo(14.5f, 11f, 19f, 15.5f);
                p.close();
                canvas.drawPath(p, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(18.6f, 5.6f, 1.1f, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case MIC: // 麦克风
                canvas.drawRoundRect(new RectF(9.5f, 3f, 14.5f, 13f), 2.5f, 2.5f, paint);
                p.moveTo(6f, 11f);
                p.quadTo(6f, 17f, 12f, 17f);
                p.quadTo(18f, 17f, 18f, 11f);
                canvas.drawPath(p, paint);
                canvas.drawLine(12f, 17f, 12f, 20.5f, paint);
                canvas.drawLine(8.5f, 20.5f, 15.5f, 20.5f, paint);
                break;
            case SEND: // 纸飞机
                p.moveTo(21f, 3.5f);
                p.lineTo(10.5f, 14f);
                p.moveTo(21f, 3.5f);
                p.lineTo(14.5f, 20.5f);
                p.lineTo(10.5f, 14f);
                p.lineTo(3.5f, 10f);
                p.close();
                canvas.drawPath(p, paint);
                break;
            case HEART:
                p.moveTo(12f, 20f);
                p.cubicTo(5f, 15.5f, 3.5f, 11.5f, 3.5f, 8.8f);
                p.cubicTo(3.5f, 6f, 5.6f, 4.2f, 8f, 4.2f);
                p.cubicTo(9.8f, 4.2f, 11.2f, 5.2f, 12f, 6.6f);
                p.cubicTo(12.8f, 5.2f, 14.2f, 4.2f, 16f, 4.2f);
                p.cubicTo(18.4f, 4.2f, 20.5f, 6f, 20.5f, 8.8f);
                p.cubicTo(20.5f, 11.5f, 19f, 15.5f, 12f, 20f);
                p.close();
                canvas.drawPath(p, paint);
                break;
            case BOOK: // 记忆小本子
                p.moveTo(6f, 4f);
                p.lineTo(17f, 4f);
                p.quadTo(18.5f, 4f, 18.5f, 5.5f);
                p.lineTo(18.5f, 18.5f);
                p.quadTo(18.5f, 20f, 17f, 20f);
                p.lineTo(6f, 20f);
                p.close();
                canvas.drawPath(p, paint);
                canvas.drawLine(6f, 4f, 6f, 20f, paint);
                canvas.drawLine(9.5f, 8.5f, 15.5f, 8.5f, paint);
                canvas.drawLine(9.5f, 12f, 15.5f, 12f, paint);
                break;
            case BELL: // 交代小铃铛
                p.moveTo(6f, 16.5f);
                p.quadTo(6f, 8f, 12f, 5.5f);
                p.quadTo(18f, 8f, 18f, 16.5f);
                p.lineTo(19.5f, 18.5f);
                p.lineTo(4.5f, 18.5f);
                p.close();
                canvas.drawPath(p, paint);
                canvas.drawLine(12f, 5.5f, 12f, 3.8f, paint);
                p.reset();
                p.moveTo(10f, 21f);
                p.quadTo(12f, 22.2f, 14f, 21f);
                canvas.drawPath(p, paint);
                break;
            case PERSON: // 她
                canvas.drawCircle(12f, 8f, 3.8f, paint);
                p.moveTo(5f, 20.5f);
                p.quadTo(5.5f, 14.5f, 12f, 14.5f);
                p.quadTo(18.5f, 14.5f, 19f, 20.5f);
                canvas.drawPath(p, paint);
                break;
            case SMILE: // 她一直在
                canvas.drawCircle(12f, 12f, 9f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(9f, 10f, 1.1f, paint);
                canvas.drawCircle(15f, 10f, 1.1f, paint);
                paint.setStyle(Paint.Style.STROKE);
                p.moveTo(8.2f, 14.2f);
                p.quadTo(12f, 17.6f, 15.8f, 14.2f);
                canvas.drawPath(p, paint);
                break;
            case CLOCK: // 聊天记录 / 时间
                canvas.drawCircle(12f, 12f, 9f, paint);
                canvas.drawLine(12f, 7f, 12f, 12f, paint);
                canvas.drawLine(12f, 12f, 15.5f, 14f, paint);
                break;
            case MUSIC: // 她的声音
                p.moveTo(9f, 18f);
                p.lineTo(9f, 6f);
                p.lineTo(17f, 4.5f);
                p.lineTo(17f, 16.5f);
                canvas.drawPath(p, paint);
                canvas.drawCircle(7f, 18f, 2.2f, paint);
                canvas.drawCircle(15f, 16.5f, 2.2f, paint);
                break;
            case PALETTE: // 小屋外观
                p.moveTo(12f, 4.5f);
                p.quadTo(20f, 4.5f, 20f, 12f);
                p.quadTo(20f, 19.5f, 12f, 19.5f);
                p.quadTo(4f, 19.5f, 4f, 12f);
                p.quadTo(4f, 4.5f, 12f, 4.5f);
                canvas.drawPath(p, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(9f, 9f, 1.3f, paint);
                canvas.drawCircle(15f, 9f, 1.3f, paint);
                canvas.drawCircle(8f, 15f, 1.3f, paint);
                canvas.drawCircle(15f, 15f, 1.3f, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case PENCIL: // 她的设定
                p.moveTo(5f, 19f);
                p.lineTo(7f, 12.5f);
                p.lineTo(16f, 4f);
                p.lineTo(20f, 8f);
                p.lineTo(11.5f, 16.5f);
                p.close();
                canvas.drawPath(p, paint);
                canvas.drawLine(7f, 12.5f, 11.5f, 16.5f, paint);
                break;
            case PLUS: // 添加
                canvas.drawLine(12f, 5f, 12f, 19f, paint);
                canvas.drawLine(5f, 12f, 19f, 12f, paint);
                break;
            default:
                canvas.drawCircle(12f, 12f, 7f, paint);
        }
    }
}
