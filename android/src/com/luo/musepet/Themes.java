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
        /** 卡片实色：不含透明度，铺底一律用它。 */
        public final int card;
        /** 玻璃层的不透明度（0-255）：255=完全实色，越小越透。只有明确要透出背景的浮层才用。 */
        public final int cardAlpha;
        public final int accent, accentSoft;
        public final int ink, inkMuted, inkFaint, rule;
        public final int textStrong, textMuted;   // 兼容旧字段（= ink / inkMuted）
        public final int bar;
        public final boolean dark;
        Palette(String key, String name, int pageTop, int pageBottom, int stage1, int stage2, int stage3,
                int card, int cardAlpha, int accent, int accentSoft,
                int ink, int inkMuted, int inkFaint, int rule, int bar, boolean dark) {
            this.key = key; this.name = name;
            this.pageTop = pageTop; this.pageBottom = pageBottom;
            this.stage1 = stage1; this.stage2 = stage2; this.stage3 = stage3;
            this.card = card; this.cardAlpha = cardAlpha;
            this.accent = accent; this.accentSoft = accentSoft;
            this.ink = ink; this.inkMuted = inkMuted; this.inkFaint = inkFaint; this.rule = rule;
            this.textStrong = ink; this.textMuted = inkMuted;
            this.bar = bar; this.dark = dark;
        }

        /**
         * 玻璃浮层专用：把卡片实色按 {@link #cardAlpha} 叠到背景色上，结果不透明。
         * 只有抽屉、悬浮小窗这类要透出背景的地方才用；普通卡片直接用 {@link #card}。
         */
        public int cardGlass(int backdrop) {
            int a = cardAlpha & 0xFF;
            int r = (((card >> 16) & 0xFF) * a + ((backdrop >> 16) & 0xFF) * (255 - a)) / 255;
            int g = (((card >> 8) & 0xFF) * a + ((backdrop >> 8) & 0xFF) * (255 - a)) / 255;
            int b = ((card & 0xFF) * a + (backdrop & 0xFF) * (255 - a)) / 255;
            return 0xFF000000 | (r << 16) | (g << 8) | b;
        }
    }

    // 低饱和「晨雾」配色：三级文字 ink / inkMuted / inkFaint，强调色只用于选中与主操作
    public static final Palette PINK = new Palette("pink", "奶油粉",
            0xFFFBF5F9, 0xFFF7F2FB,
            0xFFFBE8F1, 0xFFF3E8FB, 0xFFEDE1F8,
            0xFFFFFCFE, 0xFF, 0xFFB07AD0, 0xFFF7EEFA,
            0xFF2A2433, 0xFF6A6277, 0xFF8C8798, 0xFFE9DFEF, 0xFFFFFCFE, false);
    public static final Palette MINT = new Palette("mint", "薄荷",
            0xFFF4FBF8, 0xFFEEF7F3,
            0xFFE4F5EC, 0xFFDDF1F0, 0xFFD6EBF2,
            0xFFFCFEFD, 0xFF, 0xFF4FA98A, 0xFFE7F4EE,
            0xFF22332D, 0xFF5C736B, 0xFF869891, 0xFFDDE9E3, 0xFFFCFEFD, false);
    public static final Palette LILAC = new Palette("lilac", "樱紫",
            0xFFF7F4FF, 0xFFF1EDFC,
            0xFFECE4FF, 0xFFE6DEFA, 0xFFDDD3F5,
            0xFFFDFCFF, 0xFF, 0xFF8E7BE0, 0xFFEFEAFC,
            0xFF2C2650, 0xFF665F8C, 0xFF8C87AC, 0xFFE4DFF5, 0xFFFDFCFF, false);
    public static final Palette SKY = new Palette("sky", "海盐蓝",
            0xFFF3F9FF, 0xFFEDF5FC,
            0xFFE1EFFA, 0xFFD8E7F7, 0xFFCEDDF2,
            0xFFFBFDFF, 0xFF, 0xFF5E9BD8, 0xFFE6F1FB,
            0xFF22303F, 0xFF586B80, 0xFF8496AA, 0xFFDCE6F2, 0xFFFBFDFF, false);
    public static final Palette AMBER = new Palette("amber", "暖杏",
            0xFFFFF9F2, 0xFFFDF3E8,
            0xFFFDEDDC, 0xFFFBE4CE, 0xFFF7D9BE,
            0xFFFFFCF8, 0xFF, 0xFFE08F45, 0xFFFBEFE2,
            0xFF3A2C1E, 0xFF7A6450, 0xFFA08B76, 0xFFF0E3D4, 0xFFFFFCF8, false);
    public static final Palette DUSK = new Palette("dusk", "暮色紫",
            0xFFF5F3FB, 0xFFEFECF8,
            0xFFE7E2F5, 0xFFE0D9F0, 0xFFD7CFEA,
            0xFFFCFBFF, 0xFF, 0xFF8B7CD8, 0xFFEEEAF9,
            0xFF2B2848, 0xFF66618A, 0xFF8C87AA, 0xFFE2DEF2, 0xFFFCFBFF, false);
    public static final Palette NIGHT = new Palette("night", "暮夜紫",
            0xFF1B1B2E, 0xFF14141F,
            0xFF2A2342, 0xFF1F2138, 0xFF17182A,
            0xFF222236, 0xF0, 0xFFC0A6F5, 0xFF2E2942,
            0xFFF3F1FA, 0xFFA9A6C4, 0xFF7C7996, 0xFF34314E, 0xFF191927, true);

    // 三套「同一设计、只换强调色」：底、卡、字、间隔全部共用，只差 accent / accentSoft / 光晕。
    // 与原型 muse-ui-redesign.html 的 data-accent 一一对应。
    public static final Palette INK_BLUE = new Palette("ink_blue", "冷蓝",
            0xFF0B0D12, 0xFF08090C,
            0xFF1F2540, 0xFF171C2E, 0xFF111420,
            0xFF10141C, 0xF0, 0xFF7FA8FF, 0xFF1B2438,
            0xFFF0F2F5, 0xFF9BA2AE, 0xFF6B7280, 0xFF262A33, 0xFF0A0B0E, true);

    public static final Palette INK_TEAL = new Palette("ink_teal", "深青",
            0xFF0A1113, 0xFF07090A,
            0xFF12292A, 0xFF0F2022, 0xFF0B1718,
            0xFF0F1A1B, 0xF0, 0xFF6FD3B8, 0xFF15342F,
            0xFFF0F2F5, 0xFF9BA2AE, 0xFF6B7280, 0xFF25302F, 0xFF0A0B0E, true);

    public static final Palette INK_CLAY = new Palette("ink_clay", "炭棕",
            0xFF12100C, 0xFF0A0807,
            0xFF2A1C15, 0xFF22160F, 0xFF19100A,
            0xFF1A1410, 0xF0, 0xFFE09173, 0xFF33221B,
            0xFFF0F2F5, 0xFF9BA2AE, 0xFF6B7280, 0xFF2F2823, 0xFF0A0B0E, true);

    public static final Palette[] ALL = {INK_BLUE, INK_TEAL, INK_CLAY,
            PINK, MINT, LILAC, SKY, AMBER, DUSK, NIGHT};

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
