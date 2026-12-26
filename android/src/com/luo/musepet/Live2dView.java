package com.luo.musepet;

import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;

import java.io.File;

/**
 * Live2D 小人视图：把 {@link Live2DPack} 校验过的模型包装成可塞进悬浮窗的 WebView，支持运行时换包。
 *
 * <p>与 {@link VrmView} 保持同一套调用方式，上层不用关心底下是 3D 还是 Live2D。
 */
public final class Live2dView {

    private Live2dView() {}

    /**
     * 模型包根目录：优先外部私有目录（adb push 可直接写入，不需要 debug 包），
     * 没有时退回内部私有目录。
     */
    public static File packsRoot(Context ctx) {
        File ext = ctx.getExternalFilesDir(null);
        if (ext != null) {
            File p = new File(ext, "live2d/packs");
            if (p.isDirectory()) return p;
        }
        File in = new File(ctx.getFilesDir(), "live2d/packs");
        if (in.isDirectory()) return in;
        if (ext != null) return new File(ext, "live2d/packs");
        return in;
    }

    /** @return 可用则返回 WebView；包不完整或 WebView 内核缺失返回 null */
    public static WebView create(Context ctx, File packDir) {
        if (!Live2DPack.usable(packDir)) return null;
        WebView v;
        try {
            v = new WebView(ctx);
        } catch (Throwable t) {
            return null;
        }
        v.setBackgroundColor(Color.TRANSPARENT);
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        v.setVerticalScrollBarEnabled(false);
        v.setHorizontalScrollBarEnabled(false);
        v.setOverScrollMode(View.OVER_SCROLL_NEVER);
        v.setClickable(false);
        v.setLongClickable(false);
        v.setFocusable(false);

        WebSettings s = v.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(true);
        try {
            s.setAllowFileAccessFromFileURLs(true);
            s.setAllowUniversalAccessFromFileURLs(true);
        } catch (Throwable ignored) {}
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);

        v.setTag(packDir.getAbsolutePath());
        v.loadUrl(pageUrlOf(packDir));
        return v;
    }

    /** 运行时换包：直接重新 loadUrl，旧实例复用，不新建 WebView。 */
    public static void setPack(WebView v, File packDir) {
        if (v == null || !Live2DPack.usable(packDir)) return;
        v.setTag(packDir.getAbsolutePath());
        v.loadUrl(pageUrlOf(packDir));
    }

    public static String currentPack(WebView v) {
        if (v == null || v.getTag() == null) return null;
        return String.valueOf(v.getTag());
    }

    /** 情绪：calm / happy / shy / sad / angry / surprised / confused / smug / sleepy / worried */
    public static void setEmotion(WebView v, String emotion) {
        call(v, "setEmotion('" + esc(emotion) + "')");
    }

    public static void say(WebView v, String text) {
        call(v, "say('" + esc(text) + "')");
    }

    public static void setSpeaking(WebView v, boolean on) {
        call(v, "setSpeaking(" + on + ")");
    }

    public static void setVolume(WebView v, float volume) {
        call(v, "setVolume(" + volume + ")");
    }

    public static void setPointer(WebView v, float x, float y) {
        call(v, "setPointer(" + x + "," + y + ")");
    }

    public static void setFraming(WebView v, boolean full) {
        call(v, "setFraming('" + (full ? "full" : "bust") + "')");
    }

    /** 播放模型自带的动作组（组名因模型而异，如 Idle / Tap） */
    public static void motion(WebView v, String group) {
        call(v, "motion('" + esc(group) + "')");
    }

    /** 页面加载完成后再补一次情绪，避免刚换包时状态丢失 */
    public static void reloadState(WebView v, String emotion) {
        setEmotion(v, emotion);
    }

    public static void release(WebView v) {
        if (v == null) return;
        try {
            v.loadUrl("about:blank");
            v.removeAllViews();
            v.destroy();
        } catch (Throwable ignored) {}
    }

    private static String pageUrlOf(File packDir) {
        String model = Live2DPack.jsonField(safeRead(new File(new File(packDir, "character"), "index.json")), "model");
        if (model == null) model = "";
        return Live2DPack.pageUrl(packDir, model);
    }

    private static void call(WebView v, String js) {
        if (v == null) return;
        try {
            v.evaluateJavascript("window.MuseLive2D&&MuseLive2D." + js, null);
        } catch (Throwable ignored) {}
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("'", "\\'")
                .replace("\n", " ").replace("\r", " ");
    }

    private static String safeRead(File f) {
        try {
            return new String(java.nio.file.Files.readAllBytes(f.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}
