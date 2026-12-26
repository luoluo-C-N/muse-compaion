package com.luo.musepet;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class Prefs {
    private final SharedPreferences sp;

    public Prefs(Context c) {
        sp = c.getSharedPreferences("musepet", Context.MODE_PRIVATE);
    }

    public int petSize() { return sp.getInt("pet_size", 0); } // 0小(默认64dp) 1中 2大
    public void setPetSize(int v) { sp.edit().putInt("pet_size", v).apply(); }

    public String token() { return sp.getString("token", ""); }
    public void setToken(String t) { sp.edit().putString("token", t).apply(); }

    public String mode() { return sp.getString("mode", "daily"); }
    public void setMode(String m) { sp.edit().putString("mode", m).apply(); }

    public long mutedUntil() { return sp.getLong("muted_until", 0); }
    public void setMutedUntil(long v) { sp.edit().putLong("muted_until", v).apply(); }

    public boolean paused() { return sp.getBoolean("paused", false); }
    public void setPaused(boolean v) { sp.edit().putBoolean("paused", v).apply(); }

    public long lastSeq() { return sp.getLong("last_seq", 0); }
    public void setLastSeq(long v) { sp.edit().putLong("last_seq", v).apply(); }

    public String extraBlacklist() { return sp.getString("blacklist", ""); }
    public void setExtraBlacklist(String v) { sp.edit().putString("blacklist", v).apply(); }

    public boolean recordOnly() { return sp.getBoolean("record_only", false); }
    public void setRecordOnly(boolean v) { sp.edit().putBoolean("record_only", v).apply(); }

    /** 自动想起：开着时服务端把最近 5 条记忆随 pending 一起给 Muse。 */
    public boolean recallEnabled() { return sp.getBoolean("recall_enabled", true); }
    public void setRecallEnabled(boolean v) { sp.edit().putBoolean("recall_enabled", v).apply(); }

    public boolean memoryEnabled() { return sp.getBoolean("memory_enabled", false); }
    public void setMemoryEnabled(boolean v) { sp.edit().putBoolean("memory_enabled", v).apply(); }

    // ---- 让她出声（系统 TTS，本机合成，不联网）----
    public boolean ttsEnabled() { return sp.getBoolean("tts_enabled", false); }
    public void setTtsEnabled(boolean v) { sp.edit().putBoolean("tts_enabled", v).apply(); }

    /** 每小时最多说几句：-1 跟随档位默认，0 不限，1–60 自定义。 */
    public int hourlyCap() { return sp.getInt("hourly_cap", -1); }
    public void setHourlyCap(int v) { sp.edit().putInt("hourly_cap", v).apply(); }

    // ---- 在线 TTS（OpenAI 兼容 /v1/audio/speech），默认用系统自带 ----
    public String ttsMode() { return sp.getString("tts_mode", "system"); }
    public void setTtsMode(String v) { sp.edit().putString("tts_mode", v).apply(); }
    public String ttsEndpoint() { return sp.getString("tts_endpoint", ""); }
    public void setTtsEndpoint(String v) { sp.edit().putString("tts_endpoint", v).apply(); }
    public String ttsKey() { return sp.getString("tts_key", ""); }
    public void setTtsKey(String v) { sp.edit().putString("tts_key", v).apply(); }
    public String ttsModel() { return sp.getString("tts_model", "tts-1"); }
    public void setTtsModel(String v) { sp.edit().putString("tts_model", v).apply(); }
    public String ttsVoice() { return sp.getString("tts_voice", "alloy"); }
    public void setTtsVoice(String v) { sp.edit().putString("tts_voice", v).apply(); }

    /** 小屋外观：pink（默认）/ mint / lilac。 */
    /** 小屋外观背景图（本地文件 URI，选过才有）与压暗程度（0–60，百分比）。 */
    public String bgUri() { return sp.getString("bg_uri", ""); }
    public void setBgUri(String v) { sp.edit().putString("bg_uri", v == null ? "" : v).apply(); }
    public int bgDim() { return sp.getInt("bg_dim", 20); }
    public void setBgDim(int v) { sp.edit().putInt("bg_dim", Math.max(0, Math.min(60, v))).apply(); }

    /** 规则式陪伴状态（心情/精力/亲密度），存成一行文本。 */
    public String companionState() { return sp.getString("companion_state", ""); }
    public void setCompanionState(String v) { sp.edit().putString("companion_state", v).apply(); }

    /** 聊天样式：bubble（默认，气泡）/ plain（纯文字）。 */
    public String chatStyle() { return sp.getString("chat_style", "bubble"); }
    public void setChatStyle(String v) { sp.edit().putString("chat_style", v).apply(); }

    public String themeKey() { return sp.getString("theme_key", "ink_blue"); }
    /** 一次性：老装（奶油粉/暮夜紫）迁到新的暗色主题，只迁一次。 */
    public boolean nightMigrated() { return sp.getBoolean("theme_night_migrated", false); }
    public void setNightMigrated(boolean v) { sp.edit().putBoolean("theme_night_migrated", v).apply(); }
    public void setThemeKey(String v) { sp.edit().putString("theme_key", v).apply(); }

    /** 你们的关系：累计互动次数（喂她、摸头、聊几句、摇一摇）。只存本机。 */
    public int intimacy() { return sp.getInt("intimacy", 0); }
    public void addIntimacy(int n) { sp.edit().putInt("intimacy", Math.max(0, Math.min(9999, intimacy() + n))).apply(); }

    /** 门廊黑名单：按名字屏蔽某人的明信片（只存本机）。 */
    public String blockedNames() { return sp.getString("blocked_names", ""); }
    public void setBlockedNames(String v) { sp.edit().putString("blocked_names", v).apply(); }
    public boolean isBlocked(String name) {
        if (name == null || name.isEmpty()) return false;
        for (String n : blockedNames().split("[,\n]")) if (n.trim().equals(name)) return true;
        return false;
    }
    public void blockName(String name) {
        if (name == null || name.isEmpty() || isBlocked(name)) return;
        String cur = blockedNames();
        setBlockedNames(cur.isEmpty() ? name : cur + "," + name);
    }
    public void unblockName(String name) {
        java.util.List<String> keep = new java.util.ArrayList<>();
        for (String n : blockedNames().split("[,\n]")) if (!n.trim().isEmpty() && !n.trim().equals(name)) keep.add(n.trim());
        setBlockedNames(String.join(",", keep));
    }

    public boolean nightQuiet() { return sp.getBoolean("night_quiet", true); }
    public void setNightQuiet(boolean v) { sp.edit().putBoolean("night_quiet", v).apply(); }

    /** 夜间 23:00-07:00 自动降为安静节奏，不改用户档位设置。 */
    public String effectiveMode() {
        if (nightQuiet()) {
            int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
            if (h >= 23 || h < 7) return "quiet";
        }
        return mode();
    }
    public boolean isNightQuietNow() { return nightQuiet() && !"quiet".equals(mode()) && "quiet".equals(effectiveMode()); }

    // ---- 通知留意：默认全关、名单为空 ----
    public boolean noticeEnabled() { return sp.getBoolean("notice_enabled", false); }
    public void setNoticeEnabled(boolean v) { sp.edit().putBoolean("notice_enabled", v).apply(); }

    /** 每个 App 的档位：off / remind（只提醒）/ content（看内容），存成紧凑 JSON。 */
    public String noticeMap() { return sp.getString("notice_map", "{}"); }
    private void setNoticeMap(String v) { sp.edit().putString("notice_map", v).apply(); }

    public String noticeLevel(String pkg) {
        try { return new org.json.JSONObject(noticeMap()).optString(pkg, "off"); }
        catch (Exception e) { return "off"; }
    }

    public void setNoticeLevel(String pkg, String level) {
        try {
            org.json.JSONObject o = new org.json.JSONObject(noticeMap());
            if ("off".equals(level)) o.remove(pkg); else o.put(pkg, level);
            setNoticeMap(o.toString());
        } catch (Exception ignored) {}
    }

    /** 最近来过通知的 App（只有包名与显示名，不含任何内容），给设置页挑选用。 */
    public String noticeSeen() { return sp.getString("notice_seen", "[]"); }
    public void setNoticeSeen(String v) { sp.edit().putString("notice_seen", v).apply(); }

    // ---- 门廊：外出名片与明信片手账（都只存在本机）----
    public String cardName() { return sp.getString("card_name", "Muse"); }
    public void setCardName(String v) { sp.edit().putString("card_name", v).apply(); }
    public String cardLine() { return sp.getString("card_line", "陪你看屏幕的那只"); }
    public void setCardLine(String v) { sp.edit().putString("card_line", v).apply(); }
    public String cardTags() { return sp.getString("card_tags", ""); }
    public void setCardTags(String v) { sp.edit().putString("card_tags", v).apply(); }
    public String postcardsJson() { return sp.getString("postcards", "[]"); }
    public void setPostcardsJson(String v) { sp.edit().putString("postcards", v).apply(); }

    public String tasksJson() { return sp.getString("tasks", "[]"); }
    public void setTasksJson(String v) { sp.edit().putString("tasks", v).apply(); }

    public String lastLine() { return sp.getString("last_line", ""); }
    public void setLastLine(String v) { sp.edit().putString("last_line", v).apply(); }
    public String hiddenMemory() { return sp.getString("hidden_memory", ""); }
    public void setHiddenMemory(String v) { sp.edit().putString("hidden_memory", v).apply(); }
    public int drawerState() { return sp.getInt("drawer_state", 0); } // 0舞台 1半屏记录 2全屏记录
    public void setDrawerState(int v) { sp.edit().putInt("drawer_state", v).apply(); }

    public int petX() { return sp.getInt("pet_x", -1); }
    public int petY() { return sp.getInt("pet_y", -1); }
    public void setPetPos(int x, int y) { sp.edit().putInt("pet_x", x).putInt("pet_y", y).apply(); }

    public static long intervalMs(String mode) {
        switch (mode) {
            case "quiet": return 60_000;
            case "roast": return 15_000;
            case "together": return 8_000;
            case "daily":
            default: return 30_000;
        }
    }

    public static final Set<String> DEFAULT_BLACKLIST = new HashSet<>(Arrays.asList(
            "com.eg.android.AlipayGphone",      // 支付宝
            "com.unionpay",                     // 云闪付
            "com.icbc",                         // 工商银行
            "com.chinamworld.main",             // 建设银行
            "com.android.bankabc",              // 农业银行
            "com.boc.bocsoft.mobilebank",       // 中国银行
            "cmb.pb",                           // 招商银行
            "com.bankcomm.Bankcomm",            // 交通银行
            "com.psbc.mobilebank",              // 邮储银行
            "com.cib.cibmb",                    // 兴业银行
            "com.spdbccc.app",                  // 浦发信用卡
            "com.webank.wemoney",               // 微众银行
            "com.mybank.android.phone",         // 网商银行
            "com.paypal.android.p2pmobile",     // PayPal
            "com.google.android.apps.walletnfcrel", // Google Wallet
            "com.luo.musepet"                   // 自己
    ));

    public boolean isBlacklisted(String pkg) {
        if (pkg == null) return true;
        if (DEFAULT_BLACKLIST.contains(pkg)) return true;
        String extra = extraBlacklist();
        if (!extra.isEmpty()) {
            for (String p : extra.split("[,\\s]+")) {
                if (p.trim().equals(pkg)) return true;
            }
        }
        return false;
    }
}
