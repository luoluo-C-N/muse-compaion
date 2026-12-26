package com.luo.musepet;

/**
 * 全局主题：一套主题决定页面渐变、舞台渐变、卡片底、强调色、文字色和页签栏底色。
 * 纯数据，不依赖 Android，可以直接单测。
 */
public final class Themes {
    public static final class Palette {
        public final String key, name;
        public final int pageTop, pageBottom;
        public final int stage1, stage2, stage3;
        public final int card, accent, accentSoft, textStrong, textMuted, bar;
        Palette(String key, String name, int pageTop, int pageBottom, int stage1, int stage2, int stage3,
                int card, int accent, int accentSoft, int textStrong, int textMuted, int bar) {
            this.key = key; this.name = name;
            this.pageTop = pageTop; this.pageBottom = pageBottom;
            this.stage1 = stage1; this.stage2 = stage2; this.stage3 = stage3;
            this.card = card; this.accent = accent; this.accentSoft = accentSoft;
            this.textStrong = textStrong; this.textMuted = textMuted; this.bar = bar;
        }
    }

    public static final Palette PINK = new Palette("pink", "奶油粉",
            0xFFFFF3F7, 0xFFF1E9FF,
            0xFFFFE3EF, 0xFFE7DBFF, 0xFFD9C7F5,
            0xFFFFFBFD, 0xFFB79CED, 0xFFFFE3EF, 0xFF4A3A75, 0xFF9A86C8, 0xFFFFFBFD);
    public static final Palette MINT = new Palette("mint", "薄荷",
            0xFFF2FBF6, 0xFFE6F6F0,
            0xFFD9F3E6, 0xFFD0EDF0, 0xFFC9E4F5,
            0xFFFBFEFC, 0xFF5FBF9A, 0xFFDFF4EA, 0xFF2F5D4E, 0xFF7FA396, 0xFFFBFEFC);
    public static final Palette LILAC = new Palette("lilac", "樱紫",
            0xFFF4F1FF, 0xFFE9E4FF,
            0xFFE3D9FF, 0xFFD9CFF5, 0xFFC9BFF0,
            0xFFFDFCFF, 0xFF8E7BE0, 0xFFE7E0FB, 0xFF3F3470, 0xFF8B80B8, 0xFFFDFCFF);
    public static final Palette SKY = new Palette("sky", "海盐蓝",
            0xFFF2F8FF, 0xFFE6F1FB,
            0xFFD9E9F7, 0xFFCDE0F5, 0xFFC2D6F0,
            0xFFFBFDFF, 0xFF5E9BD8, 0xFFDDEBF9, 0xFF2F4B66, 0xFF7E97B0, 0xFFFBFDFF);
    public static final Palette AMBER = new Palette("amber", "暖杏",
            0xFFFFF8F0, 0xFFFDEFE0,
            0xFFFFE7CF, 0xFFFFDCC0, 0xFFFFD0B0,
            0xFFFFFCF7, 0xFFE08F45, 0xFFFFEEDD, 0xFF6B4A2F, 0xFFB08A6A, 0xFFFFFCF7);
    public static final Palette DUSK = new Palette("dusk", "暮色紫",
            0xFFF3F1FA, 0xFFE9E6F5,
            0xFFDCD6F0, 0xFFD2CBEA, 0xFFC6BEE3,
            0xFFFBFAFF, 0xFF8B7CD8, 0xFFE9E4F8, 0xFF45406B, 0xFF8B85B0, 0xFFFBFAFF);

    public static final Palette[] ALL = {PINK, MINT, LILAC, SKY, AMBER, DUSK};

    private Themes() {}

    public static Palette byKey(String key) {
        if (key != null) for (Palette p : ALL) if (p.key.equals(key)) return p;
        return PINK;
    }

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
}
