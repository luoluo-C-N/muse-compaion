package com.luo.musepet;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.HardwareBuffer;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * 只读传话载体：看屏幕 -> 传给 Muse；Muse 气泡 -> 显示回来。
 * 严格只读：本类不包含任何点击、输入、手势等操控代码。
 */
public class PetService extends AccessibilityService {
    private static volatile PetService instance;

    public static boolean isRunning() { return instance != null; }

    private Prefs prefs;
    private WindowManager wm;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Executor bg = Executors.newCachedThreadPool();

    private FrameLayout petView;
    private ImageView petImage;
    private TextView petNameCapsule;
    private TextView petStateCapsule;
    private View petStatusDot;
    private ObjectAnimator breathAnim;
    private boolean petPeeked = true;
    private boolean talking = false;
    private String talkingEmotion = "talk";
    private int currentSprite = 0;
    private boolean petOnLeft = false;
    private volatile boolean online = true;
    private Runnable halfHideRunnable;
    private TextView bubbleTime;
    private WindowManager.LayoutParams petParams;
    private FrameLayout menuView;
    // 让她出声：系统 TTS 本机合成，不联网、不发第三方
    private android.speech.tts.TextToSpeech tts;
    private boolean ttsReady = false;
    private android.media.MediaPlayer ttsPlayer;
    private volatile int ttsGen = 0;   // 在线 TTS 代次：新一句顶掉旧的，迟到音频不播
    private LinearLayout bubbleView;
    private TextView bubbleText;
    private EditText replyEdit;

    private volatile String foregroundPkg = "";
    private float[] lastGrid = null;
    private volatile long lastUploadAt = 0;
    private volatile long uploadBackoffUntil = 0;
    private volatile int uploadFailures = 0;
    private volatile int pollFailures = 0;
    private volatile double captureMultiplier = 1.0; // 没人接话时服务端下发放慢倍率
    /** 当前是否在打字（输入法窗口可见）。服务端据此在安静/日常档做到“忙时等她”。 */
    private static volatile boolean busyNow = false;
    private boolean lastBusyPosted = false;
    static boolean isBusy() { return busyNow; }
    private long lastStatePostAt = 0;
    private WindowManager.LayoutParams bubbleParams;
    private boolean loopsStarted = false;
    private Runnable bubbleHide;
    private Runnable menuAutoClose;
    private long menuOpenedAt = 0;
    private IconView micSendIcon;
    private LinearLayout bubbleCards;
    private FrameLayout micCircle;
    // 悬浮层听写：系统 SpeechRecognizer，结果只填进「回她一句」，不自动发送
    private android.speech.SpeechRecognizer overlaySpeech;
    private boolean overlayListening = false;
    private int bubbleBaseY = -1;
    private View thinkingView;
    private Runnable thinkingHide;
    private String lastStateLabel = "";
    private Runnable stateCapsuleHide;
    private int bubbleGen = 0;      // 气泡请求代次：菜单打开/气泡关闭时作废待显示的气泡，保证互斥
    private long bubbleShownAt = 0;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private GradientDrawable sticker(int color, int radiusDp, int strokeColor) {
        GradientDrawable d = rounded(color, radiusDp);
        d.setStroke(dp(2), strokeColor);
        return d;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        if (prefs == null) prefs = new Prefs(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        ensurePetVisible();
        ensureLoops();
        Api.postState(prefs, true);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence pkg = event.getPackageName();
            if (pkg != null) {
                String p = pkg.toString();
                if (!p.equals(getPackageName()) && !"com.android.systemui".equals(p)) {
                    if (!p.equals(foregroundPkg)) {
                        lastGrid = null; // 换了应用，下一帧必看
                        foregroundPkg = p;
                        handler.post(this::petPeekReaction); // 切换应用时探头看一眼
                    }
                }
                handler.post(this::ensurePetVisible);
            }
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onUnbind(Intent intent) {
        cleanup();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        cleanup();
        super.onDestroy();
    }

    /** 让她出声：懒加载系统 TTS（只在开关打开后才会初始化）。 */
    private void speak(String text) { speakInternal(text, false); }

    /** 试听用：跳过静音/夜间等限制，直接念一句。 */
    static void previewSpeak(String text) {
        PetService s = instance;
        if (s != null) s.speakInternal(text, true);
    }

    private void speakInternal(String text, boolean force) {
        if (text == null || text.isEmpty()) return;
        if (!force) {
            if (!prefs.ttsEnabled()) return;
            if (prefs.paused()) return;
            if (System.currentTimeMillis() < prefs.mutedUntil()) return;
            if (prefs.isNightQuietNow()) return;   // 夜里小声陪，不出声
        }
        if ("online".equals(prefs.ttsMode())) {
            speakOnline(text);
            return;
        }
        speakSystem(text);
    }

    /** 系统自带 TTS：本机合成、不联网。 */
    private void speakSystem(String text) {
        try {
            if (tts == null) {
                tts = new android.speech.tts.TextToSpeech(this, status -> {
                    if (status != android.speech.tts.TextToSpeech.SUCCESS) { ttsReady = false; return; }
                    try {
                        tts.setLanguage(java.util.Locale.CHINA);
                        ttsReady = true;
                    } catch (Exception ignored) { ttsReady = false; }
                });
            }
            if (ttsReady) tts.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "muse");
        } catch (Exception ignored) {}
    }

    /** 在线 TTS：按 OpenAI 兼容的 /v1/audio/speech 请求，拿回 mp3 本地播放。失败自动退回系统 TTS。 */
    private void speakOnline(String text) {
        final String endpoint = prefs.ttsEndpoint();
        if (endpoint == null || endpoint.isEmpty()) { speakSystem(text); return; }
        // Key 不能明文走 http：只允许 https，本机/局域网调试地址除外
        String ep = endpoint.trim().toLowerCase(java.util.Locale.ROOT);
        boolean local = ep.startsWith("http://127.0.0.1") || ep.startsWith("http://localhost")
                || ep.startsWith("http://192.168.") || ep.startsWith("http://10.");
        if (!ep.startsWith("https://") && !local) { speakSystem(text); return; }
        final String key = prefs.ttsKey(), model = prefs.ttsModel(), voice = prefs.ttsVoice();
        final int gen = ++ttsGen;
        new Thread(() -> {
            try {
                byte[] audio = fetchTts(endpoint, key, model, voice, text);
                if (gen != ttsGen) return;   // 已有更新的一句，旧音频丢弃
                if (audio == null || audio.length == 0) {
                    handler.post(() -> { if (gen == ttsGen) speakSystem(text); });
                    return;
                }
                java.io.File f = new java.io.File(getCacheDir(), "muse_tts.mp3");
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) { out.write(audio); }
                handler.post(() -> { if (gen == ttsGen) playAudioFile(f); else f.delete(); });
            } catch (Exception e) {
                handler.post(() -> { if (gen == ttsGen) speakSystem(text); });   // 在线失败别哑掉
            }
        }).start();
    }

    private static byte[] fetchTts(String endpoint, String key, String model, String voice, String text) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(endpoint).openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setRequestProperty("Content-Type", "application/json");
            if (key != null && !key.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + key);
            c.setDoOutput(true);
            byte[] body = TtsRequest.body(model, voice, text).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            try (java.io.OutputStream out = c.getOutputStream()) { out.write(body); }
            int code = c.getResponseCode();
            if (code >= 400) return null;
            try (java.io.InputStream in = c.getInputStream()) {
                java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                byte[] tmp = new byte[8192];
                int n;
                while ((n = in.read(tmp)) > 0) { buf.write(tmp, 0, n); if (buf.size() > 10 * 1024 * 1024) return null; }
                return buf.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }

    private void playAudioFile(java.io.File f) {
        try {
            if (ttsPlayer != null) { try { ttsPlayer.release(); } catch (Exception ignored) {} ttsPlayer = null; }
            ttsPlayer = new android.media.MediaPlayer();
            ttsPlayer.setDataSource(f.getAbsolutePath());
            ttsPlayer.setOnCompletionListener(mp -> { try { mp.release(); } catch (Exception ignored) {} if (ttsPlayer == mp) ttsPlayer = null; f.delete(); });
            ttsPlayer.setOnErrorListener((mp, what, extra) -> { f.delete(); return true; });
            ttsPlayer.prepare();
            ttsPlayer.start();
        } catch (Exception ignored) { f.delete(); }
    }

    /** 录屏备用采集：和主路线同一套门槛，失败即不看。 */
    static boolean projectionAllowed() {
        PetService s = instance;
        if (s == null || s.prefs == null) return false;
        try {
            if (s.prefs.paused()) return false;
            if (System.currentTimeMillis() < s.prefs.mutedUntil()) return false;
            KeyguardManager km = (KeyguardManager) s.getSystemService(Context.KEYGUARD_SERVICE);
            if (km != null && km.isKeyguardLocked()) return false;
            if (s.isKeyboardVisible()) return false;
            if (s.hasSensitiveNode()) return false;
            String pkg = s.foregroundPkg;
            if (pkg == null || pkg.isEmpty() || s.prefs.isBlacklisted(pkg) || s.isSystemUi(pkg)) return false;
            return true;
        } catch (Exception e) { return false; }
    }
    static String projectionPkg() {
        PetService s = instance;
        return s == null || s.foregroundPkg == null ? "" : s.foregroundPkg;
    }

