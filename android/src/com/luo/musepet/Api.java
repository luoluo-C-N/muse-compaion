package com.luo.musepet;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class Api {
    public static final String BASE = "https://example.com/companion";

    private static HttpURLConnection conn(String path, String method, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(8000);
        c.setReadTimeout(12000);
        if (token != null && !token.isEmpty()) {
            c.setRequestProperty("Authorization", "Bearer " + token);
        }
        return c;
    }

    private static JSONObject readJson(HttpURLConnection c) throws Exception {
        InputStream in = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
        if (in == null) return new JSONObject();
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        }
        String s = sb.toString().trim();
        return s.isEmpty() ? new JSONObject() : new JSONObject(s);
    }

    /** 同 postJson，但 HTTP >=400 时抛异常，方便调用方做成功/失败反馈与退避。 */
    public static JSONObject postJsonChecked(String path, JSONObject body, String token) throws Exception {
        HttpURLConnection c = conn(path, "POST", token);
        c.setRequestProperty("Content-Type", "application/json");
        c.setDoOutput(true);
        try (OutputStream out = c.getOutputStream()) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = c.getResponseCode();
        JSONObject res = readJson(c);
        if (code >= 400) throw new java.io.IOException("HTTP " + code);
        return res;
    }

    public static JSONObject postJson(String path, JSONObject body, String token) throws Exception {
        HttpURLConnection c = conn(path, "POST", token);
        c.setRequestProperty("Content-Type", "application/json");
        c.setDoOutput(true);
        try (OutputStream out = c.getOutputStream()) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        return readJson(c);
    }

    public static JSONObject getJson(String path, String token) throws Exception {
        HttpURLConnection c = conn(path, "GET", token);
        int code = c.getResponseCode();
        JSONObject res = readJson(c);
        if (code >= 400) throw new java.io.IOException("HTTP " + code);
        return res;
    }

    public static void uploadFrame(byte[] jpeg, String mode, String app, String appName, String token) throws Exception {
        HttpURLConnection c = conn("/frame", "POST", token);
        c.setRequestProperty("Content-Type", "image/jpeg");
        c.setRequestProperty("X-Mode", mode);
        c.setRequestProperty("X-App", app == null ? "" : app);
        try { c.setRequestProperty("X-App-Name", java.net.URLEncoder.encode(appName == null ? "" : appName, "UTF-8")); } catch (Exception ignored) {}
        c.setRequestProperty("X-Taken-At", String.valueOf(System.currentTimeMillis()));
        c.setDoOutput(true);
        try (OutputStream out = c.getOutputStream()) {
            out.write(jpeg);
        }
        int code = c.getResponseCode();
        readJson(c);
        if (code >= 400) throw new java.io.IOException("HTTP " + code);
    }

    /** 通知留意：把「某 App 来了通知」（可选带标题/正文）递上去。内容服务端只放内存。 */
    public static void postNotice(JSONObject body, String token) {
        if (token == null || token.isEmpty()) return;
        new Thread(() -> {
            try { postJson("/notice", body, token); } catch (Exception ignored) {}
        }).start();
    }

    public static void postState(Prefs prefs, boolean watching) {
        String token = prefs.token();
        if (token.isEmpty()) return;
        new Thread(() -> {
            try {
                JSONObject b = new JSONObject();
                b.put("watching", watching);
                b.put("mode", prefs.mode());
                b.put("muted_until", prefs.mutedUntil());
                b.put("paused", prefs.paused());
                b.put("record_only", prefs.recordOnly());
                b.put("night_quiet", prefs.nightQuiet());
                b.put("effective_mode", prefs.effectiveMode());
                b.put("memory_enabled", prefs.memoryEnabled());
                b.put("recall_enabled", prefs.recallEnabled());
                b.put("busy", PetService.isBusy());
                try {
                    long now = System.currentTimeMillis();
                    CompanionState cs = CompanionState.parse(prefs.companionState(), now);
                    cs.advance(now);
                    b.put("mood_valence", cs.valence);
                    b.put("mood_energy", cs.energy);
                    b.put("mood_closeness", cs.closeness);
                    b.put("mood_thought", cs.thought(now));
                    b.put("mood_activity", cs.activity);
                } catch (Exception ignored) {}
                try {
                    long now = System.currentTimeMillis();
                    CompanionState cs = CompanionState.parse(prefs.companionState(), now);
                    cs.advance(now);
                    b.put("mood_valence", cs.valence);
                    b.put("mood_energy", cs.energy);
                    b.put("mood_closeness", cs.closeness);
                    b.put("mood_thought", cs.thought(now));
                    b.put("mood_activity", cs.activity);
                } catch (Exception ignored) {}
                b.put("hourly_cap", prefs.hourlyCap() >= 0 ? prefs.hourlyCap() : JSONObject.NULL);
                postJson("/state", b, token);
            } catch (Exception ignored) {
            }
        }).start();
    }
}
