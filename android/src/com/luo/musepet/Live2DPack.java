package com.luo.musepet;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Live2D 模型包校验与枚举。
 *
 * <pre>
 * live2d/packs/&lt;包名&gt;/runtime/index.html
 * live2d/packs/&lt;包名&gt;/runtime/app.js                        (pixi + live2d 播放器打包产物)
 * live2d/packs/&lt;包名&gt;/runtime/live2dcubismcore.min.js       (Cubism 4 Core)
 * live2d/packs/&lt;包名&gt;/character/index.json                  {"schema":1,"name":...,"model":...}
 * live2d/packs/&lt;包名&gt;/character/&lt;model&gt;                    .model3.json 及其引用的 moc3/贴图
 * </pre>
 *
 * <p>只判断「能不能用」并列出所有可用包，不负责渲染。纯 java.io，可直接单测；
 * 一个包都没有时返回空列表，界面回退到 2D 姿势图。
 */
public final class Live2DPack {
    public static final String OK = null;
    public static final String MISSING = "live2d_missing";
    public static final String RUNTIME_INCOMPLETE = "live2d_runtime_incomplete";
    public static final String CHARACTER_MISSING = "live2d_character_missing";
    public static final String BAD_INDEX = "live2d_bad_index";
    public static final String MODEL_MISSING = "live2d_model_missing";

    private Live2DPack() {}

    /** @return null 表示可用；否则返回一个原因码。 */
    public static String check(File packDir) {
        if (packDir == null || !packDir.isDirectory()) return MISSING;
        File runtime = new File(packDir, "runtime");
        if (!runtime.isDirectory()) return MISSING;
        if (!new File(runtime, "index.html").isFile()
                || !new File(runtime, "app.js").isFile()
                || !new File(runtime, "live2dcubismcore.min.js").isFile()) return RUNTIME_INCOMPLETE;

        File character = new File(packDir, "character");
        File index = new File(character, "index.json");
        if (!index.isFile()) return CHARACTER_MISSING;

        String json;
        try {
            json = readFile(index);
        } catch (Exception e) {
            return BAD_INDEX;
        }
        String model = jsonField(json, "model");
        if (model == null || model.isEmpty()) return BAD_INDEX;
        if (model.contains("..") || model.contains("/") || model.contains("\\")) return BAD_INDEX;
        if (!new File(character, model).isFile()) return MODEL_MISSING;
        return OK;
    }

    public static boolean usable(File packDir) {
        return check(packDir) == OK;
    }

    /** 列出 packs 根目录下所有可用包，按目录名排序，不可用的直接跳过。 */
    public static List<File> list(File packsRoot) {
        List<File> out = new ArrayList<>();
        if (packsRoot == null || !packsRoot.isDirectory()) return out;
        File[] kids = packsRoot.listFiles();
        if (kids == null) return out;
        Arrays.sort(kids, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File k : kids) {
            if (k.isDirectory() && usable(k)) out.add(k);
        }
        return out;
    }

    /** 包名：优先 index.json 的 name，取不到就用目录名。 */
    public static String displayName(File packDir) {
        try {
            String json = readFile(new File(new File(packDir, "character"), "index.json"));
            String name = jsonField(json, "name");
            if (name != null && !name.isEmpty()) return name;
        } catch (Exception ignored) {}
        return packDir.getName();
    }

    /** 给界面看的一句话说明。 */
    public static String describe(String reason) {
        if (reason == null) return "模型包可用";
        switch (reason) {
            case MISSING: return "还没装 Live2D 模型包";
            case RUNTIME_INCOMPLETE: return "模型包缺运行时文件";
            case CHARACTER_MISSING: return "模型包缺 character/index.json";
            case BAD_INDEX: return "index.json 内容不对";
            case MODEL_MISSING: return "index.json 指到的模型文件不存在";
            default: return "模型包有问题";
        }
    }

    /** 页面入口地址，WebView 直接 loadUrl 用。 */
    public static String pageUrl(File packDir, String model) {
        String path = new File(new File(packDir, "runtime"), "index.html").getAbsolutePath();
        String q;
        try {
            q = java.net.URLEncoder.encode("../character/" + model, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            q = "../character/" + model;
        }
        return "file://" + path + "?ui=0&model=" + q;
    }

    static String jsonField(String json, String key) {
        if (json == null || key == null) return null;
        int k = json.indexOf("\"" + key + "\"");
        if (k < 0) return null;
        int colon = json.indexOf(':', k);
        if (colon < 0) return null;
        int q1 = json.indexOf('"', colon);
        if (q1 < 0) return null;
        int q2 = json.indexOf('"', q1 + 1);
        if (q2 < 0) return null;
        return json.substring(q1 + 1, q2);
    }

    private static String readFile(File f) throws Exception {
        java.io.BufferedReader r = new java.io.BufferedReader(
                new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        try {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        } finally {
            r.close();
        }
        return sb.toString();
    }
}