    /** 旋转屏幕后把悬浮小人重新夹回新屏幕范围内。 */
    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        try {
            if (petParams == null || petView == null || wm == null) return;
            int sw = getResources().getDisplayMetrics().widthPixels;
            int sh = getResources().getDisplayMetrics().heightPixels;
            petParams.y = Math.max(dp(30), Math.min(petParams.y, sh - dp(petH() + 20)));
            petParams.x = petPeeked ? peekedX() : halfHiddenX();
            wm.updateViewLayout(petView, petParams);
            updatePetState();
        } catch (Exception ignored) {}
    }

    /** 幂等启动循环：重连/重复 onServiceConnected 时先清旧回调再排，避免双跑或不跑。 */
    private void ensureLoops() {
        handler.removeCallbacks(captureLoop);
        handler.removeCallbacks(pollLoop);
        loopsStarted = true;
        handler.removeCallbacks(reminderLoop);
        handler.postDelayed(captureLoop, 4000);
        handler.postDelayed(pollLoop, 1000);
        handler.postDelayed(reminderLoop, 8000);
    }

    private void cleanup() {
        boolean wasCurrent = instance == this;
        if (wasCurrent) instance = null;
        handler.removeCallbacksAndMessages(null);
        loopsStarted = false;
        if (breathAnim != null) { breathAnim.cancel(); breathAnim = null; }
        removeView(petView); petView = null; petImage = null;
        removeView(menuView); menuView = null;
        removeView(bubbleView); bubbleView = null; bubbleCards = null; talking = false;
        if (tts != null) { try { tts.stop(); tts.shutdown(); } catch (Exception ignored) {} tts = null; ttsReady = false; }
        if (ttsPlayer != null) { try { ttsPlayer.release(); } catch (Exception ignored) {} ttsPlayer = null; }
        if (overlaySpeech != null) { try { overlaySpeech.destroy(); } catch (Exception ignored) {} overlaySpeech = null; }
        overlayListening = false;
        removeView(thinkingView); thinkingView = null;
        // 旧实例迟到的 cleanup 不要把新实例的在线状态误报为离线
        if (wasCurrent && prefs != null) Api.postState(prefs, false);
    }

    private void removeView(View v) {
        if (v != null && wm != null) {
            try { wm.removeView(v); } catch (Exception ignored) {}
        }
    }

    // ---------- 悬浮小宠物 ----------

    private WindowManager.LayoutParams overlayParams(int w, int h, boolean focusable) {
        int flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        if (!focusable) flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        return p;
    }

    /** 看门狗：悬浮窗被系统移除/未 attach 时重新显示。须在主线程调用。 */
    private void ensurePetVisible() {
        if (instance != this) return;
        if (petView != null && petView.isAttachedToWindow()) return;
        if (petView != null) {
            removeView(petView);
            petView = null;
        }
        showPet();
    }

    // 小人尺寸三档：小=高72dp(默认) 中=88 大=104；窗口比小人宽12dp高16dp
    private int petImgH() {
        int s = prefs.petSize();
        return s == 2 ? Dimens.PET_H_L : s == 1 ? Dimens.PET_H_M : Dimens.PET_H_S;
    }
    private int petImgW() { return petImgH() * 3 / 4; }
    private int petW() { return petImgW() + Dimens.PET_W_EXTRA; }
    private int petH() { return petImgH() + Dimens.PET_H_EXTRA; }

    /** 「她」页改大小后即时生效。 */
    public static void applyPetSize() {
        PetService s = instance;
        if (s == null || s.petView == null || s.petParams == null) return;
        s.handler.post(() -> {
            try {
                if (s.petImage != null) {
                    FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(s.dp(s.petImgW()), s.dp(s.petImgH()));
                    ilp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                    s.petImage.setLayoutParams(ilp);
                }
                s.petParams.width = s.dp(s.petW());
                s.petParams.height = s.dp(s.petH());
                int sh = s.getResources().getDisplayMetrics().heightPixels;
                s.petParams.y = Math.max(s.dp(28), Math.min(s.petParams.y, sh - s.dp(s.petH() + 16)));
                s.petParams.x = s.petPeeked ? s.peekedX() : s.halfHiddenX();
                s.wm.updateViewLayout(s.petView, s.petParams);
            } catch (Exception ignored) {}
        });
    }

    /** 从主界面触发「隐藏一会」：把悬浮小人收回半隐藏态，和扇形菜单里的隐藏同一个效果。 */
    public static void hidePetBriefly() {
        PetService s = instance;
        if (s != null) s.handler.post(s::shrinkPet);
    }

    private void showPet() {
        if (petView != null && petView.isAttachedToWindow()) return;
        petView = new FrameLayout(this);
        petView.setElevation(dp(Dimens.PET_ELEVATION));

        petImage = new ImageView(this);
        petImage.setContentDescription("Muse 小宠物");
        petImage.setImageResource(R.drawable.pet_idle);
        currentSprite = R.drawable.pet_idle;
        petImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(petImgW()), dp(petImgH()));
        ilp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        petView.addView(petImage, ilp);

        petStatusDot = new View(this);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(0xFF7ED6A5);
        dot.setStroke(dp(Dimens.PET_DOT_STROKE), Color.WHITE);
        petStatusDot.setBackground(dot);
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                dp(Dimens.PET_DOT_SIZE), dp(Dimens.PET_DOT_SIZE));
        dlp.gravity = Gravity.TOP | Gravity.END;
        dlp.topMargin = dp(4); dlp.rightMargin = dp(1);
        petView.addView(petStatusDot, dlp);

        petNameCapsule = new TextView(this);
        petNameCapsule.setText("Muse");
        petNameCapsule.setTextSize(10);
        petNameCapsule.setTextColor(0xFF7A3B5E);
        petNameCapsule.setGravity(Gravity.CENTER);
        petNameCapsule.setBackground(sticker(0xFFFFE3EF, 10, 0xFFFFC7DC));
        petNameCapsule.setPadding(dp(8), dp(1), dp(8), dp(2));
        FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        nlp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        nlp.bottomMargin = dp(16);
        petNameCapsule.setVisibility(View.GONE); // 名字胶囊默认隐藏，干净优先
        petView.addView(petNameCapsule, nlp);

        petStateCapsule = new TextView(this);
        petStateCapsule.setTextSize(9);
        petStateCapsule.setTextColor(Color.WHITE);
        petStateCapsule.setGravity(Gravity.CENTER);
        petStateCapsule.setBackground(sticker(0xFFB79CED, 9, 0xFFE7DBFF));
        petStateCapsule.setPadding(dp(7), dp(1), dp(7), dp(2));
        petStateCapsule.setVisibility(View.GONE);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        slp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        petView.addView(petStateCapsule, slp);

        petParams = overlayParams(dp(petW()), dp(petH()), false);
        // 必须允许窗口部分移出屏幕，否则系统钳制 x，拖边半隐藏收缩不生效
        petParams.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        int sw = getResources().getDisplayMetrics().widthPixels;
        int sh = getResources().getDisplayMetrics().heightPixels;
        int savedX = prefs.petX(), savedY = prefs.petY();
        petOnLeft = savedX >= 0 && savedX + dp(petW()) / 2 < sw / 2;
        petParams.y = savedY >= 0 ? Math.max(dp(30), Math.min(savedY, sh - dp(petH() + 20))) : sh * 2 / 3;
        petPeeked = true;
        petParams.x = peekedX();

        // 手势（主人定）：单击=半隐藏时探出（已探出无动作防误触）；双击=聊天气泡+回复栏；
        // 长按≈550ms=摸头小反应后展开扇形菜单；拖到侧边松手=吸附并立即半隐藏。
        petView.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;
            private boolean moved;
            private boolean longPressed;
            private Runnable longPressTask;
            private Runnable pendingSingleTap;
            private long lastTapUpAt;
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        stopSway();
                        startX = petParams.x; startY = petParams.y;
                        touchX = e.getRawX(); touchY = e.getRawY();
                        moved = false;
                        longPressed = false;
                        cancelHalfHide();
                        longPressTask = () -> {
                            if (!moved) {
                                longPressed = true;
                                cancelPendingSingle();
                                patVisualReaction(v);
                                if (!petPeeked) peekPet(false);
                                toggleMenu();
                            }
                        };
                        handler.postDelayed(longPressTask, 550);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int) (e.getRawX() - touchX);
                        int dy = (int) (e.getRawY() - touchY);
                        if (!moved && (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6))) {
                            moved = true;
                            if (longPressTask != null) handler.removeCallbacks(longPressTask);
                            cancelPendingSingle(); // 拖动优先，取消待定的单击
                        }
                        if (moved) {
                            petPeeked = true;
                            // 拖动钳制在屏幕内，避免小人冲出顶/底导致菜单气泡无处安放
                            int sw2 = getResources().getDisplayMetrics().widthPixels;
                            int sh2 = getResources().getDisplayMetrics().heightPixels;
                            petParams.x = Math.max(-dp(petW() / 2),
                                    Math.min(startX + dx, sw2 - dp(petW() / 2)));
                            petParams.y = Math.max(dp(28),
                                    Math.min(startY + dy, sh2 - dp(petH() + 16)));
                            try { wm.updateViewLayout(petView, petParams); } catch (Exception ignored) {}
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (longPressTask != null) handler.removeCallbacks(longPressTask);
                        if (longPressed) {
                            scheduleHalfHide();
                        } else if (moved) {
                            snapToEdge();
                        } else {
                            long now = System.currentTimeMillis();
                            if (pendingSingleTap != null && now - lastTapUpAt <= 320) {
                                // 双击：取消单击动作，直接开聊天
                                cancelPendingSingle();
                                openChat();
                            } else {
                                // 先等一小会儿确认不是双击，再执行单击
                                lastTapUpAt = now;
                                pendingSingleTap = () -> {
                                    pendingSingleTap = null;
                                    // 单击只负责探出；已探出时无动作（防误触，
                                    // 收起靠拖到侧边或 6 秒自动半隐藏）
                                    if (!petPeeked) peekPet(true);
                                    else scheduleHalfHide();
                                };
                                handler.postDelayed(pendingSingleTap, 300);
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        if (longPressTask != null) handler.removeCallbacks(longPressTask);
                        cancelPendingSingle();
                        scheduleHalfHide();
                        return true;
                }
                return false;
            }
            private void cancelPendingSingle() {
                if (pendingSingleTap != null) {
                    handler.removeCallbacks(pendingSingleTap);
                    pendingSingleTap = null;
                }
            }
        });

        try {
            wm.addView(petView, petParams);
        } catch (Exception ignored) {
            petView = null; petImage = null;
            return;
        }
        startBreathing();
        updatePetState();
        scheduleHalfHide();
    }

    private int peekedX() { // 贴边露约85%，像趴在屏幕边上
        int sw = getResources().getDisplayMetrics().widthPixels;
        int hide = dp(Math.round(petW() * 0.15f));
        return petOnLeft ? -hide : sw - dp(petW()) + hide;
    }

    private int halfHiddenX() { // 收起露约45%
        int sw = getResources().getDisplayMetrics().widthPixels;
        int show = dp(Math.round(petW() * 0.45f));
        return petOnLeft ? -(dp(petW()) - show) : sw - show;
    }

    private ValueAnimator petXAnim;
    private void animatePetX(int targetX) {
        if (petView == null || petParams == null) return;
        if (petXAnim != null) petXAnim.cancel();
        ValueAnimator anim = ValueAnimator.ofInt(petParams.x, targetX);
        petXAnim = anim;
        anim.setDuration(260);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> {
            petParams.x = (Integer) a.getAnimatedValue();
            try { wm.updateViewLayout(petView, petParams); } catch (Exception ignored) {}
        });
        anim.start();
    }

    // ---- 探头动作：半隐藏呼吸晃动 / 点击探头倾斜小跳 / 收缩缩回 ----
    private Runnable swayTask;
    private void startSway() {
        stopSway();
        swayTask = new Runnable() {
            @Override public void run() {
                if (petPeeked || petImage == null) return;
                float dir = petOnLeft ? 1f : -1f;
                petImage.animate().translationX(dir * dp(2)).rotation(dir * 2f)
                        .setDuration(900).setInterpolator(new DecelerateInterpolator())
                        .withEndAction(() -> {
                            if (petImage != null && !petPeeked)
                                petImage.animate().translationX(0).rotation(0).setDuration(900).start();
                        }).start();
                handler.postDelayed(this, 2800);
            }
        };
        handler.postDelayed(swayTask, 600);
    }
    private void stopSway() {
        if (swayTask != null) { handler.removeCallbacks(swayTask); swayTask = null; }
        if (petImage != null) petImage.animate().cancel();
    }

    private void peekPet(boolean scheduleHide) {
        boolean wasHidden = !petPeeked;
        petPeeked = true;
        stopSway();
        animatePetX(peekedX());
        if (wasHidden && petImage != null) {
            if (breathAnim != null) breathAnim.cancel();
            handler.postDelayed(this::startBreathing, 450);
            // 探头：先探出大半、头倾斜约6°（左右镜像）、小跳、talk姿势短暂亮相
            float dir = petOnLeft ? 1f : -1f;
            if (!talking) {
                currentSprite = R.drawable.pet_talk;
                petImage.setImageResource(R.drawable.pet_talk);
                handler.postDelayed(() -> { if (!talking) updatePetState(); }, 650);
            }
            petImage.setPivotX(petImage.getWidth() / 2f);
            petImage.setPivotY(petImage.getHeight() * 0.25f);
            petImage.animate().rotation(dir * -6f).translationY(-dp(7)).translationX(dir * dp(3))
                    .setDuration(170).setInterpolator(new DecelerateInterpolator())
                    .withEndAction(() -> {
                        if (petImage != null)
                            petImage.animate().rotation(0).translationY(0).translationX(0)
                                    .setDuration(200).setInterpolator(new DecelerateInterpolator()).start();
                    }).start();
        }
        if (scheduleHide) scheduleHalfHide();
    }

    private void shrinkPet() {
        petPeeked = false;
        if (petImage != null) {
            float dir = petOnLeft ? 1f : -1f;
            petImage.animate().rotation(dir * 4f).translationY(dp(2))
                    .setDuration(160).setInterpolator(new DecelerateInterpolator())
                    .withEndAction(() -> {
                        if (petImage != null)
                            petImage.animate().rotation(0).translationY(0).setDuration(180).start();
                    }).start();
        }
        animatePetX(halfHiddenX());
        handler.postDelayed(() -> { if (!petPeeked) startSway(); }, 400);
    }

    private void cancelHalfHide() {
        if (halfHideRunnable != null) handler.removeCallbacks(halfHideRunnable);
    }

    private void scheduleHalfHide() {
        cancelHalfHide();
        halfHideRunnable = () -> {
            if (menuView != null || bubbleView != null) { scheduleHalfHide(); return; }
            shrinkPet();
        };
        handler.postDelayed(halfHideRunnable, 6000);
    }

    /** 切换应用/说话时探头小跳。 */
    private void petPeekReaction() {
        if (petView == null || petImage == null) return;
        if (!petPeeked) peekPet(true);
        petImage.animate().translationY(-dp(7)).setDuration(160)
                .withEndAction(() -> petImage.animate().translationY(0).setDuration(220).start())
                .start();
    }

    private void startBreathing() {
        if (breathAnim != null) breathAnim.cancel();
        if (petImage == null) return;
        breathAnim = ObjectAnimator.ofFloat(petImage, "translationY", 0f, -dp(3));
        breathAnim.setDuration(3000); // 呼吸周期约3秒
        breathAnim.setRepeatMode(ValueAnimator.REVERSE);
        breathAnim.setRepeatCount(ValueAnimator.INFINITE);
        breathAnim.start();
    }

    private int emotionSprite(String e) {
        return poseSprite(Emotions.pose(e));
    }

    /** 姿势底座名 → 实际图片；以后补了新素材只需要动这里。 */
    private int poseSprite(String pose) {
        if (pose == null) return R.drawable.pet_talk;
        switch (pose) {
            case Emotions.IDLE: return R.drawable.pet_idle;
            case Emotions.THINK: return R.drawable.pet_think;
            case Emotions.SURPRISE: return R.drawable.pet_surprise;
            case Emotions.HAPPY: return R.drawable.pet_happy;
            case Emotions.SLEEP: return R.drawable.pet_sleep;
            case Emotions.TALK:
            default: return R.drawable.pet_talk;
        }
    }

    /** 情绪的表情层：染色。暂停/断网时的灰度仍然优先。 */
    private void applyEmotionTint(boolean paused) {
        if (petImage == null) return;
        if (paused || !online) {
            ColorMatrix cm = new ColorMatrix();
            cm.setSaturation(0f);
            petImage.setColorFilter(new ColorMatrixColorFilter(cm));
            return;
        }
        int tint = talking ? Emotions.tint(talkingEmotion) : 0;
        if (tint != 0) {
            petImage.setColorFilter(new android.graphics.PorterDuffColorFilter(
                    tint, android.graphics.PorterDuff.Mode.SRC_ATOP));
        } else {
            petImage.clearColorFilter();
        }
    }

    /** 情绪的表情层：动作（生气抖一下、难过沉一下、害羞上浮一下）。 */
    private void applyEmotionMotion(String emotion) {
        if (petView == null) return;
        int effect = Emotions.effect(emotion);
        if (effect == Emotions.EFFECT_SHAKE) {
            petView.animate().cancel();
            float d = dp(3);
            petView.animate().translationX(-d).setDuration(60)
                    .withEndAction(() -> petView.animate().translationX(d).setDuration(60)
                            .withEndAction(() -> petView.animate().translationX(-d / 2).setDuration(50)
                                    .withEndAction(() -> petView.animate().translationX(0).setDuration(60).start())
                                    .start())
                            .start())
                    .start();
        } else if (effect == Emotions.EFFECT_SINK) {
            petView.animate().translationY(dp(4)).setDuration(220)
                    .withEndAction(() -> petView.animate().translationY(0).setDuration(360).start())
                    .start();
        } else if (effect == Emotions.EFFECT_BOB) {
            petView.animate().translationY(-dp(3)).setDuration(160)
                    .withEndAction(() -> petView.animate().translationY(0).setDuration(240).start())
                    .start();
        }
    }

    private static final String[][] PAT_LINES = {
            {"happy", "摸头杀…邪王真眼要融化了"},
            {"surprise", "哇，被主人摸头了！"},
            {"happy", "嘿嘿，再摸一下也可以哦"},
            {"surprise", "邪王真眼感应到了你的手！"},
    };

    /**
     * 长按摸头小反应：只切开心姿势小跳 + 轻震，不弹气泡（紧接着要展开扇形菜单，
     * 气泡会和菜单打架）。带台词的摸头保留在主页面舞台点小人。
     */
    private void patVisualReaction(View v) {
        v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        if (petImage == null) return;
        String[] pick = PAT_LINES[(int) (Math.random() * PAT_LINES.length)];
        currentSprite = emotionSprite(pick[0]);
        petImage.setImageResource(currentSprite);
        petImage.animate().translationY(-dp(8)).setDuration(150)
                .withEndAction(() -> petImage.animate().translationY(0).setDuration(220).start())
                .start();
        handler.postDelayed(this::updatePetState, 1600);
    }

    /** 思考指示：帧已上传、Muse 未回复时头顶小圆「…」，回复/超时消失。 */
    private void showThinking() {
        handler.post(() -> {
            if (bubbleView != null || menuView != null || petView == null) return;
            if (prefs.paused() || prefs.recordOnly()
                    || System.currentTimeMillis() < prefs.mutedUntil()) return;
            if (thinkingView == null) {
                TextView t = new TextView(this);
                t.setText("…");
                t.setTextSize(15);
                t.setIncludeFontPadding(false);
                t.setGravity(Gravity.CENTER);
                t.setTextColor(0xFF8A5FA8);
                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.OVAL);
                bg.setColor(Color.WHITE);
                t.setBackground(bg);
                t.setElevation(dp(4));
                thinkingView = t;
                WindowManager.LayoutParams tp = overlayParams(dp(28), dp(28), false);
                tp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                int sw = getResources().getDisplayMetrics().widthPixels;
                tp.x = Math.max(dp(4), Math.min(petParams.x + dp(petW()) - dp(30), sw - dp(32)));
                tp.y = Math.max(dp(36), petParams.y - dp(24));
                try { wm.addView(thinkingView, tp); } catch (Exception ignored) { thinkingView = null; return; }
                thinkingView.setAlpha(0f);
                thinkingView.animate().alpha(1f).setDuration(200).start();
            }
            if (thinkingHide != null) handler.removeCallbacks(thinkingHide);
            thinkingHide = this::hideThinking;
            handler.postDelayed(thinkingHide, 18_000); // 沉默超时自动消失
        });
    }

    private void hideThinking() {
        if (thinkingHide != null) { handler.removeCallbacks(thinkingHide); thinkingHide = null; }
        if (thinkingView != null) { removeView(thinkingView); thinkingView = null; }
    }

    /** 双击小人 / 扇形菜单「聊两句」共用：非模态小气泡，不弹键盘不抢焦点，
     *  不打断主人使用手机；他点输入框时才弹键盘。 */
    private void openChat() {
        if (!petPeeked) peekPet(false);
        cancelHalfHide();
        showBubble("我在呢，主人，想说什么？", true, "happy");
    }

    /** 点输入框时才把气泡窗切为可聚焦并弹键盘；平时不可聚焦，触摸穿透到下面的应用。 */
    private void focusReply() {
        if (bubbleView == null || bubbleParams == null || replyEdit == null) return;
        if ((bubbleParams.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0) {
            bubbleParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            try { wm.updateViewLayout(bubbleView, bubbleParams); } catch (Exception ignored) {}
        }
        scheduleBubbleHide(60_000);
        handler.postDelayed(() -> {
            if (replyEdit != null) {
                replyEdit.requestFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(replyEdit, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 120);
    }

    /** 发送后收键盘、交还焦点，气泡变回非模态轻提示，主人可继续用手机。 */
    private void unfocusReply() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && replyEdit != null) imm.hideSoftInputFromWindow(replyEdit.getWindowToken(), 0);
        if (replyEdit != null) replyEdit.clearFocus();
        if (bubbleView != null && bubbleParams != null) {
            bubbleParams.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            if (bubbleBaseY >= 0) bubbleParams.y = bubbleBaseY;
            try { wm.updateViewLayout(bubbleView, bubbleParams); } catch (Exception ignored) {}
        }
    }

    /** 状态点/胶囊：暂停灰度+休息中、静音月亮、断网灰点、正常绿点。 */
    private void updatePetState() {
        if (petImage == null || prefs == null) return;
        boolean paused = prefs.paused();
        boolean muted = System.currentTimeMillis() < prefs.mutedUntil();
        int sprite = talking ? emotionSprite(talkingEmotion)
                : (paused || muted || prefs.isNightQuietNow()) ? R.drawable.pet_sleep
                : R.drawable.pet_idle;
        if (sprite != currentSprite) {
            currentSprite = sprite;
            petImage.setImageResource(sprite);
        }
        applyEmotionTint(paused);
        petImage.setAlpha((paused || !online) ? (paused ? 0.8f : 0.9f) : 1f);
        if (petStateCapsule != null) {
            String label = paused ? "休息中"
                    : muted ? "🌙 安静"
                    : prefs.recordOnly() ? "只记不说"
                    : prefs.isNightQuietNow() ? "🌙 夜间安静"
                    : !online ? "断网啦" : "";
            if (!label.equals(lastStateLabel)) {
                lastStateLabel = label;
                if (stateCapsuleHide != null) handler.removeCallbacks(stateCapsuleHide);
                if (label.isEmpty()) {
                    petStateCapsule.setVisibility(View.GONE);
                } else {
                    petStateCapsule.setText(label);
                    petStateCapsule.setVisibility(View.VISIBLE);
                    stateCapsuleHide = () -> petStateCapsule.setVisibility(View.GONE);
                    handler.postDelayed(stateCapsuleHide, 3000); // 状态变化短暂显示3秒
                }
            }
        }
        if (petStatusDot != null) {
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(!online ? 0xFFB8B0C9 : paused ? 0xFFD9C7E7 : muted ? 0xFFB79CED : 0xFF7ED6A5);
            dot.setStroke(dp(2), Color.WHITE);
            petStatusDot.setBackground(dot);
        }
    }

    /** 拖到侧边松手：吸附到最近一侧并立即半隐藏（露一半），点一下探出。 */
    private void snapToEdge() {
        int sw = getResources().getDisplayMetrics().widthPixels;
        petOnLeft = petParams.x + dp(petW()) / 2 < sw / 2;
        cancelHalfHide();
        shrinkPet(); // 拖到任意侧边松手立即收缩露45%
        // 动画结束后强制落位，防动画被打断停在半路
        handler.postDelayed(() -> {
            if (!petPeeked && petView != null && petParams != null) {
                petParams.x = halfHiddenX();
                try { wm.updateViewLayout(petView, petParams); } catch (Exception ignored) {}
            }
        }, 320);
        prefs.setPetPos(peekedX(), petParams.y);
    }

    /** 定高小胶囊（用 TextView 避免系统 Button 默认内边距把按钮撑大）。 */
    private TextView chip(String text, int heightDp, boolean active) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(active ? Color.WHITE : 0xFF5B4A8A);
        t.setBackground(sticker(active ? 0xFFB79CED : 0xFFEFE7FF, 12,
                active ? 0xFFD9C7FF : 0xFFFFC7DC));
        t.setPadding(dp(4), 0, dp(4), 0);
        t.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(heightDp), 1f);
        t.setLayoutParams(lp);
        return t;
    }

    private void closeMenu() {
        if (menuAutoClose != null) { handler.removeCallbacks(menuAutoClose); menuAutoClose = null; }
        if (menuView != null) { removeView(menuView); menuView = null; }
        scheduleHalfHide();
    }

    private void applyLocalChange() {
        updatePetState();
        Api.postState(prefs, true);
    }

    private String modeLabel(String m) {
        switch (m) {
            case "quiet": return "安静";
            case "roast": return "吐槽";
            case "together": return "一起看";
            default: return "日常";
        }
    }

    private void openMain() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    /**
     * 扇形菜单（P0 按研究清单数值）：全屏乳白偏粉遮罩（点遮罩关闭、不穿透防误触），
     * 纯白圆 64dp 无描边无渐变（激活态薰衣草紫填充），深紫线条图标，
     * 标签 16sp 在圆外侧径向朝外、无胶囊底；弧半径约160dp、钮中心距95-110dp；
     * 扇向随小人位置自适应（顶端向下/底端向上/贴边向内），整扇钳制安全区不重叠不出屏。
     */
    private void toggleMenu() {
        if (menuView != null) { closeMenu(); return; }
        hideBubble(); // 菜单与聊天气泡互斥
        hideThinking();
        cancelHalfHide();
        boolean muted = System.currentTimeMillis() < prefs.mutedUntil();
        boolean watching = !prefs.paused() && "together".equals(prefs.mode());

        menuView = new FrameLayout(this);
        menuView.setBackgroundColor(0x99FFF6F8); // 乳白偏粉约60%
        menuOpenedAt = System.currentTimeMillis();
        menuView.setOnTouchListener((v, e) -> {
            if (System.currentTimeMillis() - menuOpenedAt < 700) return true; // 长按松手不关
            if (e.getAction() == MotionEvent.ACTION_DOWN) { closeMenu(); return true; }
            return true; // 遮罩拦截，不穿透到学习软件
        });

        int sw = getResources().getDisplayMetrics().widthPixels;
        int sh = getResources().getDisplayMetrics().heightPixels;
        int cx = petParams.x + dp(petW()) / 2;
        int cy = petParams.y + dp(petH() / 2);
        double hx = petOnLeft ? 1.0 : -1.0;
        double vy = cy < sh * 0.38 ? 1.0 : cy > sh * 0.62 ? -1.0 : 0.0;
        double vWeight = (cy < dp(200) || cy > sh - dp(200)) ? 1.3 : 0.85;
        double centerDeg = Math.toDegrees(Math.atan2(vy * vWeight, hx));

        int safeL = dp(Dimens.MENU_SAFE_L), safeT = dp(Dimens.MENU_SAFE_T);
        int safeR = sw - dp(Dimens.MENU_SAFE_R), safeB = sh - dp(Dimens.MENU_SAFE_B);
        int labelW = dp(Dimens.MENU_LABEL_W), labelH = dp(Dimens.MENU_LABEL_H);
        int circleD = dp(Dimens.MENU_CIRCLE);
        // 弧半径从 MENU_ARC_R0 起，装不下就逐档缩小；
        // 角度按目标钮中心距反算，圆变大后仍然不挤
        double[] chosenAngles = null;
        int[][] chosenRects = null; // 每钮: circleX,circleY,labelX,labelY
        int[] arcSteps = {
                Dimens.MENU_ARC_R0, Dimens.MENU_ARC_R0 - 12, Dimens.MENU_ARC_R0 - 24,
                Dimens.MENU_ARC_R0 - 36, Dimens.MENU_ARC_R0 - 48};
        for (int radiusDp : arcSteps) {
            double step = Math.toDegrees(2 * Math.asin(
                    Math.min(1.0, Dimens.MENU_GAP / (2.0 * radiusDp))));
            double[] angles = new double[4];
            int[][] rects = new int[4][4];
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = 0, maxY = 0;
            for (int i = 0; i < 4; i++) {
                angles[i] = centerDeg + (i - 1.5) * step;
                double rad = Math.toRadians(angles[i]);
                int ccx = cx + (int) (Math.cos(rad) * dp(radiusDp));
                int ccy = cy + (int) (Math.sin(rad) * dp(radiusDp));
                int lx = ccx + (int) (Math.cos(rad) * dp(Dimens.MENU_LABEL_OFFSET)) - labelW / 2;
                int ly = ccy + (int) (Math.sin(rad) * dp(Dimens.MENU_LABEL_OFFSET)) - labelH / 2;
                rects[i] = new int[]{ccx - circleD / 2, ccy - circleD / 2, lx, ly};
                minX = Math.min(minX, Math.min(rects[i][0], lx));
                minY = Math.min(minY, Math.min(rects[i][1], ly));
                maxX = Math.max(maxX, Math.max(rects[i][0] + circleD, lx + labelW));
                maxY = Math.max(maxY, Math.max(rects[i][1] + circleD, ly + labelH));
            }
            int shiftX = 0, shiftY = 0;
            if (minX < safeL) shiftX = safeL - minX;
            if (maxX + shiftX > safeR) shiftX = safeR - maxX;
            if (minY < safeT) shiftY = safeT - minY;
            if (maxY + shiftY > safeB) shiftY = safeB - maxY;
            for (int i = 0; i < 4; i++) {
                rects[i][0] += shiftX; rects[i][2] += shiftX;
                rects[i][1] += shiftY; rects[i][3] += shiftY;
            }
            chosenAngles = angles; chosenRects = rects;
            if (maxX - minX <= safeR - safeL && maxY - minY <= safeB - safeT) break;
        }

        Object[][] defs = {
            {IconView.CHAT, "聊两句", false, (View.OnClickListener) v -> { closeMenu(); openChat(); }},
            {IconView.HOME, "去小屋", false, (View.OnClickListener) v -> { closeMenu(); openMain(); }},
            {IconView.EYE, prefs.paused() ? "继续陪看" : watching ? "陪看中" : "陪我看", watching,
                (View.OnClickListener) v -> {
                    String confirm;
                    if (prefs.paused()) {
                        prefs.setPaused(false); prefs.setMode("together");
                        confirm = "我回来啦，一起看，邪王真眼盯紧画面。";
                    } else if (!"together".equals(prefs.mode())) {
                        prefs.setMode("together");
                        confirm = "一起看档开启，我盯紧画面啦。";
                    } else {
                        prefs.setPaused(true);
                        confirm = "好，我先休息，不看啦。想我了点「继续陪看」。";
                    }
                    applyLocalChange(); closeMenu(); showBubble(confirm, true);
                }},
            {IconView.MOON, muted ? "安静中" : "隐藏一会", muted, (View.OnClickListener) v -> {
                prefs.setMutedUntil(System.currentTimeMillis() + 3600_000);
                applyLocalChange(); closeMenu();
                handler.postDelayed(this::shrinkPet, 250);
            }},
        };
        // 按从上到下排：聊两句/去小屋/陪我看/隐藏一会
        Integer[] order = {0, 1, 2, 3};
        final int[][] rectsF = chosenRects;
        java.util.Arrays.sort(order, (a, b) -> Integer.compare(rectsF[a][1], rectsF[b][1]));
        for (int rank = 0; rank < 4; rank++) {
            int i = order[rank];
            Object[] d = defs[rank];
            boolean active = (Boolean) d[2];
            FrameLayout circle = new FrameLayout(this);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(active ? Themes.byKey(prefs.themeKey()).accent : Color.WHITE); // 纯白无描边，激活才填充主题色
            circle.setBackground(bg);
            circle.setElevation(dp(Dimens.MENU_ELEVATION));
            IconView icon = new IconView(this, (Integer) d[0], active ? Color.WHITE : 0xFF4A3A75);
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(
                    dp(Dimens.MENU_ICON), dp(Dimens.MENU_ICON));
            ilp.gravity = Gravity.CENTER;
            circle.addView(icon, ilp);
            circle.setClickable(true);
            circle.setOnClickListener((View.OnClickListener) d[3]);
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(circleD, circleD);
            clp.leftMargin = rectsF[i][0]; clp.topMargin = rectsF[i][1];
            circle.setLayoutParams(clp);
            TextView lab = new TextView(this);
            lab.setText((String) d[1]);
            lab.setTextSize(Dimens.MENU_LABEL_SP);
            lab.setIncludeFontPadding(false);
            lab.setSingleLine(true);
            lab.setGravity(Gravity.CENTER);
            lab.setTextColor(0xFF4A3A75); // 标签外置无胶囊底
            lab.setClickable(true);
            lab.setOnClickListener((View.OnClickListener) d[3]);
            FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(labelW, labelH);
            llp.leftMargin = rectsF[i][2]; llp.topMargin = rectsF[i][3];
            lab.setLayoutParams(llp);
            // 逐个弹性弹出
            for (View btn : new View[]{circle, lab}) {
                btn.setAlpha(0f); btn.setScaleX(0.6f); btn.setScaleY(0.6f);
                menuView.addView(btn);
                btn.animate().alpha(1f).scaleX(1.05f).scaleY(1.05f)
                        .setStartDelay(rank * 60L).setDuration(160)
                        .setInterpolator(new DecelerateInterpolator())
                        .withEndAction(() -> btn.animate().scaleX(1f).scaleY(1f).setDuration(70).start())
                        .start();
            }
        }

        WindowManager.LayoutParams p = overlayParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT, false);
        p.x = 0; p.y = 0;
        try { wm.addView(menuView, p); } catch (Exception ignored) { menuView = null; return; }
        menuAutoClose = () -> { if (menuView != null) closeMenu(); };
        handler.postDelayed(menuAutoClose, 20_000);
    }

    // ---------- 快捷指令 ----------

    /** 识别快速回复里的指令，本地执行。返回确认语，未命中返回 null。 */
    private String handleCommand(String t) {
        String confirm = null;
        if (t.contains("别看了") || t.contains("不要看") || t.contains("暂停陪看")) {
            prefs.setPaused(true); confirm = "好，我不看啦，休息中。想我了说「继续看」。";
        } else if (t.contains("继续看") || t.contains("接着看") || t.contains("恢复陪看")) {
            prefs.setPaused(false); prefs.setMutedUntil(0); confirm = "我回来啦，继续陪你 💜";
        } else if (t.contains("别吵") || t.contains("安静一会儿") || t.contains("安静一会") || t.contains("静音")) {
            prefs.setMutedUntil(System.currentTimeMillis() + 3600_000); confirm = "好，我安静一小时 🌙";
        } else if (t.contains("话多一点") || t.contains("多说点") || t.contains("吐槽我")) {
            prefs.setMode("roast"); confirm = "好，吐槽档开启，邪王真眼盯紧你。";
        } else if (t.contains("安静点") || t.contains("少说点")) {
            prefs.setMode("quiet"); confirm = "好，安静陪伴，我少说话。";
        } else if (t.contains("一起看")) {
            prefs.setMode("together"); confirm = "一起看档开启，我盯紧画面啦。";
        } else if (t.contains("日常")) {
            prefs.setMode("daily"); confirm = "好，日常陪伴。";
        } else if (t.contains("只记不说")) {
            prefs.setRecordOnly(true); confirm = "好，只记不说，我安静陪着。";
        } else if (t.contains("可以说话") || t.contains("不用只记")) {
            prefs.setRecordOnly(false); confirm = "好，想说话时我会冒泡啦。";
        }
        if (confirm != null) applyLocalChange();
        return confirm;
    }

    // ---------- 气泡 ----------

    private void showBubble(String text) { showBubble(text, false, "talk"); }

    private void showBubble(String text, boolean localConfirm) { showBubble(text, localConfirm, "talk"); }

    /** 回复栏发送：走 /user-reply，快捷指令本地识别，成功/失败在气泡里反馈。 */
    private void sendReply() {
        if (replyEdit == null) return;
        String t = replyEdit.getText().toString().trim();
        if (t.isEmpty()) return;
        String confirm = handleCommand(t);
        replyEdit.setEnabled(false);
        String oldHint = replyEdit.getHint() == null ? "回她一句" : replyEdit.getHint().toString();
        replyEdit.setText("");
        replyEdit.setHint("发送中…");
        bg.execute(() -> {
            boolean ok;
            try {
                JSONObject b = new JSONObject();
                b.put("text", t);
                if (confirm != null) b.put("command", confirm);
                Api.postJsonChecked("/user-reply", b, prefs.token());
                ok = true;
            } catch (Exception e) {
                ok = false;
            }
            boolean sent = ok;
            handler.post(() -> {
                if (replyEdit != null) {
                    replyEdit.setEnabled(true);
                    replyEdit.setHint(oldHint);
                    if (!sent) replyEdit.setText(t);
                }
                if (bubbleView == null) return;
                if (sent) unfocusReply(); // 交还焦点，主人继续用手机
                if (sent) {
                    bubbleText.setText(confirm != null ? confirm : "收到啦 💜");
                    if (bubbleHide != null) handler.removeCallbacks(bubbleHide);
                    bubbleHide = this::hideBubble;
                    handler.postDelayed(bubbleHide, confirm != null ? 2600 : 1400);
                } else {
                    bubbleText.setText("没发出去，检查网络再试一次");
                }
            });
        });
    }

    /** 一张极简气泡卡：纯白无描边、圆角24、正文17sp、无名字/时间/关闭钮。 */
    private FrameLayout makeBubbleCard(String text, boolean withTail, int cardW) {
        FrameLayout wrap = new FrameLayout(this);
        TextView card = new TextView(this);
        card.setText(text);
        card.setTextSize(Dimens.OV_BUBBLE_SP);
        card.setTextColor(0xFF333340);
        card.setLineSpacing(0, 1.4f);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(Dimens.OV_BUBBLE_RX));
        card.setBackground(bg);
        card.setElevation(dp(3));
        card.setPadding(dp(Dimens.OV_BUBBLE_PAD_H), dp(Dimens.OV_BUBBLE_PAD_V),
                dp(Dimens.OV_BUBBLE_PAD_H), dp(Dimens.OV_BUBBLE_PAD_V));
        card.setClickable(true); // 点卡本身不消失，点外面才消失
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                cardW, FrameLayout.LayoutParams.WRAP_CONTENT);
        clp.gravity = petOnLeft ? Gravity.END : Gravity.START;
        if (withTail) clp.bottomMargin = dp(6);
        wrap.addView(card, clp);
        if (withTail) {
            View tail = new View(this);
            GradientDrawable tbg = new GradientDrawable();
            tbg.setColor(Color.WHITE);
            tbg.setCornerRadius(dp(2));
            tail.setBackground(tbg);
            tail.setRotation(45f);
            FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                    dp(Dimens.OV_TAIL_SIZE), dp(Dimens.OV_TAIL_SIZE));
            tlp.gravity = Gravity.BOTTOM | (petOnLeft ? Gravity.END : Gravity.START);
            if (petOnLeft) tlp.rightMargin = dp(Dimens.OV_TAIL_INSET);
            else tlp.leftMargin = dp(Dimens.OV_TAIL_INSET);
            wrap.addView(tail, tlp);
        }
        bubbleText = card;
        return wrap;
    }

    private int keyboardTopPx() {
        try {
            android.graphics.Rect r = new android.graphics.Rect();
            for (AccessibilityWindowInfo w : getWindows()) {
                if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                    w.getBoundsInScreen(r);
                    if (r.top > 0) return r.top;
                }
            }
        } catch (Exception ignored) {}
        return -1;
    }

    /** 键盘升起时气泡+回复栏贴键盘顶；收起时回原位。 */
    private void liftBubbleAboveKeyboard() {
        if (bubbleView == null || bubbleParams == null) return;
        handler.postDelayed(() -> {
            if (bubbleView == null || bubbleParams == null) return;
            int sh = getResources().getDisplayMetrics().heightPixels;
            int kbTop = keyboardTopPx();
            if (kbTop < 0) kbTop = sh - dp(320);
            int h = bubbleView.getHeight() > 0 ? bubbleView.getHeight() : dp(200);
            bubbleParams.y = Math.max(dp(36), kbTop - h - dp(8));
            try { wm.updateViewLayout(bubbleView, bubbleParams); } catch (Exception ignored) {}
        }, 280);
    }

    private void showBubble(String text, boolean localConfirm, String emotion) {
        talkingEmotion = emotion == null ? "talk" : emotion;
        final int gen = ++bubbleGen;
        handler.post(() -> {
            if (gen != bubbleGen) return;
            if (menuView != null) closeMenu(); // 菜单与气泡互斥
            hideThinking();
            prefs.setLastLine(text);
            PetWidget.updateAll(this);
            int sw = getResources().getDisplayMetrics().widthPixels;
            int cardW = (int) (sw * Dimens.OV_BUBBLE_W_PCT / 100.0); // 屏宽约七成
            talking = true;
            updatePetState();
            applyEmotionMotion(talkingEmotion);
            petPeekReaction();
            cancelHalfHide();
            bubbleShownAt = System.currentTimeMillis();
            if (bubbleView != null && bubbleCards != null) {
                // 多条堆叠：新卡在下，最多2张，旧的淡出移除，不替换
                while (bubbleCards.getChildCount() >= 2) {
                    bubbleCards.removeViewAt(0);
                }
                FrameLayout card = makeBubbleCard(text, true, cardW);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.topMargin = dp(Dimens.OV_BUBBLE_GAP);
                card.setLayoutParams(lp);
                card.setAlpha(0f);
                card.setTranslationY(dp(8));
                bubbleCards.addView(card);
                card.animate().alpha(1f).translationY(0).setDuration(200)
                        .setInterpolator(new DecelerateInterpolator()).start();
                if (replyEdit != null && replyEdit.hasFocus()) liftBubbleAboveKeyboard();
                scheduleBubbleHide(30_000);
                return;
            }

            bubbleView = new LinearLayout(this);
            bubbleView.setOrientation(LinearLayout.VERTICAL);
            bubbleView.setOnTouchListener((v, e) -> {
                // 点外部消失且触摸穿透；点窗口内空白处也消失
                if (System.currentTimeMillis() - bubbleShownAt <= 300) return false;
                if (e.getAction() == MotionEvent.ACTION_OUTSIDE) {
                    int sh2 = getResources().getDisplayMetrics().heightPixels;
                    boolean typing = replyEdit != null && replyEdit.hasFocus();
                    if (typing && isKeyboardVisible() && e.getRawY() > sh2 - dp(340)) return false;
                    hideBubble(); // 先收键盘再收气泡（hideBubble 内顺序）
                } else if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    hideBubble();
                }
                return false;
            });

            bubbleCards = new LinearLayout(this);
            bubbleCards.setOrientation(LinearLayout.VERTICAL);
            bubbleCards.addView(makeBubbleCard(text, true, cardW));
            bubbleView.addView(bubbleCards);

            // 回复栏通栏胶囊高52：左小屋无底圈 / 中输入16sp / 右麦克风浅灰圆底40
            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable barBg = new GradientDrawable();
            barBg.setColor(Color.WHITE);
            barBg.setCornerRadius(dp(Dimens.OV_BAR_RX));
            bar.setBackground(barBg);
            bar.setElevation(dp(3));
            bar.setPadding(dp(Dimens.OV_BAR_PAD_L), dp(Dimens.OV_BAR_PAD_V),
                    dp(Dimens.OV_BAR_PAD_V), dp(Dimens.OV_BAR_PAD_V));
            bar.setClickable(true);
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(Dimens.OV_BAR_H));
            barLp.topMargin = dp(Dimens.OV_BAR_GAP);
            bar.setLayoutParams(barLp);

            FrameLayout home = new FrameLayout(this);
            IconView homeIcon = new IconView(this, IconView.HOME, 0xFF4A3A75);
            FrameLayout.LayoutParams hiLp = new FrameLayout.LayoutParams(
                    dp(Dimens.OV_BAR_ICON), dp(Dimens.OV_BAR_ICON));
            hiLp.gravity = Gravity.CENTER;
            home.addView(homeIcon, hiLp);
            home.setClickable(true);
            home.setLayoutParams(new LinearLayout.LayoutParams(
                    dp(Dimens.OV_BAR_HOME_W), dp(Dimens.OV_BAR_HOME_H)));
            home.setOnClickListener(v -> { hideBubble(); openMain(); });
            bar.addView(home);

            replyEdit = new EditText(this);
            replyEdit.setHint("回她一句");
            replyEdit.setHintTextColor(0xFFB8A6C9);
            replyEdit.setTextSize(Dimens.OV_REPLY_SP);
            replyEdit.setTextColor(0xFF333340);
            replyEdit.setSingleLine(true);
            replyEdit.setImeOptions(EditorInfo.IME_ACTION_SEND);
            replyEdit.setBackground(null);
            replyEdit.setPadding(dp(4), dp(6), dp(4), dp(6));
            replyEdit.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_SEND) { sendReply(); return true; }
                return false;
            });
            replyEdit.setOnTouchListener((v, e) -> {
                if (e.getAction() == MotionEvent.ACTION_DOWN) focusReply();
                return false;
            });
            replyEdit.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
                public void onTextChanged(CharSequence c, int a, int b, int d) {
                    boolean has = c.toString().trim().length() > 0;
                    if (micSendIcon != null) {
                        micSendIcon.setKind(has ? IconView.SEND : IconView.MIC);
                        micSendIcon.setColor(has ? Color.WHITE : 0xFF4A3A75);
                    }
                    if (micCircle != null) {
                        GradientDrawable mb = new GradientDrawable();
                        mb.setShape(GradientDrawable.OVAL);
                        mb.setColor(has ? 0xFFE56AA0 : 0xFFF1EEF6);
                        micCircle.setBackground(mb);
                    }
                    scheduleBubbleHide(60_000);
                }
                public void afterTextChanged(android.text.Editable e) {}
            });
            replyEdit.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) liftBubbleAboveKeyboard();
            });
            bar.addView(replyEdit, new LinearLayout.LayoutParams(0,
                    WindowManager.LayoutParams.WRAP_CONTENT, 1f));

            micCircle = new FrameLayout(this);
            GradientDrawable mb = new GradientDrawable();
            mb.setShape(GradientDrawable.OVAL);
            mb.setColor(0xFFF1EEF6);
            micCircle.setBackground(mb);
            micSendIcon = new IconView(this, IconView.MIC, 0xFF4A3A75);
            FrameLayout.LayoutParams miLp = new FrameLayout.LayoutParams(
                    dp(Dimens.OV_MIC_ICON), dp(Dimens.OV_MIC_ICON));
            miLp.gravity = Gravity.CENTER;
            micCircle.addView(micSendIcon, miLp);
            micCircle.setClickable(true);
            micCircle.setLayoutParams(new LinearLayout.LayoutParams(
                    dp(Dimens.OV_MIC_SIZE), dp(Dimens.OV_MIC_SIZE)));
            micCircle.setOnClickListener(v -> {
                if (replyEdit != null && replyEdit.getText().toString().trim().length() > 0) {
                    sendReply();
                } else {
                    startOverlayDictation();
                }
            });
            bar.addView(micCircle);
            bubbleView.addView(bar);

            int sh = getResources().getDisplayMetrics().heightPixels;
            WindowManager.LayoutParams p = overlayParams(sw - dp(24),
                    WindowManager.LayoutParams.WRAP_CONTENT, false);
            p.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
            p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
            p.x = dp(12);
            int estH = dp(170);
            int safeT = dp(36), safeB = sh - dp(28);
            int yAbove = petParams.y - estH - dp(6);
            p.y = yAbove >= safeT ? yAbove : petParams.y + dp(petH()) + dp(6);
            p.y = Math.max(safeT, Math.min(p.y, Math.max(safeT, safeB - estH)));
            bubbleBaseY = p.y;
            bubbleParams = p;
            try { wm.addView(bubbleView, p); } catch (Exception ignored) {}
            bubbleView.setAlpha(0f);
            bubbleView.setTranslationY(dp(8));
            bubbleView.animate().alpha(1f).translationY(0).setDuration(200)
                    .setInterpolator(new DecelerateInterpolator()).start();
            scheduleBubbleHide(30_000);
        });
    }

    /**
     * 悬浮层听写：用系统 SpeechRecognizer，结果只填进「回她一句」，不自动发送。
     * 系统听写可能走云端（取决于机型），这里不额外保存识别结果。
     */
    private void startOverlayDictation() {
        if (overlayListening && overlaySpeech != null) {
            try { overlaySpeech.stopListening(); } catch (Exception ignored) {}
            overlayListening = false;
            if (bubbleText != null) bubbleText.setText("好，不听了。");
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            if (bubbleText != null) bubbleText.setText("没有麦克风权限。去「她」页开一下，或者直接打字。");
            scheduleBubbleHide(20_000);
            return;
        }
        if (overlaySpeech == null) {
            overlaySpeech = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
            overlaySpeech.setRecognitionListener(new android.speech.RecognitionListener() {
                @Override public void onReadyForSpeech(android.os.Bundle b) {}
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float v) {}
                @Override public void onBufferReceived(byte[] b) {}
                @Override public void onEndOfSpeech() { overlayListening = false; }
                @Override public void onError(int error) {
                    overlayListening = false;
                    if (bubbleText != null) bubbleText.setText("没听清，再说一次吧。");
                    scheduleBubbleHide(12_000);
                }
                @Override public void onResults(android.os.Bundle results) {
                    overlayListening = false;
                    java.util.ArrayList<String> list = results.getStringArrayList(
                            android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                    if (list != null && !list.isEmpty() && replyEdit != null) {
                        replyEdit.setText(list.get(0));
                        replyEdit.setSelection(replyEdit.getText().length());
                        if (bubbleText != null) bubbleText.setText("听到了，点右边的箭头发给我。");
                    }
                    scheduleBubbleHide(40_000);
                }
                @Override public void onPartialResults(android.os.Bundle b) {}
                @Override public void onEvent(int i, android.os.Bundle b) {}
            });
        }
        try {
            android.content.Intent intent = new android.content.Intent(
                    android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "zh-CN");
            overlaySpeech.startListening(intent);
            overlayListening = true;
            if (bubbleText != null) bubbleText.setText("在听，说完会自动填进来…");
            scheduleBubbleHide(25_000);
        } catch (Exception e) {
            overlayListening = false;
            if (bubbleText != null) bubbleText.setText("这台手机没有可用的语音识别，先打字陪我吧。");
            scheduleBubbleHide(15_000);
        }
    }

    private void scheduleBubbleHide(long delayMs) {
        if (bubbleHide != null) handler.removeCallbacks(bubbleHide);
        bubbleHide = () -> {
            // 正在输入时不收起，延后 15 秒再检查
            if (replyEdit != null && replyEdit.hasFocus()
                    && replyEdit.getText().toString().trim().length() > 0) {
                scheduleBubbleHide(15_000);
                return;
            }
            hideBubble();
        };
        handler.postDelayed(bubbleHide, delayMs);
    }

    private void hideBubble() {
        bubbleGen++; // 作废任何待显示的气泡请求
        unfocusReply(); // 先收键盘、交还焦点，再收气泡
        micSendIcon = null;
        micCircle = null;
        bubbleCards = null;
        talking = false;
        updatePetState();
        if (bubbleView != null) {
            removeView(bubbleView);
            bubbleView = null;
        }
        scheduleHalfHide();
    }

    // ---------- 交代的定时提醒 ----------

    /** 每 20 秒看一眼交代清单，到点的就用气泡提醒主人（本地触发，不发服务端）。 */
    private final Runnable reminderLoop = new Runnable() {
        @Override
        public void run() {
            try { checkReminders(); } catch (Exception ignored) {}
            handler.postDelayed(this, 20_000);
        }
    };

    private void checkReminders() {
        if (prefs == null || prefs.paused()) return;
        JSONArray arr;
        try { arr = new JSONArray(prefs.tasksJson()); } catch (Exception e) { return; }
        long now = System.currentTimeMillis();
        boolean changed = false;
        String firedText = null;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject t = arr.optJSONObject(i);
            if (t == null || t.optBoolean("done", false)) continue;
            long due = t.optLong("due", 0);
            if (due <= 0 || now < due) continue;
            String text = t.optString("text", "");
            try {
                if ("daily".equals(t.optString("repeat", "once"))) {
                    t.put("due", TaskTime.nextDaily(due, now));
                } else {
                    t.put("due", 0);
                    t.put("fired_at", now);
                }
            } catch (Exception ignored) {}
            changed = true;
            if (firedText == null && !text.isEmpty()) firedText = text;
        }
        if (!changed) return;
        prefs.setTasksJson(arr.toString());   // 先落盘，免得提醒重复响
        if (firedText != null) {
            showBubble("该做「" + firedText + "」啦", false, "talk");
        }
    }

    // ---------- 看屏传话 ----------

    private final Runnable captureLoop = new Runnable() {
        @Override
        public void run() {
            try {
                maybeCapture();
            } catch (Exception ignored) {
            }
            handler.postDelayed(this, (long) (Prefs.intervalMs(prefs.effectiveMode()) * captureMultiplier));
        }
    };

    private void maybeCapture() {
        if (System.currentTimeMillis() < uploadBackoffUntil) return;
        if (prefs.token().isEmpty()) return;
        if (prefs.paused()) return;
        if (System.currentTimeMillis() < prefs.mutedUntil()) return;
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        if (km != null && km.isKeyguardLocked()) return;
        String pkg = foregroundPkg;
        if (pkg == null || pkg.isEmpty() || prefs.isBlacklisted(pkg)) return;
        if (isSystemUi(pkg)) return;      // 系统界面不看
        if (isKeyboardVisible()) return;  // 键盘弹出=正在打字，不看不打扰
        if (hasSensitiveNode()) return;   // 密码框/卡号/身份证/验证码不看

        takeScreenshot(Display.DEFAULT_DISPLAY, bg, new TakeScreenshotCallback() {
            @Override
            public void onSuccess(ScreenshotResult result) {
                HardwareBuffer buffer = result.getHardwareBuffer();
                try {
                    // 检查与截图之间用户可能已经切走（比如切进了支付页），
                    // 落地前再确认一次前台包名/锁屏/敏感页，不一致就丢弃这帧。
                    if (!stillSafeToKeep(pkg)) return;
                    Bitmap hw = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                    if (hw == null) return;
                    Bitmap bmp = hw.copy(Bitmap.Config.ARGB_8888, false);
                    hw.recycle();
                    if (bmp == null) return;
                    processFrame(bmp, pkg);
                } catch (Exception ignored) {
                } finally {
                    try { buffer.close(); } catch (Exception ignored) {}
                }
            }

            @Override
            public void onFailure(int errorCode) {
                // 系统限流等，静默等下一轮
            }
        });
    }

    /** 截图异步落地前的复核：页面还是那个页面、没锁屏、没有敏感内容，才算安全。 */
    private boolean stillSafeToKeep(String expectedPkg) {
        try {
            if (prefs.paused()) return false;
            KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            if (km != null && km.isKeyguardLocked()) return false;
            String now = foregroundPkg;
            if (now == null || now.isEmpty() || !now.equals(expectedPkg)) return false;
            if (prefs.isBlacklisted(now) || isSystemUi(now)) return false;
            if (hasSensitiveNode()) return false;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isSystemUi(String pkg) {
        return pkg.startsWith("com.android.systemui")
                || pkg.equals("com.android.settings")
                || pkg.contains("packageinstaller")
                || pkg.contains("permissioncontroller");
    }

    private boolean isKeyboardVisible() {
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private boolean hasSensitiveNode() {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return true;      // 拿不到窗口内容就不要猜，直接跳过
            int[] budget = {400}; // 节点扫描预算，防卡顿
            boolean found = scanSensitive(root, 0, budget);
            root.recycle();
            if (!found && budget[0] <= 0) return true; // 预算用完=没扫完，保守跳过
            return found;
        } catch (Exception e) {
            return true;                        // 抛异常说明状态不明，宁可不看
        }
    }

    private boolean scanSensitive(AccessibilityNodeInfo node, int depth, int[] budget) {
        if (node == null || depth > 12 || budget[0]-- <= 0) return false;
        if (node.isPassword()) return true;
        CharSequence t = node.getText();
        if (t != null && looksSecret(t.toString())) return true;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                boolean found = scanSensitive(child, depth + 1, budget);
                child.recycle();
                if (found) return true;
            }
        }
        return false;
    }

    /** 秘密文本粗筛：长卡号 / 身份证号 / 验证码+数字。只判断不记录内容。 */
    private boolean looksSecret(String text) {
        if (text == null || text.length() < 4) return false;
        String digits = text.replaceAll("[^0-9]", "");
        if (digits.length() >= 16 && digits.length() <= 19
                && text.replaceAll("[0-9\\s-]", "").length() <= 4) return true; // 疑似银行卡号
        if (text.matches(".*[0-9]{17}[0-9Xx].*")) return true; // 身份证号
        if ((text.contains("验证码") || text.contains("校验码")) && digits.length() >= 4) return true;
        return false;
    }

    private float[] luminanceGrid(Bitmap bmp) {
        Bitmap small = Bitmap.createScaledBitmap(bmp, 64, 36, true);
        float[] grid = new float[64 * 36];
        int[] pixels = new int[64 * 36];
        small.getPixels(pixels, 0, 64, 0, 0, 64, 36);
        for (int i = 0; i < pixels.length; i++) {
            int c = pixels[i];
            grid[i] = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c);
        }
        if (small != bmp) small.recycle();
        return grid;
    }

    private void processFrame(Bitmap bmp, String pkg) {
        try {
            // 上传最小间隔 8 秒（together 档也不突破），省电省流量；
            // 节流时不更新 lastGrid，变化不会被吞掉，下一轮仍会上传
            if (System.currentTimeMillis() - lastUploadAt < 8_000) {
                bmp.recycle();
                return;
            }
            float[] grid = luminanceGrid(bmp);
            // 几乎全黑：多半是受保护页面（FLAG_SECURE / DRM）或屏幕刚灭，宁可不传
            double meanLum = 0;
            for (float v : grid) meanLum += v;
            meanLum /= grid.length;
            if (meanLum < 3.0) {
                bmp.recycle();
                return;
            }
            if (lastGrid != null) {
                double sum = 0;
                int changed = 0;
                for (int i = 0; i < grid.length; i++) {
                    double d = Math.abs(grid[i] - lastGrid[i]);
                    sum += d;
                    if (d > 22) changed++;
                }
                double mean = sum / grid.length;
                if (mean < 3.0 && changed < grid.length * 0.03) {
                    bmp.recycle();
                    return; // 画面基本没变，不打扰 Muse
                }
            }
            lastGrid = grid;

            int w = bmp.getWidth(), h = bmp.getHeight();
            int longest = Math.max(w, h);
            Bitmap out = bmp;
            if (longest > 960) {
                float scale = 960f / longest;
                out = Bitmap.createScaledBitmap(bmp, Math.round(w * scale), Math.round(h * scale), true);
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            out.compress(Bitmap.CompressFormat.JPEG, 68, baos);
            if (out != bmp) out.recycle();
            bmp.recycle();
            String appName = pkg;
            try {
                android.content.pm.PackageManager pm = getPackageManager();
                appName = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
            } catch (Exception ignored) {}
            Api.uploadFrame(baos.toByteArray(), prefs.effectiveMode(), pkg, appName, prefs.token());
            online = true;
            showThinking(); // 已递给 Muse，她在看
            handler.post(this::updatePetState);
            lastUploadAt = System.currentTimeMillis();
            uploadFailures = 0;
        } catch (Exception e) {
            // 上传失败指数退避：8s -> 16s -> 32s -> 60s 封顶
            uploadFailures = Math.min(uploadFailures + 1, 4);
            long backoff = Math.min(60_000L, 8_000L << (uploadFailures - 1));
            uploadBackoffUntil = System.currentTimeMillis() + backoff;
            online = false;
            handler.post(this::updatePetState);
        }
    }

    // ---------- 收 Muse 的话 ----------

    private final Runnable pollLoop = new Runnable() {
        @Override
        public void run() {
            // 看门狗：小宠物被系统移除就立刻补回来
            try { ensurePetVisible(); updatePetState(); } catch (Exception ignored) {}
            // 每分钟上报一次状态，让 Muse 知道小宠物还活着
            long now = System.currentTimeMillis();
            // 忙（正在打字）状态一变就立刻上报：服务端据此决定要不要等她打完再说话
            boolean busy = isKeyboardVisible();
            busyNow = busy;
            if (busy != lastBusyPosted) {
                lastBusyPosted = busy;
                lastStatePostAt = now;
                Api.postState(prefs, true);
            } else if (now - lastStatePostAt > 60_000) {
                lastStatePostAt = now;
                Api.postState(prefs, true);
            }
            bg.execute(PetService.this::pollEvents);
            // 轮询失败指数退避：3s -> 6s -> 12s -> 24s -> 48s -> 60s 封顶
            long delay = Math.min(60_000L, 3_000L << Math.min(pollFailures, 5));
            handler.postDelayed(this, delay);
        }
    };

    private void pollEvents() {
        String token = prefs.token();
        if (token.isEmpty()) return;
        try {
            JSONObject res = Api.getJson("/events?since=" + prefs.lastSeq(), token);
            // 0.8~2：小于 1 表示看得更勤（服务端在她等主人接话时下发）
            captureMultiplier = Math.max(0.8, Math.min(2.0, res.optDouble("capture_multiplier", 1.0)));
            online = true;
            JSONArray events = res.optJSONArray("events");
            pollFailures = 0;
            if (events == null) return;
            long maxSeq = prefs.lastSeq();
            for (int i = 0; i < events.length(); i++) {
                JSONObject ev = events.getJSONObject(i);
                maxSeq = Math.max(maxSeq, ev.optLong("seq", 0));
                String type = ev.optString("type");
                if ("reply".equals(type)) {
                    String text = ev.optString("text");
                    if (!text.isEmpty() && !prefs.recordOnly()
                            && System.currentTimeMillis() >= prefs.mutedUntil()) {
                        showBubble(text, false, ev.optString("emotion", "talk"));
                        speak(text);
                    }
                } else if ("control".equals(type)) {
                    if (ev.has("mode")) prefs.setMode(ev.optString("mode", prefs.mode()));
                    if (ev.has("muted_until")) prefs.setMutedUntil(ev.optLong("muted_until", 0));
                    if (ev.has("paused")) prefs.setPaused(ev.optBoolean("paused", false));
                    if (ev.has("record_only")) prefs.setRecordOnly(ev.optBoolean("record_only", false));
                    handler.post(this::updatePetState);
                    Api.postState(prefs, true);
                }
            }
            prefs.setLastSeq(maxSeq);
            pollFailures = 0;
        } catch (Exception e) {
            pollFailures = Math.min(pollFailures + 1, 6);
            online = false;
            handler.post(this::updatePetState);
        }
    }
}
