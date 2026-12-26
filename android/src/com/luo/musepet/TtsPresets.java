package com.luo.musepet;

/**
 * 在线 TTS 的常用服务商预设：点一下就把地址 / 模型 / 音色填好，Key 仍要自己填。
 * 纯数据，不依赖 Android，可以直接单测。都是 OpenAI 兼容的 /v1/audio/speech。
 */
public final class TtsPresets {
    public static final class Preset {
        public final String key, name, endpoint, model, voice;
        public final String[] voices;
        Preset(String key, String name, String endpoint, String model, String voice, String[] voices) {
            this.key = key; this.name = name; this.endpoint = endpoint;
            this.model = model; this.voice = voice; this.voices = voices;
        }
    }

    public static final Preset OPENAI = new Preset(
            "openai", "OpenAI",
            "https://api.openai.com/v1/audio/speech",
            "tts-1", "alloy",
            new String[]{"alloy", "echo", "fable", "onyx", "nova", "shimmer"});

    public static final Preset SILICONFLOW = new Preset(
            "siliconflow", "硅基流动",
            "https://api.siliconflow.cn/v1/audio/speech",
            "FunAudioLLM/CosyVoice2-0.5B", "alex",
            new String[]{"alex", "anna", "bella", "benjamin", "claire", "david", "diana"});

    public static final Preset CUSTOM = new Preset(
            "custom", "自定义", "", "tts-1", "alloy", new String[0]);

    public static final Preset[] ALL = {OPENAI, SILICONFLOW, CUSTOM};

    private TtsPresets() {}

    public static String[] keys() {
        String[] out = new String[ALL.length];
        for (int i = 0; i < ALL.length; i++) out[i] = ALL[i].key;
        return out;
    }

    public static String[] names() {
        String[] out = new String[ALL.length];
        for (int i = 0; i < ALL.length; i++) out[i] = ALL[i].name;
        return out;
    }

    public static Preset byKey(String key) {
        if (key != null) for (Preset p : ALL) if (p.key.equals(key)) return p;
        return CUSTOM;
    }

    public static String[] voices(String key) {
        return byKey(key).voices;
    }
}
