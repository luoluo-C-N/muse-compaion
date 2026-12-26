package com.luo.musepet;

import java.util.Locale;

/**
 * 情绪 → 姿势底座 + 表情层。
 *
 * <p>参考实现里角色有 10 种情绪，我们只有 6 张姿势图（idle/talk/think/surprise/happy/sleep），
 * 而且素材不随仓库走。所以这里把「情绪」和「素材」解耦：情绪先映射到最接近的底座，
 * 再叠一层程序化的表情（染色 + 轻微动作）把差别补出来——不新增任何图片资源，
 * 以后真补了对应姿势，只要改 {@link #pose} 的返回值就行。
 *
 * <p>纯逻辑，不依赖 Android，可以直接单测。
 */
public final class Emotions {
    public static final String IDLE = "idle";
    public static final String TALK = "talk";
    public static final String THINK = "think";
    public static final String SURPRISE = "surprise";
    public static final String HAPPY = "happy";
    public static final String SLEEP = "sleep";

    public static final int EFFECT_NONE = 0;
    public static final int EFFECT_SHAKE = 1;   // 生气：左右小幅抖
    public static final int EFFECT_SINK = 2;    // 难过/担心：整体往下一沉
    public static final int EFFECT_BOB = 3;     // 害羞/得意：轻轻上浮

    /** 服务端会下发的 10 种情绪（对齐参考实现的词表）。 */
    public static final String[] ALL = {
            "calm", "happy", "shy", "sad", "angry", "surprised", "confused", "smug", "sleepy", "worried",
    };

    private Emotions() {}

    public static boolean known(String emotion) {
        if (emotion == null) return false;
        String e = normalize(emotion);
        for (String a : ALL) if (a.equals(e)) return true;
        // 兼容旧值
        return "idle".equals(e) || "talk".equals(e) || "think".equals(e)
                || "surprise".equals(e) || "sleep".equals(e);
    }

    /** 统一成小写；旧词表里的 surprise/sleep 归一到新词。 */
    public static String normalize(String emotion) {
        if (emotion == null) return TALK;
        String e = emotion.trim().toLowerCase(Locale.ROOT);
        if (e.isEmpty()) return TALK;
        if ("surprise".equals(e)) return "surprised";
        if ("sleep".equals(e)) return "sleepy";
        return e;
    }

    /** 这个情绪用哪张现有姿势做底座。未知情绪退回 talk。 */
    public static String pose(String emotion) {
        switch (normalize(emotion)) {
            case "calm": return IDLE;
            case "happy": return HAPPY;
            case "shy": return HAPPY;
            case "sad": return IDLE;
            case "angry": return IDLE;
            case "surprised": return SURPRISE;
            case "confused": return THINK;
            case "smug": return HAPPY;
            case "sleepy": return SLEEP;
            case "worried": return IDLE;
            case "idle": return IDLE;
            case "think": return THINK;
            case "talk": return TALK;
            default: return TALK;
        }
    }

    /** 表情层的染色（含 alpha；0 = 不染色）。 */
    public static int tint(String emotion) {
        switch (normalize(emotion)) {
            case "shy": return 0x3AFF9EC4;       // 粉：脸红
            case "sad": return 0x38708FBF;       // 蓝灰：低落
            case "worried": return 0x308FA9A0;   // 青灰：担心
            case "angry": return 0x38E05252;     // 红：生气
            case "sleepy": return 0x2A8A7FBF;    // 淡紫：困
            case "smug": return 0x22FFCF6B;      // 暖黄：得意
            default: return 0;
        }
    }

    /** 表情层的动作。 */
    public static int effect(String emotion) {
        switch (normalize(emotion)) {
            case "angry": return EFFECT_SHAKE;
            case "sad": return EFFECT_SINK;
            case "worried": return EFFECT_SINK;
            case "shy": return EFFECT_BOB;
            case "smug": return EFFECT_BOB;
            default: return EFFECT_NONE;
        }
    }

    /** 说话结束后回到哪种姿势（困/静的时候应该睡）。 */
    public static String restingPose(boolean sleepyHead) {
        return sleepyHead ? SLEEP : IDLE;
    }
}
