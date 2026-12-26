package com.luo.musepet;

/**
 * 规则式陪伴状态（借自 dsh-Go 的 state.js，数值一样）：
 * 心情 valence 0–1、精力 energy 0–1、亲密度 closeness 0–1。
 * 会随时间自然回落：valence 半衰期 40 分钟回 0.25，energy 2 小时回 0.75；
 * 每个事件类型 30 秒冷却；亲密度每 6 小时最多 +0.01。
 *
 * <p>纯逻辑，不依赖 Android，可以直接单测。
 */
public final class CompanionState {
    public static final String[] EVENTS = {"visit", "pet", "snack", "play", "rest"};
    public static final long COOLDOWN_MS = 30_000;
    public static final long GAIN_INTERVAL_MS = 6 * 3600_000L;
    private static final long MIN = 60_000L, HOUR = 3600_000L;

    public double valence = 0.25;
    public double energy = 0.75;
    public double closeness = 0;
    public String activity = "idle";
    public long activityUntil = 0;
    public long lastVisitAt = 0;
    public long lastInteractionAt = 0;
    public long anchorAt = 0;
    public long lastGainAt = 0;
    public long[] lastEvents = new long[EVENTS.length];

    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }
    private static double relax(double v, double target, long elapsed, long halfLife) {
        return target + (v - target) * Math.pow(2, -(double) elapsed / halfLife);
    }
    private static int idx(String type) {
        for (int i = 0; i < EVENTS.length; i++) if (EVENTS[i].equals(type)) return i;
        return -1;
    }

    public static CompanionState initial(long now) {
        CompanionState s = new CompanionState();
        s.anchorAt = now;
        return s;
    }

    /** 让状态走到 now（时间不倒退；过了 activityUntil 就回 idle）。 */
    public CompanionState advance(long now) {
        long at = Math.max(now, anchorAt);
        long elapsed = at - anchorAt;
        valence = relax(valence, 0.25, elapsed, 40 * MIN);
        energy = relax(energy, 0.75, elapsed, 2 * HOUR);
        anchorAt = at;
        if (activityUntil != 0 && at >= activityUntil) {
            activity = "idle";
            activityUntil = 0;
        }
        return this;
    }

    /** 应用一个事件；冷却中返回 false 且不改状态。 */
    public boolean applyEvent(String type, long now) {
        int i = idx(type);
        if (i < 0) return false;
        advance(now);
        long at = anchorAt;
        if (lastEvents[i] != 0 && at - lastEvents[i] < COOLDOWN_MS) return false;
        lastEvents[i] = at;
        if ("visit".equals(type)) lastVisitAt = at;
        else lastInteractionAt = at;
        if ("visit".equals(type)) valence += 0.04;
        if ("pet".equals(type)) valence += 0.06;
        if ("snack".equals(type)) {
            valence += 0.05;
            energy += 0.03;
            activity = "snack";
            activityUntil = at + 45_000L;
        }
        if ("play".equals(type)) {
            valence += 0.08;
            energy -= 0.04;
            activity = "play";
            activityUntil = at + 90_000L;
        }
        if ("rest".equals(type)) {
            activity = "rest";
            activityUntil = at + 15 * MIN;
        }
        if (!"rest".equals(type) && (lastGainAt == 0 || at - lastGainAt >= GAIN_INTERVAL_MS)) {
            closeness = clamp(closeness + 0.01);
            lastGainAt = at;
        }
        valence = clamp(valence);
        energy = clamp(energy);
        return true;
    }

    /** 她现在的念头（给状态胶囊/表情用）。 */
    public String thought(long now) {
        advance(now);
        if ("snack".equals(activity)) return "enjoy-snack";
        if ("play".equals(activity)) return "enjoy-play";
        if ("rest".equals(activity)) return "rest";
        if (energy < 0.4) return "take-it-easy";
        return "enjoy-company";
    }

    public String serialize() {
        StringBuilder sb = new StringBuilder();
        sb.append("v=").append(valence).append(";e=").append(energy).append(";c=").append(closeness);
        sb.append(";a=").append(activity).append(";au=").append(activityUntil);
        sb.append(";lv=").append(lastVisitAt).append(";li=").append(lastInteractionAt);
        sb.append(";an=").append(anchorAt).append(";lg=").append(lastGainAt);
        sb.append(";le=");
        for (int i = 0; i < lastEvents.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(lastEvents[i]);
        }
        return sb.toString();
    }

    public static CompanionState parse(String text, long now) {
        CompanionState s = initial(now);
        if (text == null || text.isEmpty()) return s;
        try {
            for (String part : text.split(";")) {
                int eq = part.indexOf('=');
                if (eq <= 0) continue;
                String k = part.substring(0, eq);
                String v = part.substring(eq + 1);
                switch (k) {
                    case "v": s.valence = clamp(Double.parseDouble(v)); break;
                    case "e": s.energy = clamp(Double.parseDouble(v)); break;
                    case "c": s.closeness = clamp(Double.parseDouble(v)); break;
                    case "a": s.activity = v; break;
                    case "au": s.activityUntil = Long.parseLong(v); break;
                    case "lv": s.lastVisitAt = Long.parseLong(v); break;
                    case "li": s.lastInteractionAt = Long.parseLong(v); break;
                    case "an": s.anchorAt = Long.parseLong(v); break;
                    case "lg": s.lastGainAt = Long.parseLong(v); break;
                    case "le": {
                        String[] nums = v.split(",");
                        for (int i = 0; i < nums.length && i < s.lastEvents.length; i++) {
                            s.lastEvents[i] = Long.parseLong(nums[i]);
                        }
                        break;
                    }
                    default: break;
                }
            }
        } catch (Exception ignored) {
            return initial(now);
        }
        return s;
    }
}
