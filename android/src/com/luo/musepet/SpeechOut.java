package com.luo.musepet;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.speech.tts.TextToSpeech;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * 让她出声：系统 TTS 本机合成，或按 OpenAI 兼容接口在线合成后本地播放。
 *
 * <p>只负责「把一句话念出来」。该不该念（开关、暂停、免打扰、夜间小声）由调用方过门槛，
 * 这样朗读不会自己偷偷判断状态，也不会绕过服务里的静音规则。
 */
final class SpeechOut {
    private final Context context;
    private final Prefs prefs;
    private final Handler main;

    private TextToSpeech tts;
    private boolean ttsReady = false;
    private MediaPlayer player;
    /** 在线合成的代次：新一句顶掉旧的，迟到音频不播。 */
    private volatile int gen = 0;

    SpeechOut(Context context, Prefs prefs, Handler main) {
        this.context = context;
        this.prefs = prefs;
        this.main = main;
    }

    /** 念一句。在线模式失败会自动退回系统 TTS，不会哑掉。 */
    void speak(String text) {
        if (text == null || text.isEmpty()) return;
        if ("online".equals(prefs.ttsMode())) {
            speakOnline(text);
            return;
        }
        speakSystem(text);
    }

    /** 停掉当前播放并释放资源：服务销毁、重复连上时都要调。 */
    void release() {
        gen++;
        if (tts != null) {
            try { tts.stop(); tts.shutdown(); } catch (Exception ignored) {}
            tts = null;
            ttsReady = false;
        }
        if (player != null) {
            try { player.release(); } catch (Exception ignored) {}
            player = null;
        }
    }

    /** 系统自带 TTS：本机合成、不联网。 */
    private void speakSystem(String text) {
        try {
            if (tts == null) {
                tts = new TextToSpeech(context, status -> {
                    if (status != TextToSpeech.SUCCESS) { ttsReady = false; return; }
                    try {
                        tts.setLanguage(Locale.CHINA);
                        ttsReady = true;
                    } catch (Exception ignored) { ttsReady = false; }
                });
            }
            if (ttsReady) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "muse");
        } catch (Exception ignored) {}
    }

    /** 在线 TTS：按 OpenAI 兼容的 /v1/audio/speech 请求，拿回 mp3 本地播放。 */
    private void speakOnline(String text) {
        final String endpoint = prefs.ttsEndpoint();
        if (endpoint == null || endpoint.isEmpty()) { speakSystem(text); return; }
        // Key 不能明文走 http：只允许 https，本机/局域网调试地址除外
        String ep = endpoint.trim().toLowerCase(Locale.ROOT);
        boolean local = ep.startsWith("http://127.0.0.1") || ep.startsWith("http://localhost")
                || ep.startsWith("http://192.168.") || ep.startsWith("http://10.");
        if (!ep.startsWith("https://") && !local) { speakSystem(text); return; }
        final String key = prefs.ttsKey(), model = prefs.ttsModel(), voice = prefs.ttsVoice();
        final int mine = ++gen;
        new Thread(() -> {
            try {
                byte[] audio = fetchTts(endpoint, key, model, voice, text);
                if (mine != gen) return;   // 已有更新的一句，旧音频丢弃
                if (audio == null || audio.length == 0) {
                    main.post(() -> { if (mine == gen) speakSystem(text); });
                    return;
                }
                File f = new File(context.getCacheDir(), "muse_tts.mp3");
                try (FileOutputStream out = new FileOutputStream(f)) { out.write(audio); }
                main.post(() -> { if (mine == gen) playAudioFile(f); else f.delete(); });
            } catch (Exception e) {
                main.post(() -> { if (mine == gen) speakSystem(text); });   // 在线失败别哑掉
            }
        }).start();
    }

    private static byte[] fetchTts(String endpoint, String key, String model, String voice, String text) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(endpoint).openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setRequestProperty("Content-Type", "application/json");
            if (key != null && !key.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + key);
            c.setDoOutput(true);
            byte[] body = TtsRequest.body(model, voice, text).getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = c.getOutputStream()) { out.write(body); }
            int code = c.getResponseCode();
            if (code >= 400) return null;
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] tmp = new byte[8192];
                int n;
                while ((n = in.read(tmp)) > 0) {
                    buf.write(tmp, 0, n);
                    if (buf.size() > 10 * 1024 * 1024) return null;   // 异常大的音频不要
                }
                return buf.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }

    private void playAudioFile(File f) {
        try {
            if (player != null) { try { player.release(); } catch (Exception ignored) {} player = null; }
            player = new MediaPlayer();
            player.setDataSource(f.getAbsolutePath());
            player.setOnCompletionListener(mp -> {
                try { mp.release(); } catch (Exception ignored) {}
                if (player == mp) player = null;
                f.delete();
            });
            player.setOnErrorListener((mp, what, extra) -> { f.delete(); return true; });
            player.prepare();
            player.start();
        } catch (Exception ignored) { f.delete(); }
    }
}
