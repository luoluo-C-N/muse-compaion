package com.luo.musepet;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/**
 * 通知留意：只旁听「哪个 App 来了通知」，绝不点通知、不回复、不打开界面。
 *
 * <p>档位由主人在设置页逐个 App 授权：{@code remind} 只递一句「有通知」，
 * {@code content} 才把标题与正文发给 Muse。内容不落库——服务端只放内存、10 分钟过期，
 * 不写 history、不进记忆；锁屏、暂停、银行/支付类一律不看。
 */
public class NoticeService extends NotificationListenerService {
    /** 同一个 App 最快 20 秒才递一次，免得被连续消息打爆。 */
    private static final long PER_APP_COOLDOWN_MS = 20_000;
    private static final int SEEN_APPS_MAX = 20;

    private final Map<String, Long> lastSentAt = new HashMap<>();

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            if (sbn == null) return;
            String pkg = sbn.getPackageName();
            if (pkg == null || pkg.isEmpty() || pkg.equals(getPackageName())) return;
            // 常驻通知（音乐/下载/前台服务）与分组摘要不是「来消息」，不递
            if (sbn.isOngoing()) return;
            if (sbn.getNotification() != null
                    && (sbn.getNotification().flags & android.app.Notification.FLAG_GROUP_SUMMARY) != 0) return;

            Prefs prefs = new Prefs(this);
            if (!prefs.noticeEnabled()) return;
            if (prefs.isBlacklisted(pkg)) return;            // 银行/支付/自己：永远不碰
            if (prefs.paused()) return;
            KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            if (km != null && km.isKeyguardLocked()) return;  // 锁屏暂停

            String appName = labelOf(pkg);
            noteSeenApp(prefs, pkg, appName);                 // 只记包名与名字，供设置页挑选

            String level = prefs.noticeLevel(pkg);
            if ("off".equals(level)) return;
            long now = System.currentTimeMillis();
            Long last = lastSentAt.get(pkg);
            if (last != null && now - last < PER_APP_COOLDOWN_MS) return;

            String token = prefs.token();
            if (token.isEmpty()) return;

            JSONObject body = new JSONObject();
            body.put("pkg", pkg);
            body.put("app_name", appName);
            body.put("level", level);
            if ("content".equals(level)) {
                Bundle ex = sbn.getNotification() == null ? null : sbn.getNotification().extras;
                String title = str(ex, android.app.Notification.EXTRA_TITLE);
                String text = str(ex, android.app.Notification.EXTRA_BIG_TEXT);
                if (text.isEmpty()) text = str(ex, android.app.Notification.EXTRA_TEXT);
                if (title.isEmpty() && text.isEmpty()) return;   // 没内容就别打扰
                if (looksSecret(title) || looksSecret(text)) return; // 验证码/密码/长卡号：整条不递
                body.put("title", title);
                body.put("text", text);
            }
            lastSentAt.put(pkg, now);
            Api.postNotice(body, token);
        } catch (Exception ignored) {
        }
    }

    /** 秘密文本粗筛：验证码、密码提示、长数字串（卡号/身份证）一律不递。 */
    private static boolean looksSecret(String t) {
        if (t == null || t.isEmpty()) return false;
        if (t.contains("验证码") || t.contains("校验码") || t.contains("动态码")
                || t.contains("密码") || t.contains("口令")) return true;
        return java.util.regex.Pattern.compile("\\d{12,}").matcher(t.replaceAll("[\\s-]", "")).find();
    }

    private static String str(Bundle ex, String key) {
        if (ex == null) return "";
        CharSequence cs = ex.getCharSequence(key);
        return cs == null ? "" : cs.toString().trim();
    }

    private String labelOf(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    /** 记住最近来过通知的 App（头插入、去重、封顶），只用于设置页的选择列表。 */
    private void noteSeenApp(Prefs prefs, String pkg, String name) {
        try {
            JSONArray arr = new JSONArray(prefs.noticeSeen());
            JSONArray out = new JSONArray();
            out.put(new JSONObject().put("pkg", pkg).put("name", name));
            for (int i = 0; i < arr.length() && out.length() < SEEN_APPS_MAX; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null || pkg.equals(o.optString("pkg"))) continue;
                if (o.optString("pkg").isEmpty()) continue;
                out.put(o);
            }
            prefs.setNoticeSeen(out.toString());
        } catch (Exception ignored) {}
    }
}
