package com.luo.musepet;

import java.util.Calendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从主人交代的一句话里认出提醒时间：「明早九点叫我」「晚上8点半」「21:30」都认。
 * 纯本地解析，不联网、不调模型。认不出来就返回 0（当普通备忘）。
 */
public final class TaskTime {
    private static final Pattern TIME = Pattern.compile("([0-9]{1,2})[:：点时]([0-9]{1,2}|半)?");
    private static final long DAY_MS = 86400000L;

    private TaskTime() {}

    /** 把「九点」「十二点半」这类中文数字换成阿拉伯数字，方便统一用正则认。 */
    static String asciiDigits(String text) {
        String t = text.replace("十二", "12").replace("十一", "11").replace("十", "10");
        String[] cn = {"零", "一", "两", "二", "三", "四", "五", "六", "七", "八", "九"};
        String[] an = {"0", "1", "2", "2", "3", "4", "5", "6", "7", "8", "9"};
        for (int i = 0; i < cn.length; i++) t = t.replace(cn[i], an[i]);
        return t;
    }

    /** @return 下一次该提醒的时刻（毫秒），认不出来返回 0。 */
    public static long parse(String text, long now) {
        if (text == null || text.isEmpty()) return 0;
        Matcher m = TIME.matcher(asciiDigits(text));
        if (!m.find()) return 0;
        int hour;
        try {
            hour = Integer.parseInt(m.group(1));
        } catch (Exception e) {
            return 0;
        }
        int minute = 0;
        String mm = m.group(2);
        if (mm != null && !mm.isEmpty()) {
            if ("半".equals(mm)) minute = 30;
            else {
                try {
                    minute = Integer.parseInt(mm);
                } catch (Exception e) {
                    minute = 0;
                }
            }
        }
        if (hour > 23 || minute > 59) return 0;

        boolean nextDay = text.contains("明早") || text.contains("明晚") || text.contains("明天");
        boolean noon = text.contains("中午");
        // 「明晚10点」里的「晚」也算 PM
        boolean pm = text.contains("下午") || text.contains("晚") || text.contains("傍晚");
        if (noon && hour < 12) hour = 12;
        else if (pm && hour < 12) hour += 12;

        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        // 没说“明天”但时间已经过了，就顺延到明天
        if (nextDay || c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_YEAR, 1);
        return c.getTimeInMillis();
    }

    /** 这句话是不是要求每天重复。 */
    public static boolean repeatsDaily(String text) {
        return text != null && (text.contains("每天") || text.contains("每日"));
    }

    public static long dayMs() {
        return DAY_MS;
    }

    /** 一条任务响过之后，它的 due 应该变成什么：每日的顺延一天，一次性的归零（不再提醒）。 */
    public static long dueAfterFire(boolean daily, long due, long now) {
        return daily ? nextDaily(due, now) : 0;
    }

    /** 把“下一次该响”的时刻往后推一天（用于每日提醒）。 */
    public static long nextDaily(long due, long now) {
        long next = due + DAY_MS;
        while (next <= now) next += DAY_MS;
        return next;
    }
}
