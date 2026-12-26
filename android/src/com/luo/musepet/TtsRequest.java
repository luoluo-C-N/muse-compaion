package com.luo.musepet;

/**
 * 在线 TTS 的请求体：按 OpenAI 兼容的 /v1/audio/speech 形状拼 JSON。
 * 纯字符串处理，不依赖 Android，可以直接单测。
 */
public final class TtsRequest {
    private TtsRequest() {}

    /** 拼请求体：{"model":..., "input":..., "voice":..., "response_format":"mp3"}。 */
    public static String body(String model, String voice, String text) {
        return "{\"model\":\"" + esc(model == null ? "" : model)
                + "\",\"input\":\"" + esc(text == null ? "" : text)
                + "\",\"voice\":\"" + esc(voice == null ? "" : voice)
                + "\",\"response_format\":\"mp3\"}";
    }

    /** 只做最小转义（引号、反斜杠、换行、制表），够用且不引依赖。 */
    static String esc(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 接口地址是否看着像一个可用的 HTTP(S) 地址（只做提示用，不拦人）。 */
    public static boolean looksLikeHttp(String endpoint) {
        if (endpoint == null) return false;
        String e = endpoint.trim().toLowerCase(java.util.Locale.ROOT);
        return e.startsWith("https://") || e.startsWith("http://");
    }
}
