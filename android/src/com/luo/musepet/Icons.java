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
            SMILE = 11, CLOCK = 12, MUSIC = 13, PALETTE = 14, PENCIL = 15, PLUS = 16,
            FEED = 17, PAT = 18, SHAKE = 19, EYE_OFF = 20;

    private int kind;
    private int color;
    private float strokeDp = Dimens.ICON_STROKE_DP;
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

    /** 线宽按 dp 给；模板放大缩小都保持同一视觉粗细。 */
    void setStrokeDp(float v) { strokeDp = v; invalidate(); }

    @Override
    protected void onDraw(Canvas canvas) {
        float s = Math.min(getWidth(), getHeight()) / 24f;
        canvas.translate((getWidth() - 24 * s) / 2f, (getHeight() - 24 * s) / 2f);
        canvas.scale(s, s);
        paint.setColor(color);
        paint.setStrokeWidth(strokeDp * getResources().getDisplayMetrics().density / s);
        Path p = new Path();
        switch (kind) {
            case CHAT: // 圆角气泡 + 小尾巴 + 三点
                p.moveTo(5.5f, 6f);
                p.lineTo(18.5f, 6f);
                p.quadTo(20f, 6f, 20f, 7.5f);
                p.lineTo(20f, 14.5f);
                p.quadTo(20f, 16f, 18.5f, 16f);
                p.lineTo(10.5f, 16f);
                p.lineTo(7f, 19f);
                p.lineTo(7f, 16f);
                p.lineTo(5.5f, 16f);
                p.quadTo(4f, 16f, 4f, 14.5f);
                p.lineTo(4f, 7.5f);
                p.quadTo(4f, 6f, 5.5f, 6f);
                p.close();
                canvas.drawPath(p, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(8.6f, 10.8f, Dimens.ICON_DOT_R, paint);
                canvas.drawCircle(12f, 10.8f, Dimens.ICON_DOT_R, paint);
                canvas.drawCircle(15.4f, 10.8f, Dimens.ICON_DOT_R, paint);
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
                p.moveTo(3.5f, 12f);
                p.quadTo(7.5f, 6f, 12f, 6f);
                p.quadTo(16.5f, 6f, 20.5f, 12f);
                p.quadTo(16.5f, 18f, 12f, 18f);
                p.quadTo(7.5f, 18f, 3.5f, 12f);
                p.close();
                canvas.drawPath(p, paint);
                canvas.drawCircle(12f, 12f, 3.4f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12f, 12f, Dimens.ICON_DOT_R, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case MOON: // 月亮 + 小星
                p.moveTo(18.4f, 15.2f);
                p.arcTo(new RectF(4.5f, 4f, 19.5f, 19.5f), 55f, 250f, false);
                p.quadTo(14.2f, 11f, 18.4f, 15.2f);
                p.close();
                canvas.drawPath(p, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(17.8f, 6.2f, Dimens.ICON_DOT_R, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case MIC: // 麦克风
                canvas.drawRoundRect(new RectF(9.5f, 3f, 14.5f, 13f), 2.5f, 2.5f, paint);
                p.moveTo(6f, 11f);
                p.quadTo(6f, 17f, 12f, 17f);
                p.quadTo(18f, 17f, 18f, 11f);
                canvas.drawPath(p, paint);
                canvas.drawLine(12f, 17f, 12f, 20f, paint);
                canvas.drawLine(8.5f, 20f, 15.5f, 20f, paint);
                break;
            case SEND: // 纸飞机
                p.moveTo(20f, 4.5f);
                p.lineTo(10.5f, 14f);
                p.moveTo(20f, 4.5f);
                p.lineTo(14f, 19.5f);
                p.lineTo(10.5f, 14f);
                p.lineTo(4.5f, 10.5f);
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
                p.moveTo(6.5f, 16.5f);
                p.quadTo(6.5f, 9f, 12f, 6.5f);
                p.quadTo(17.5f, 9f, 17.5f, 16.5f);
                p.lineTo(19f, 18.5f);
                p.lineTo(5f, 18.5f);
                p.close();
                canvas.drawPath(p, paint);
                canvas.drawLine(12f, 6.5f, 12f, 5f, paint);
                p.reset();
                p.moveTo(10.5f, 20.6f);
                p.quadTo(12f, 21.6f, 13.5f, 20.6f);
                canvas.drawPath(p, paint);
                break;
            case PERSON: // 她
                canvas.drawCircle(12f, 8.4f, 3.6f, paint);
                p.moveTo(5.5f, 20f);
                p.quadTo(6f, 14.5f, 12f, 14.5f);
                p.quadTo(18f, 14.5f, 18.5f, 20f);
                canvas.drawPath(p, paint);
                break;
            case SMILE: // 她一直在
                canvas.drawCircle(12f, 12f, 9f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(9.2f, 10f, Dimens.ICON_DOT_R, paint);
                canvas.drawCircle(14.8f, 10f, Dimens.ICON_DOT_R, paint);
                paint.setStyle(Paint.Style.STROKE);
                p.moveTo(8.4f, 14.2f);
                p.quadTo(12f, 17.4f, 15.6f, 14.2f);
                canvas.drawPath(p, paint);
                break;
            case CLOCK: // 聊天记录 / 时间
                canvas.drawCircle(12f, 12f, 9f, paint);
                canvas.drawLine(12f, 7f, 12f, 12f, paint);
                canvas.drawLine(12f, 12f, 15.5f, 14f, paint);
                break;
            case MUSIC: // 她的声音
                p.moveTo(9.5f, 18f);
                p.lineTo(9.5f, 6f);
                p.lineTo(17.5f, 4.5f);
                p.lineTo(17.5f, 16.5f);
                canvas.drawPath(p, paint);
                canvas.drawCircle(7.5f, 18f, 2.2f, paint);
                canvas.drawCircle(15.5f, 16.5f, 2.2f, paint);
                break;
            case PALETTE: // 小屋外观
                p.moveTo(12f, 4.5f);
                p.quadTo(20f, 4.5f, 20f, 12f);
                p.quadTo(20f, 19.5f, 12f, 19.5f);
                p.quadTo(4f, 19.5f, 4f, 12f);
                p.quadTo(4f, 4.5f, 12f, 4.5f);
                canvas.drawPath(p, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(9f, 9f, Dimens.ICON_DOT_R, paint);
                canvas.drawCircle(15f, 9f, Dimens.ICON_DOT_R, paint);
                canvas.drawCircle(8f, 15f, Dimens.ICON_DOT_R, paint);
                canvas.drawCircle(15f, 15f, Dimens.ICON_DOT_R, paint);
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
            case FEED: // 喂她：碗 + 两缕热气
                p.moveTo(4.5f, 12.5f);
                p.lineTo(19.5f, 12.5f);
                p.quadTo(19.5f, 19.5f, 12f, 19.5f);
                p.quadTo(4.5f, 19.5f, 4.5f, 12.5f);
                p.close();
                canvas.drawPath(p, paint);
                p.reset();
                p.moveTo(9.4f, 9.6f);
                p.quadTo(10.2f, 8.6f, 9.4f, 7.4f);
                p.moveTo(14.6f, 9.6f);
                p.quadTo(15.4f, 8.6f, 14.6f, 7.4f);
                canvas.drawPath(p, paint);
                break;
            case PAT: // 摸头：摊开的手掌
                p.moveTo(8.2f, 13.4f);
                p.lineTo(8.2f, 8.6f);
                p.quadTo(8.2f, 7.2f, 9.6f, 7.2f);
                p.quadTo(11f, 7.2f, 11f, 8.6f);
                p.lineTo(11f, 11.7f);
                p.lineTo(11f, 6.9f);
                p.quadTo(11f, 5.5f, 12.4f, 5.5f);
                p.quadTo(13.8f, 5.5f, 13.8f, 6.9f);
                p.lineTo(13.8f, 11.7f);
                p.lineTo(13.8f, 7.9f);
                p.quadTo(13.8f, 6.5f, 15.2f, 6.5f);
                p.quadTo(16.6f, 6.5f, 16.6f, 7.9f);
                p.lineTo(16.6f, 13.2f);
                p.lineTo(16.6f, 12.6f);
                p.quadTo(16.6f, 11.2f, 18f, 11.2f);
                p.quadTo(19.4f, 11.2f, 19.4f, 12.6f);
                p.lineTo(19.4f, 16f);
                p.quadTo(19.4f, 20.6f, 14.2f, 20.6f);
                p.lineTo(13.2f, 20.6f);
                p.quadTo(10.7f, 20.6f, 9.2f, 18.2f);
                p.lineTo(7.2f, 14.8f);
                p.quadTo(6.6f, 13.6f, 7.8f, 13.1f);
                p.quadTo(8f, 13f, 8.2f, 13.4f);
                p.close();
                canvas.drawPath(p, paint);
                break;
            case SHAKE: // 摇一摇：手机 + 两侧弧
                canvas.drawRoundRect(new RectF(8.5f, 4f, 15.5f, 20f), 2.6f, 2.6f, paint);
                p.moveTo(5.2f, 8.6f);
                p.quadTo(3.4f, 12f, 5.2f, 15.4f);
                p.moveTo(18.8f, 8.6f);
                p.quadTo(20.6f, 12f, 18.8f, 15.4f);
                canvas.drawPath(p, paint);
                break;
            case EYE_OFF: // 隐藏：闭上的眼睛
                p.moveTo(3.5f, 12f);
                p.quadTo(7.5f, 6f, 12f, 6f);
                p.quadTo(16.5f, 6f, 20.5f, 12f);
                p.quadTo(16.5f, 18f, 12f, 18f);
                p.quadTo(7.5f, 18f, 3.5f, 12f);
                p.close();
                canvas.drawPath(p, paint);
                canvas.drawCircle(12f, 12f, 3.4f, paint);
                p.reset();
                p.moveTo(4.6f, 4.4f);
                p.lineTo(19.4f, 19.6f);
                canvas.drawPath(p, paint);
                break;
            default:
                canvas.drawCircle(12f, 12f, 7f, paint);
        }
    }
}
