package com.luo.musepet;

/**
 * 看屏准入判断：把所有「这一眼能不能看」的规则收在一处。
 *
 * <p>纯逻辑、不依赖 Android，也不看屏幕、不发网络——调用方负责把系统状态
 * （是否锁屏、键盘是否可见、有没有密码框）读出来传进来，这里只回答能不能。
 * 这样规则改动只改一份，主路线与录屏备用路线不会各自漂移，也能直接单测。
 *
 * <p>隐私过滤只许收紧、不许放松：任何新增规则都应让 {@link #allowed} 更容易返回 false。
 */
public final class SensitivityGate {
    private SensitivityGate() {}

    /** 系统界面：状态栏、设置、安装器、权限弹窗，这些页面的内容不猜也不看。 */
    public static boolean isSystemUi(String pkg) {
        if (pkg == null || pkg.isEmpty()) return true;
        return pkg.startsWith("com.android.systemui")
                || pkg.equals("com.android.settings")
                || pkg.contains("packageinstaller")
                || pkg.contains("permissioncontroller");
    }

    /** 全局静默：暂停、免打扰、锁屏，任一成立就一眼都不看。 */
    public static boolean quiet(boolean paused, boolean muted, boolean locked) {
        return paused || muted || locked;
    }

    /**
     * 这个页面不能看：没有前台包名、在黑名单里、是系统界面、正在打字、页面上有敏感控件。
     * 键盘弹出视为「正在输入」，此时截屏最容易把密码、验证码带出去。
     */
    public static boolean pageBlocked(String pkg, boolean blacklisted, boolean typing, boolean sensitive) {
        if (pkg == null || pkg.isEmpty()) return true;
        return blacklisted || isSystemUi(pkg) || typing || sensitive;
    }

    /** 完整准入：静默与页面两道关都放行，才允许看这一眼。 */
    public static boolean allowed(boolean paused, boolean muted, boolean locked,
                                  String pkg, boolean blacklisted, boolean typing, boolean sensitive) {
        return !quiet(paused, muted, locked)
                && !pageBlocked(pkg, blacklisted, typing, sensitive);
    }

    /**
     * 截图异步落地前的复核：还停在同一页、且此刻依然不被拦，才算这帧可以留下。
     * 截图与回调之间用户可能已经切进支付页，所以要重新问一遍。
     */
    public static boolean stillSame(String expectedPkg, String nowPkg,
                                    boolean paused, boolean muted, boolean locked,
                                    boolean blacklisted, boolean typing, boolean sensitive) {
        if (expectedPkg == null || !expectedPkg.equals(nowPkg)) return false;
        return allowed(paused, muted, locked, nowPkg, blacklisted, typing, sensitive);
    }
}
