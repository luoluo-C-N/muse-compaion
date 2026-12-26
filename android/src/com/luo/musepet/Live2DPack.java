package com.luo.musepet;

import java.io.File;

/**
 * Live2D 模型包校验：只认参考实现那套目录结构——
 *
 * <pre>
 * runtime/live2dcubismcore.min.js
 * runtime/cubism-framework.js
 * runtime/shaders/...            (至少一个)
 * character/index.json           ({"schema":1,"name":...,"model":...})
 * </pre>
 *
 * <p>只做「能不能用」的判断，不负责渲染。纯 java.io，不依赖 Android，可以直接单测；
 * 没有装包时返回 {@link #MISSING}，界面据此回退到 2D 姿势图。
 */
public final class Live2DPack {
    public static final String OK = null;                 // 可用
    public static final String MISSING = "runtime_missing";        // 还没装
    public static final String RUNTIME_INCOMPLETE = "runtime_incomplete";
    public static final String CHARACTER_MISSING = "character_missing";
    public static final String BAD_INDEX = "bad_index";
    public static final String MODEL_MISSING = "model_missing";

    private Live2DPack() {}

    /** @return null 表示可用；否则返回一个原因码。 */
    public static String check(File packDir) {
        if (packDir == null || !packDir.isDirectory()) return MISSING;
        File runtime = new File(packDir, "runtime");
        if (!runtime.isDirectory()) return MISSING;
        if (!new File(runtime, "live2dcubismcore.min.js").isFile()
                || !new File(runtime, "cubism-framework.js").isFile()) return RUNTIME_INCOMPLETE;
        File shaders = new File(runtime, "shaders");
        if (!shaders.isDirectory() || firstRegularFile(shaders) == null) return RUNTIME_INCOMPLETE;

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
        if (!new File(character, model).isFile()) return MODEL_MISSING;
        return OK;
    }

    public static boolean usable(File packDir) {
        return check(packDir) == OK;
    }

    /** 给界面看的一句话说明。 */
    public static String describe(String reason) {
        if (reason == null) return "模型包可用";
        switch (reason) {
            case MISSING: return "还没装模型包";
            case RUNTIME_INCOMPLETE: return "模型包缺运行时文件";
            case CHARACTER_MISSING: return "模型包缺 character/index.json";
            case BAD_INDEX: return "index.json 内容不对";
            case MODEL_MISSING: return "index.json 指到的模型文件不存在";
            default: return "模型包有问题";
        }
    }

    /** 从最简单的 JSON 里取一个字符串字段（不引入 JSON 库，保持可单测）。 */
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

    private static File firstRegularFile(File dir) {
        File[] kids = dir.listFiles();
        if (kids == null) return null;
        for (File f : kids) {
            if (f.isFile()) return f;
            File nested = firstRegularFile(f);
            if (nested != null) return nested;
        }
        return null;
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
