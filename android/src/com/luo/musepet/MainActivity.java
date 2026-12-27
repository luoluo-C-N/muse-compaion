package com.luo.musepet;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.text.InputType;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import android.content.ClipData;
import android.content.ClipboardManager;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Muse 小宠物的家：第一屏是角色 + 聊天（参考伙伴小屋的舞台+聊天抽屉布局），
 * 状态与设置收进「小屋 / 设置」页签。陪伴本体是 Muse，手机端只负责传话。
 */
public class MainActivity extends Activity {
    private Prefs prefs;
    private TextView stageLine;
    private TextView statusCapsule;
    private LinearLayout rootView;
    private CompanionState mood;
    private Themes.Palette pal = Themes.PINK;
    private TextView themeValue, voiceValue, capValue, modelValue, noticeValue, blacklistValue;
    private LinearLayout tabBar;
    private View tabMark;
    private View stageRoot;
    private android.widget.ImageView stageBgImage;
    private View stageBgDim;
    private TextView intimacyLine;
    private TextView greetingLine;
    private LinearLayout taskList;
    private EditText taskInput;
    private TextView statsLine;
    private long lastStatsFetchAt = 0;
    private ImageView stagePet;
    private Button noticeToggleBtn;
    private TextView noticeStatusText;
    private LinearLayout noticeAppList;
    private LinearLayout memoryListBox;
    private TextView memoryHint;
    private long memoryClearArmedAt = 0;
    // 玻璃球：全屏聊天记录时跨在抽屉上沿的小视窗，框住她现在的样子
    private FrameLayout glassBall;
    private ImageView glassPet;
    private float gbDownY = 0;
    private long gbLastTapAt = 0;
    private TextView codeView;
    private EditText longtermInput;
    private Button longtermBtn;
    private TextView longtermStatus;
    private final java.util.Map<Integer, Button> sizeChips = new java.util.HashMap<>();
    private LinearLayout blacklistList;
    private TextView sizeValue;
    private LinearLayout historyList;
    private String memoryFilter = "all";
    private EditText memorySearch;
    private String memoryQuery = "";
    private org.json.JSONArray lastMemories;
    private float drawerDragY = 0;
    private org.json.JSONArray lastHistoryArr;
    private TextView segAll, segHers;
    private Runnable stageRestore;
    private EditText blackEdit;
    private final java.util.Map<String, TextView> statusChips = new java.util.HashMap<>();
    private final java.util.Map<String, Button> modeChips = new java.util.HashMap<>();
    private final java.util.Map<String, TextView> modeMarks = new java.util.HashMap<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean pairing = false;

    // 页签与聊天
    private String currentTab = "home";
    private final java.util.Map<String, View> pages = new java.util.HashMap<>();
    private final java.util.Map<String, TextView> tabViews = new java.util.HashMap<>();
    private final java.util.Map<String, View> tabIcons = new java.util.HashMap<>();
    private final java.util.Map<String, IconView> tabIconViews = new java.util.HashMap<>();
    private ScrollView chatScroll;
    private LinearLayout chatList;
    private EditText chatInput;
    private Button chatSend;
    private TextView guideBar;
    private boolean chatFirstRender = true;
    private LinearLayout chatDrawer;
    private int drawerState = 0;
    private IconView chatMicIcon;
    private FrameLayout chatMicCircle;
    private String lastChatKey = "";
    private EditText chatSearch;
    private String chatQuery = "";

    private static class Msg {
        String type; // muse / user
        String text;
        long at;
        boolean pending;
        boolean failed;
        String confirm; // 快捷指令确认语（本地气泡）
        Msg(String type, String text, long at) { this.type = type; this.text = text; this.at = at; }
    }
    private final List<Msg> serverMsgs = new ArrayList<>();
    private final List<Msg> localExtras = new ArrayList<>();

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    /** 换她的姿势时同时更新舞台与小视窗，避免两处各写一遍。 */
    private void setPetSprite(int res) {
        if (stagePet != null) stagePet.setImageResource(res);
        if (glassPet != null) glassPet.setImageResource(res);
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private GradientDrawable sticker(int color, int radiusDp, int strokeColor) {
        return rounded(color, radiusDp); // 全站去描边，贴纸感靠圆角与配色
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        // 用 medium 字重代替系统的假粗体（DEFAULT_BOLD 在小字号下会糊）
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    /** 统一成薰衣草紫的 Switch（系统默认是灰蓝色，和整体配色不搭）。 */
    private Switch museSwitch() {
        Switch sw = new Switch(this);
        try {
            int[][] states = {{android.R.attr.state_checked}, {}};
            sw.setThumbTintList(new android.content.res.ColorStateList(states,
                    new int[]{0xFFFFFFFF, pal.inkFaint}));
            sw.setTrackTintList(new android.content.res.ColorStateList(states,
                    new int[]{pal.accent, pal.rule}));
        } catch (Exception ignored) {}
        return sw;
    }

    /** 液态玻璃的「按下形变」：按下缩到 0.96，松开/取消回弹 1（不吞掉点击）。 */
    private void pressDeform(View v) {
        v.setOnTouchListener((view, e) -> {
            int a = e.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(Glass.PRESS_SCALE).scaleY(Glass.PRESS_SCALE)
                        .setDuration(Glass.PRESS_MS).start();
            } else if (a == android.view.MotionEvent.ACTION_UP
                    || a == android.view.MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(Glass.PRESS_MS).start();
            }
            return false;
        });
    }

    private Button button(String s, int bg, int fg) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(13);
        b.setTextColor(fg);
        b.setAllCaps(false);
        b.setLetterSpacing(0f);
        b.setStateListAnimator(null);   // 去掉系统默认的按下抬高阴影
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x22000000),
                sticker(bg, Dimens.BTN_RX, pal.rule), null));
        b.setPadding(dp(Dimens.BTN_PAD_H), dp(Dimens.BTN_PAD_V),
                dp(Dimens.BTN_PAD_H), dp(Dimens.BTN_PAD_V));
        b.setMinHeight(dp(Dimens.BTN_MIN_H));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(Dimens.BTN_GAP_TOP);
        b.setLayoutParams(lp);
        pressDeform(b);
        return b;
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        // 液态玻璃：半透明反光填充 + 1px 内发光 + 色散边；外发光靠染色的 elevation 阴影
        l.setBackground(Glass.card(pal.card, pal.dark, dp(Glass.CARD_RX), dp(1)));
        l.setElevation(dp(pal.dark ? 4 : 3));
        try { l.setOutlineSpotShadowColor(Glass.glow(pal.accent)); } catch (Exception ignored) {}
        l.setPadding(dp(Dimens.CARD_PAD_H), dp(Dimens.CARD_PAD_V),
                dp(Dimens.CARD_PAD_H), dp(Dimens.CARD_PAD_V));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(Dimens.CARD_GAP);
        l.setLayoutParams(lp);
        return l;
    }

    private TextView sectionTitle(String s) {
        return text(s, Dimens.SECTION_SP, pal.textMuted, true);
    }

    /** 卡外分组小标题（参考实现：15sp 灰色，放在卡片上方）。 */
    private TextView groupLabel(String s) {
        TextView t = text(s, Dimens.GROUP_SP, pal.textMuted, true);
        mood = CompanionState.parse(prefs.companionState(), System.currentTimeMillis());
        t.setPadding(dp(4), dp(Dimens.GROUP_GAP_TOP), 0, 0);
        return t;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        // 一次性把老的默认「奶油粉 / 暮夜紫」迁到新暗色主题（用户自己选过的别动）
        if (!prefs.nightMigrated()) {
            if ("pink".equals(prefs.themeKey()) || "night".equals(prefs.themeKey())) {
                prefs.setThemeKey("ink_blue");
            }
            prefs.setNightMigrated(true);
        }
        pal = Themes.byKey(prefs.themeKey());
        mood = CompanionState.parse(prefs.companionState(), System.currentTimeMillis());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        rootView = root;
        applyTheme();

        FrameLayout content = new FrameLayout(this);
        // 宽屏（平板/折叠屏展开）时把内容限制在 640dp 内并居中，避免一行拉太长
        boolean wide = getResources().getConfiguration().screenWidthDp >= 600;
        int contentW = wide
                ? Math.min(getResources().getDisplayMetrics().widthPixels, dp(640))
                : LinearLayout.LayoutParams.MATCH_PARENT;
        LinearLayout.LayoutParams contentLp = new LinearLayout.LayoutParams(contentW, 0, 1f);
        if (wide) contentLp.gravity = Gravity.CENTER_HORIZONTAL;
        content.setLayoutParams(contentLp);
        View homePage = buildChatPage();
        View memoryPage = buildMemoryPage();
        View tasksPage = buildTasksPage();
        View herPage = buildHerPage();
        View porchPage = buildPorchPage();
        pages.put("home", homePage);
        pages.put("memory", memoryPage);
        pages.put("tasks", tasksPage);
        pages.put("her", herPage);
        pages.put("porch", porchPage);
        content.addView(homePage);
        content.addView(memoryPage);
        content.addView(tasksPage);
        content.addView(herPage);
        content.addView(porchPage);
        root.addView(content);
        View tabBar = buildTabBar();
        if (wide) {
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    Math.min(getResources().getDisplayMetrics().widthPixels, dp(640)),
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            tlp.gravity = Gravity.CENTER_HORIZONTAL;
            tabBar.setLayoutParams(tlp);
        }
        root.addView(tabBar);

        FrameLayout container = new FrameLayout(this);
        container.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(container);
        if (savedInstanceState == null) showSplash(container);
        switchTab("home");
        refreshStatus();
        pollChat();
        if (getIntent() != null && Intent.ACTION_ASSIST.equals(getIntent().getAction())) {
            handler.postDelayed(this::focusChat, 350);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && Intent.ACTION_ASSIST.equals(intent.getAction())) {
            switchTab("home");
            handler.postDelayed(this::focusChat, 300);
        }
    }

    /** 开屏：她放大出现 + 名字淡入，约 1.1 秒后淡出；只在首次创建时放。 */
    private void showSplash(FrameLayout container) {
        LinearLayout splash = new LinearLayout(this);
        splash.setOrientation(LinearLayout.VERTICAL);
        splash.setGravity(Gravity.CENTER);
        splash.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, pageColors()));

        ImageView pet = new ImageView(this);
        pet.setImageResource(R.drawable.pet_idle);
        pet.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(150), dp(190));
        plp.gravity = Gravity.CENTER_HORIZONTAL;
        pet.setLayoutParams(plp);
        pet.setAlpha(0f);
        pet.setScaleX(0.6f);
        pet.setScaleY(0.6f);
        splash.addView(pet);

        TextView title = text("Muse", 30, pal.textStrong, true);
        title.setGravity(Gravity.CENTER);
        title.setAlpha(0f);
        splash.addView(title);

        TextView sub = text("邪王真眼，陪你一起看", 14, pal.textMuted, false);
        sub.setGravity(Gravity.CENTER);
        sub.setAlpha(0f);
        splash.addView(sub);

        container.addView(splash, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        pet.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();
        title.animate().alpha(1f).setStartDelay(200).setDuration(280).start();
        sub.animate().alpha(1f).setStartDelay(320).setDuration(280).start();
        handler.postDelayed(() -> splash.animate().alpha(0f).setDuration(300)
                .withEndAction(() -> {
                    try { container.removeView(splash); } catch (Exception ignored) {}
                }).start(), 1150);
    }

    // ---------- 页签 ----------

    private View buildTabBar() {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(pal.card);
        // 顶边一条极淡分隔线（和参考实现一样，页签栏与页面同底）
        View divider = new View(this);
        divider.setBackgroundColor(pal.rule);
        FrameLayout.LayoutParams dvLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(1));
        dvLp.gravity = Gravity.TOP;
        wrap.addView(divider, dvLp);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(0x00000000); // 透明，露出下面滑动的选中胶囊
        bar.setPadding(dp(Dimens.TAB_BAR_PAD_H), dp(Dimens.TAB_BAR_PAD_TOP),
                dp(Dimens.TAB_BAR_PAD_H), dp(Dimens.TAB_BAR_PAD_BOTTOM));
        tabBar = bar;
        // 选中态：图标后面那颗滑动的横向胶囊，切换时滑过去
        tabMark = new View(this);
        GradientDrawable markBg = new GradientDrawable();
        markBg.setCornerRadius(dp(Dimens.TAB_MARK_H / 2));
        markBg.setColor(pal.accentSoft);
        tabMark.setBackground(markBg);
        FrameLayout.LayoutParams mkLp = new FrameLayout.LayoutParams(
                dp(Dimens.TAB_MARK_W), dp(Dimens.TAB_MARK_H));
        wrap.addView(tabMark, mkLp);
        String[][] tabs = {{"home", "小屋"}, {"memory", "记忆"},
                {"tasks", "交代"}, {"porch", "门廊"}, {"her", "她"}};
        int[] tabKinds = {IconView.HOME, IconView.BOOK, IconView.BELL, IconView.HEART, IconView.PERSON};
        for (int i = 0; i < tabs.length; i++) {
            String[] t = tabs[i];
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(6), dp(4), dp(6), dp(6));
            IconView icon = new IconView(this, tabKinds[i], pal.inkFaint);
            FrameLayout iconWrap = new FrameLayout(this);
            FrameLayout.LayoutParams iwp = new FrameLayout.LayoutParams(
                    dp(Dimens.TAB_ICON), dp(Dimens.TAB_ICON));
            iwp.gravity = Gravity.CENTER;
            iconWrap.addView(icon, iwp);
            iconWrap.setLayoutParams(new LinearLayout.LayoutParams(
                    dp(Dimens.TAB_ICON_W), dp(Dimens.TAB_ICON_H)));
            tab.addView(iconWrap);
            tabIconViews.put(t[0], icon);
            TextView label = text(t[1], Dimens.TAB_LABEL_SP, pal.inkMuted, true);
            label.setGravity(Gravity.CENTER);
            label.setIncludeFontPadding(false);
            tab.addView(label);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            tab.setLayoutParams(lp);
            tab.setTag(t[0]);
            tab.setContentDescription(t[1] + "页签");
            tab.setOnClickListener(v -> switchTab(t[0]));
            tabViews.put(t[0], label);
            tabIcons.put(t[0], iconWrap);
            bar.addView(tab);
        }
        wrap.addView(bar, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        wrap.post(() -> moveTabMark(currentTab, false));
        wrap.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
            if (r - l != orr - ol) v.post(() -> moveTabMark(currentTab, false));
        });
        return wrap;
    }

    /** 把选中态的滑动胶囊挪到某个页签的图标后面。 */
    private void moveTabMark(String name, boolean animate) {
        if (tabMark == null || tabBar == null) return;
        View target = null;
        for (int i = 0; i < tabBar.getChildCount(); i++) {
            View child = tabBar.getChildAt(i);
            if (child.getTag() != null && name.equals(child.getTag())) { target = child; break; }
        }
        if (target == null || target.getWidth() == 0) return;
        float tx = target.getLeft() + (target.getWidth() - dp(Dimens.TAB_MARK_W)) / 2f;
        float ty = target.getTop() + dp(Dimens.TAB_MARK_TOP);
        tabMark.animate().cancel();
        if (animate) {
            tabMark.animate().translationX(tx).translationY(ty).setDuration(220).start();
        } else {
            tabMark.setTranslationX(tx);
            tabMark.setTranslationY(ty);
        }
    }

    private void switchTab(String name) {
        currentTab = name;
        for (java.util.Map.Entry<String, View> e : pages.entrySet()) {
            boolean show = e.getKey().equals(name);
            e.getValue().setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) {
                e.getValue().setAlpha(0f);
                e.getValue().setTranslationY(dp(6));
                e.getValue().animate().alpha(1f).translationY(0).setDuration(180).start();
            }
        }
        moveTabMark(name, true);
        for (java.util.Map.Entry<String, TextView> e : tabViews.entrySet()) {
            e.getValue().setTextColor(e.getKey().equals(name) ? pal.ink : pal.inkFaint);
        }
        for (java.util.Map.Entry<String, IconView> e : tabIconViews.entrySet()) {
            e.getValue().setColor(e.getKey().equals(name) ? pal.accent : pal.inkFaint);
        }
        if ("home".equals(name)) {
            pollChat();
            scrollChatToBottom();
        } else if ("memory".equals(name)) {
            loadHistory();
            refreshMemories();
        } else if ("tasks".equals(name)) {
            renderTasks();
        } else if ("porch".equals(name)) {
            renderPostcards();
        } else if ("her".equals(name)) {
            refreshStatus();
            refreshIntimacy();
            refreshHerValues();
        }
    }

    // ---------- 聊天页（第一屏） ----------

    /** 小屋整页化：舞台占满页签以上，聊天记录是抽屉（舞台/半屏/全屏，记住上次）。 */
    private View buildChatPage() {
        FrameLayout page = new FrameLayout(this);
        page.addView(buildStage(), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        // 记录抽屉
        chatDrawer = new LinearLayout(this);
        chatDrawer.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable drawerBg = new GradientDrawable();
        drawerBg.setColor(pal.cardGlass(pal.pageBottom));   // 抽屉要透出舞台背景，只有这种浮层用玻璃色
        drawerBg.setCornerRadii(new float[]{
                dp(Dimens.CHAT_DRAWER_RX), dp(Dimens.CHAT_DRAWER_RX),
                dp(Dimens.CHAT_DRAWER_RX), dp(Dimens.CHAT_DRAWER_RX), 0, 0, 0, 0});
        chatDrawer.setBackground(drawerBg);
        chatDrawer.setElevation(dp(8));
        chatDrawer.setPadding(dp(Dimens.CHAT_DRAWER_PAD_H), dp(Dimens.CHAT_DRAWER_PAD_TOP),
                dp(Dimens.CHAT_DRAWER_PAD_H), dp(Dimens.CHAT_DRAWER_PAD_BOTTOM));
        View handle = new View(this);
        handle.setBackground(rounded(pal.accentSoft, Dimens.CHAT_HANDLE_RX));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                dp(Dimens.CHAT_HANDLE_W), dp(Dimens.CHAT_HANDLE_H));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        handle.setLayoutParams(hlp);
        handle.setOnTouchListener(this::onDrawerHandleTouch);
        chatDrawer.addView(handle);
        LinearLayout drawerHead = new LinearLayout(this);
        drawerHead.setOrientation(LinearLayout.HORIZONTAL);
        drawerHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView drawerTitle = text("聊天记录", Dimens.CHAT_TITLE_SP, pal.ink, true);
        drawerHead.addView(drawerTitle, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView drawerToggle = text("展开", Dimens.CHAT_ACTION_SP, pal.accent, true);
        drawerToggle.setPadding(dp(Dimens.CHAT_ACTION_PAD_L), dp(Dimens.CHAT_ACTION_PAD_V),
                dp(Dimens.CHAT_ACTION_PAD_R), dp(Dimens.CHAT_ACTION_PAD_V));
        drawerToggle.setOnClickListener(v -> setDrawerState(drawerState == 1 ? 2 : 1, true));
        drawerHead.addView(drawerToggle);
        TextView drawerClose = text("收起", Dimens.CHAT_ACTION_SP, pal.textMuted, true);
        drawerClose.setPadding(dp(Dimens.CHAT_ACTION_PAD_L), dp(Dimens.CHAT_ACTION_PAD_V),
                dp(Dimens.CHAT_ACTION_PAD_R), dp(Dimens.CHAT_ACTION_PAD_V));
        drawerClose.setOnClickListener(v -> setDrawerState(0, true));
        drawerHead.addView(drawerClose);
        chatDrawer.addView(drawerHead);
        chatSearch = new EditText(this);
        chatSearch.setHint("搜聊天记录…");
        chatSearch.setTextSize(Dimens.CHAT_SEARCH_SP);
        chatSearch.setHintTextColor(pal.inkFaint);
        chatSearch.setTextColor(pal.ink);
        chatSearch.setSingleLine(true);
        chatSearch.setBackground(sticker(pal.card, Dimens.CHAT_SEARCH_RX, pal.rule));
        chatSearch.setPadding(dp(Dimens.CHAT_SEARCH_PAD_H), dp(Dimens.CHAT_SEARCH_PAD_V),
                dp(Dimens.CHAT_SEARCH_PAD_H), dp(Dimens.CHAT_SEARCH_PAD_V));
        chatSearch.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            public void onTextChanged(CharSequence c, int a, int b, int d) {
                chatQuery = c.toString().trim();
                lastChatKey = "";
                renderChat(false);
            }
            public void afterTextChanged(android.text.Editable e) {}
        });
        chatDrawer.addView(chatSearch);
        chatScroll = new ScrollView(this);
        chatScroll.setFillViewport(true);
        chatList = new LinearLayout(this);
        chatList.setOrientation(LinearLayout.VERTICAL);
        chatList.setPadding(dp(2), dp(4), dp(2), dp(8));
        chatScroll.addView(chatList);
        chatDrawer.addView(chatScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(1));
        dlp.gravity = Gravity.BOTTOM;
        dlp.bottomMargin = dp(Dimens.CHAT_BOTTOM_RESERVE);
        chatDrawer.setLayoutParams(dlp);
        chatDrawer.setVisibility(View.GONE);
        page.addView(chatDrawer);

        // 底部：引导条 + 问候语（去气泡框）+ 通栏胶囊输入
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(dp(Dimens.CHAT_BOTTOM_PAD_H), dp(Dimens.CHAT_BOTTOM_PAD_TOP),
                dp(Dimens.CHAT_BOTTOM_PAD_H), dp(Dimens.CHAT_BOTTOM_PAD_BOTTOM));
        guideBar = text("", Dimens.CHAT_GUIDE_SP, pal.ink, false);
        guideBar.setGravity(Gravity.CENTER);
        guideBar.setBackground(rounded(pal.accentSoft, Dimens.CHAT_GUIDE_RX));
        guideBar.setPadding(dp(Dimens.CHAT_GUIDE_PAD_H), dp(Dimens.CHAT_GUIDE_PAD_V),
                dp(Dimens.CHAT_GUIDE_PAD_H), dp(Dimens.CHAT_GUIDE_PAD_V));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        glp.bottomMargin = dp(Dimens.CHAT_GUIDE_GAP);
        guideBar.setLayoutParams(glp);
        guideBar.setVisibility(View.GONE);
        guideBar.setOnClickListener(v -> switchTab("her"));
        bottom.addView(guideBar);

        greetingLine = text(greetingText(), Dimens.CHAT_GREETING_SP, pal.ink, false);
        greetingLine.setPadding(dp(4), 0, dp(4), dp(8));
        bottom.addView(greetingLine);

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setBackground(rounded(Color.WHITE, Dimens.CHAT_INPUT_RX));
        inputRow.setElevation(dp(3));
        inputRow.setPadding(dp(Dimens.CHAT_INPUT_PAD_L), dp(Dimens.CHAT_INPUT_PAD_V),
                dp(Dimens.CHAT_INPUT_PAD_V), dp(Dimens.CHAT_INPUT_PAD_V));
        chatInput = new EditText(this);
        chatInput.setHint("和 Muse 说点什么");
        chatInput.setHintTextColor(pal.inkFaint);
        chatInput.setTextSize(Dimens.CHAT_INPUT_SP);
        chatInput.setTextColor(pal.ink);
        chatInput.setSingleLine(true);
        chatInput.setImeOptions(EditorInfo.IME_ACTION_SEND);
        chatInput.setBackground(null);
        chatInput.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        chatInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) { sendChat(); return true; }
            return false;
        });
        chatInput.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            public void onTextChanged(CharSequence c, int a, int b, int d) {
                boolean has = c.toString().trim().length() > 0;
                if (chatMicIcon != null) {
                    chatMicIcon.setKind(has ? IconView.SEND : IconView.MIC);
                    chatMicIcon.setColor(has ? Color.WHITE : pal.textStrong);
                }
                if (chatMicCircle != null) {
                    GradientDrawable mb = new GradientDrawable();
                    mb.setShape(GradientDrawable.OVAL);
                    mb.setColor(has ? pal.accent : pal.rule);
                    chatMicCircle.setBackground(mb);
                }
            }
            public void afterTextChanged(android.text.Editable e) {}
        });
        inputRow.addView(chatInput);
        chatMicCircle = new FrameLayout(this);
        chatMicCircle.setContentDescription("语音输入或发送");
        GradientDrawable mb = new GradientDrawable();
        mb.setShape(GradientDrawable.OVAL);
        mb.setColor(pal.rule);
        chatMicCircle.setBackground(mb);
        chatMicIcon = new IconView(this, IconView.MIC, pal.textStrong);
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(
                dp(Dimens.CHAT_MIC_ICON), dp(Dimens.CHAT_MIC_ICON));
        mlp.gravity = Gravity.CENTER;
        chatMicCircle.addView(chatMicIcon, mlp);
        chatMicCircle.setClickable(true);
        chatMicCircle.setLayoutParams(new LinearLayout.LayoutParams(
                dp(Dimens.CHAT_MIC_SIZE), dp(Dimens.CHAT_MIC_SIZE)));
        chatMicCircle.setOnClickListener(v -> {
            if (chatInput.getText().toString().trim().length() > 0) sendChat();
            else startVoiceInput();
        });
        inputRow.addView(chatMicCircle);
        inputRow.setMinimumHeight(dp(Dimens.CHAT_INPUT_MIN_H));
        bottom.addView(inputRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM;
        page.addView(bottom, blp);

        // 玻璃球：全屏记录时跨在抽屉上沿，读记录也能看见她；双击回舞台，下滑回半屏
        glassBall = new FrameLayout(this);
        GradientDrawable ballBg = new GradientDrawable();
        ballBg.setShape(GradientDrawable.OVAL);
        ballBg.setColor(pal.cardGlass(pal.pageTop));        // 玻璃球浮在聊天记录上，保留一点透感
        ballBg.setStroke(dp(Dimens.GLASS_BALL_STROKE), pal.rule);
        glassBall.setBackground(ballBg);
        glassBall.setElevation(dp(10));
        glassBall.setClickable(true);
        glassBall.setContentDescription("玻璃球：双击回到舞台，下滑回到半屏记录");
        glassPet = new ImageView(this);
        glassPet.setScaleType(ImageView.ScaleType.FIT_CENTER);
        glassPet.setImageResource(R.drawable.pet_idle);
        FrameLayout.LayoutParams gpet = new FrameLayout.LayoutParams(
                dp(Dimens.GLASS_BALL_PET), dp(Dimens.GLASS_BALL_PET));
        gpet.gravity = Gravity.CENTER;
        glassBall.addView(glassPet, gpet);
        FrameLayout.LayoutParams gball = new FrameLayout.LayoutParams(
                dp(Dimens.GLASS_BALL_SIZE), dp(Dimens.GLASS_BALL_SIZE));
        gball.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        glassBall.setLayoutParams(gball);
        glassBall.setVisibility(View.GONE);
        glassBall.setOnTouchListener(this::onGlassBallTouch);
        page.addView(glassBall);

        drawerState = prefs.drawerState();
        page.post(() -> setDrawerState(drawerState, false));
        return page;
    }

    /** 玻璃球手势：下滑回半屏记录，双击回舞台（参考原项目的玻璃球心智）。 */
    private boolean onGlassBallTouch(View v, MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                gbDownY = ev.getRawY();
                v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).start();
                return true;
            case MotionEvent.ACTION_CANCEL:
                v.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                return true;
            case MotionEvent.ACTION_UP: {
                v.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                long at = ev.getEventTime();
                if (ev.getRawY() - gbDownY > dp(36)) {   // 下滑：回半屏记录
                    gbLastTapAt = 0;
                    setDrawerState(1, true);
                    return true;
                }
                if (at - gbLastTapAt < 320) {            // 双击：回舞台
                    gbLastTapAt = 0;
                    setDrawerState(0, true);
                } else {
                    gbLastTapAt = at;
                }
                return true;
            }
        }
        return false;
    }

    /** 抽屉把手：上拖展开一档、下拖收起一档（0 舞台 / 1 半屏 / 2 全屏）。 */
    private boolean onDrawerHandleTouch(View v, MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                drawerDragY = ev.getRawY();
                return true;
            case MotionEvent.ACTION_UP: {
                float dy = ev.getRawY() - drawerDragY;
                if (dy < -dp(24)) setDrawerState(Math.min(2, drawerState + 1), true);
                else if (dy > dp(24)) setDrawerState(Math.max(0, drawerState - 1), true);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                return true;
        }
        return false;
    }

    private void setDrawerState(int state, boolean animate) {
        drawerState = state;
        prefs.setDrawerState(state);
        if (chatDrawer == null) return;
        int sh = getResources().getDisplayMetrics().heightPixels;
        int target = state == 0 ? 0 : state == 1 ? (int) (sh * 0.42) : (int) (sh * 0.78);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) chatDrawer.getLayoutParams();
        if (target == 0) {
            if (glassBall != null) { glassBall.animate().cancel(); glassBall.setVisibility(View.GONE); }
            chatDrawer.setVisibility(View.GONE);
            lp.height = dp(1);
            chatDrawer.setLayoutParams(lp);
            return;
        }
        chatDrawer.setVisibility(View.VISIBLE);
        // 玻璃球只在全屏记录时出现，跨在抽屉上沿（一半露在外面）
        if (glassBall != null) {
            if (state == 2) {
                int drawerTop = sh - dp(Dimens.CHAT_BOTTOM_RESERVE) - target;
                FrameLayout.LayoutParams bplp = (FrameLayout.LayoutParams) glassBall.getLayoutParams();
                bplp.topMargin = Math.max(dp(Dimens.GLASS_BALL_MIN_TOP),
                        drawerTop - dp(Dimens.GLASS_BALL_LIFT));
                glassBall.setLayoutParams(bplp);
                if (glassBall.getVisibility() != View.VISIBLE) {
                    glassBall.setVisibility(View.VISIBLE);
                    glassBall.setAlpha(0f);
                    glassBall.setScaleX(0.6f);
                    glassBall.setScaleY(0.6f);
                    glassBall.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start();
                }
            } else {
                glassBall.animate().cancel();
                glassBall.setVisibility(View.GONE);
            }
        }
        int from = lp.height > dp(2) ? lp.height : dp(1);
        if (!animate) {
            lp.height = target;
            chatDrawer.setLayoutParams(lp);
            scrollChatToBottom();
            return;
        }
        android.animation.ValueAnimator anim = android.animation.ValueAnimator.ofInt(from, target);
        anim.setDuration(240);
        anim.setInterpolator(new android.view.animation.DecelerateInterpolator());
        anim.addUpdateListener(a -> {
            lp.height = (Integer) a.getAnimatedValue();
            chatDrawer.setLayoutParams(lp);
        });
        anim.start();
        scrollChatToBottom();
    }

    /** 整页舞台：角色放大、顶部拟人状态胶囊、记录入口；问候语在输入框上方无框。 */
    private View buildStage() {
        FrameLayout stage = new FrameLayout(this);
        stageRoot = stage;
        stageBgImage = new android.widget.ImageView(this);
        stageBgImage.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        stage.addView(stageBgImage, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        stageBgDim = new View(this);
        stage.addView(stageBgDim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        applyTheme();

        // 背景装饰层：星点 + 花瓣（Canvas 画，按屏幕比例定位）
        StageBackdrop deco = new StageBackdrop(this);
        stage.addView(deco, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        statusCapsule = text("Muse · 在陪你", 13, pal.ink, true);
        statusCapsule.setGravity(Gravity.CENTER);
        statusCapsule.setBackground(rounded(pal.card, 16));
        statusCapsule.setPadding(dp(16), dp(6), dp(16), dp(7));
        FrameLayout.LayoutParams sclp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        sclp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        sclp.topMargin = dp(14);
        statusCapsule.setLayoutParams(sclp);
        stage.addView(statusCapsule);

        TextView recordBtn = text("记录", 13, pal.ink, true);
        recordBtn.setGravity(Gravity.CENTER);
        recordBtn.setBackground(rounded(pal.card, 16));
        recordBtn.setPadding(dp(14), dp(6), dp(14), dp(7));
        FrameLayout.LayoutParams rblp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        rblp.gravity = Gravity.TOP | Gravity.END;
        rblp.topMargin = dp(14);
        rblp.rightMargin = dp(16);
        recordBtn.setLayoutParams(rblp);
        recordBtn.setOnClickListener(v -> setDrawerState(drawerState == 0 ? 1 : 0, true));
        stage.addView(recordBtn);

        TextView feedBtn = text("🍬 喂她", 13, pal.ink, true);
        feedBtn.setGravity(Gravity.CENTER);
        feedBtn.setBackground(rounded(pal.card, 16));
        feedBtn.setPadding(dp(14), dp(6), dp(14), dp(7));
        FrameLayout.LayoutParams fblp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        fblp.gravity = Gravity.TOP | Gravity.START;
        fblp.topMargin = dp(14);
        fblp.leftMargin = dp(16);
        feedBtn.setLayoutParams(fblp);
        feedBtn.setOnClickListener(v -> {
            flySnack(feedBtn);
            stageReact(R.drawable.pet_happy, "啊呜，小点心收下啦，邪王真眼补充能量！");
            bumpIntimacy();
            touchCompanion("snack");
        });
        stage.addView(feedBtn);

        View ground = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0x66FFFFFF);
        ground.setBackground(g);
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(dp(190), dp(28));
        glp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        glp.bottomMargin = dp(150);
        stage.addView(ground, glp);

        stagePet = new ImageView(this);
        stagePet.setContentDescription("Muse，点一下或长按摸摸她");
        setPetSprite(R.drawable.pet_idle);
        stagePet.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int sw = getResources().getDisplayMetrics().widthPixels;
        int petW = (int) (sw * 0.62);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(petW, (int) (petW * 1.5));
        plp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        plp.bottomMargin = dp(158);
        // 舞台互动（纯本地）：点脸/点身体不同反应、三连戳惊讶、双击开记录、长按摸头
        stagePet.setOnTouchListener(new View.OnTouchListener() {
            private long downAt; private int tapCount; private long lastTapAt;
            private Runnable longTask; private boolean longFired;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    downAt = System.currentTimeMillis(); longFired = false;
                    longTask = () -> { longFired = true; stagePat(); };
                    handler.postDelayed(longTask, 550);
                    return true;
                }
                if (e.getAction() == MotionEvent.ACTION_UP) {
                    if (longTask != null) handler.removeCallbacks(longTask);
                    if (longFired) return true;
                    long now = System.currentTimeMillis();
                    tapCount = now - lastTapAt < 600 ? tapCount + 1 : 1;
                    lastTapAt = now;
                    if (tapCount >= 3) {
                        tapCount = 0;
                        stageReact(R.drawable.pet_surprise, "哇哇哇，邪王真眼被戳醒啦！");
                    } else if (tapCount == 2) {
                        handler.postDelayed(() -> {
                            if (tapCount == 2) { tapCount = 0; focusChat(); }
                        }, 320);
                    } else {
                        boolean face = e.getY() < v.getHeight() * 0.38f;
                        handler.postDelayed(() -> {
                            if (tapCount == 1) {
                                tapCount = 0;
                                if (face) stageReact(R.drawable.pet_happy, "脸被戳啦…邪王真眼痒痒的");
                                else stageReact(R.drawable.pet_think, "嗯？主人想说什么？我在听");
                            }
                        }, 320);
                    }
                    return true;
                }
                if (e.getAction() == MotionEvent.ACTION_CANCEL && longTask != null) {
                    handler.removeCallbacks(longTask);
                }
                return true;
            }
        });
        stage.addView(stagePet, plp);
        android.animation.ObjectAnimator breath = android.animation.ObjectAnimator
                .ofFloat(stagePet, "translationY", 0f, -dp(3));
        breath.setDuration(3000);
        breath.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        breath.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        breath.start();

        // 舞台台词：无气泡框，直接文字浮在舞台上（问候语下方由 refreshStatus 更新）
        stageLine = text("邪王真眼盯着你呢", 15, pal.inkMuted, false);
        stageLine.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams sllp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        sllp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        sllp.topMargin = dp(56);
        sllp.leftMargin = dp(24); sllp.rightMargin = dp(24);
        stageLine.setLayoutParams(sllp);
        stage.addView(stageLine);
        return stage;
    }

    private String greetingText() {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        if (h < 6) return "夜深啦，主人，我陪你一会儿就睡 🌙";
        if (h < 9) return "早呀，主人，今天也要好好吃早饭 🌸";
        if (h < 12) return "上午好，邪王真眼陪你学习 💜";
        if (h < 14) return "中午啦，记得吃饭休息一下 🍙";
        if (h < 18) return "下午好，我在旁边陪着你 🌸";
        if (h < 22) return "晚上好，今天辛苦啦 💜";
        return "快睡觉啦，我小声陪你 🌙";
    }

    private void focusChat() {
        if (!"home".equals(currentTab)) switchTab("home");
        if (drawerState == 0) setDrawerState(1, true);
        scrollChatToBottom();
        if (chatInput != null) {
            chatInput.requestFocus();
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(chatInput, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void scrollChatToBottom() {
        if (chatScroll == null) return;
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    private boolean chatAtBottom() {
        if (chatScroll == null || chatList == null) return true;
        int diff = chatList.getHeight() - (chatScroll.getScrollY() + chatScroll.getHeight());
        return diff < dp(90);
    }

    private void pollChat() {
        String token = prefs.token();
        if (token.isEmpty()) {
            handler.post(() -> renderChat(false));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject res = Api.getJson("/history?limit=50", token);
                org.json.JSONArray arr = res.optJSONArray("history");
                List<Msg> msgs = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject h = arr.optJSONObject(i);
                        if (h == null) continue;
                        String type = h.optString("type");
                        if ("system".equals(type)) continue;
                        msgs.add(new Msg("user".equals(type) ? "user" : "muse",
                                h.optString("text"), h.optLong("at")));
                    }
                }
                handler.post(() -> {
                    // 服务端已有的用户消息，移除对应的本地乐观气泡
                    for (Msg m : msgs) {
                        if (!"user".equals(m.type)) continue;
                        for (int i = 0; i < localExtras.size(); i++) {
                            Msg ex = localExtras.get(i);
                            if ("user".equals(ex.type) && ex.text.equals(m.text)
                                    && Math.abs(ex.at - m.at) < 5 * 60_000) {
                                localExtras.remove(i);
                                break;
                            }
                        }
                    }
                    serverMsgs.clear();
                    serverMsgs.addAll(msgs);
                    renderChat(false);
                });
            } catch (Exception ignored) {
                // 联系不上时保留现有聊天，不打扰
            }
        }).start();
    }

    private void renderChat(boolean forceBottom) {
        if (chatList == null) return;
        List<Msg> all = new ArrayList<>(serverMsgs);
        all.addAll(localExtras);
        all.sort((a, b) -> Long.compare(a.at, b.at));
        StringBuilder key = new StringBuilder();
        for (Msg m : all) key.append(m.at).append(m.type).append(m.text)
                .append(m.pending).append(m.failed).append(';');
        if (!forceBottom && key.toString().equals(lastChatKey)) return;
        lastChatKey = key.toString();
        boolean stick = forceBottom || chatFirstRender || chatAtBottom();
        int oldScrollY = chatScroll == null ? 0 : chatScroll.getScrollY();

        chatList.removeAllViews();
        if (!chatQuery.isEmpty()) {
            java.util.List<Msg> hit = new ArrayList<>();
            String q = chatQuery.toLowerCase(java.util.Locale.ROOT);
            for (Msg m : all) {
                if (m.text != null && m.text.toLowerCase(java.util.Locale.ROOT).contains(q)) hit.add(m);
            }
            all = hit;
            if (all.isEmpty()) {
                TextView none = text("没找到跟「" + chatQuery + "」有关的聊天。", 13, pal.inkFaint, false);
                none.setGravity(Gravity.CENTER);
                none.setPadding(dp(20), dp(24), dp(20), dp(12));
                chatList.addView(none);
                return;
            }
        }
        if (all.isEmpty()) {
            TextView empty = text(prefs.token().isEmpty()
                    ? "还没配对呢。去「她」页配对，我就能在这里陪你聊天啦 💜"
                    : "还没有聊天记录。在下面跟我说一句，或者回到桌面让我陪你吧 🌸",
                    13, pal.textMuted, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(28), dp(20), dp(12));
            chatList.addView(empty);
        }
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA);
        for (Msg m : all) chatList.addView(chatRow(m, fmt));
        chatFirstRender = false;
        if (chatScroll != null) {
            chatScroll.post(() -> {
                if (stick) chatScroll.fullScroll(View.FOCUS_DOWN);
                else chatScroll.scrollTo(0, oldScrollY);
            });
        }
    }

    private View chatRow(Msg m, java.text.SimpleDateFormat fmt) {
        boolean mine = "user".equals(m.type);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(mine ? Gravity.END : Gravity.START);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(Dimens.BUBBLE_ROW_GAP);
        row.setLayoutParams(rlp);

        boolean plain = "plain".equals(prefs.chatStyle());
        if (!mine && !plain) {
            ImageView avatar = new ImageView(this);
            avatar.setImageResource(R.drawable.pet_idle);
            avatar.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    dp(Dimens.BUBBLE_AVATAR_W), dp(Dimens.BUBBLE_AVATAR_H));
            alp.rightMargin = dp(Dimens.BUBBLE_AVATAR_GAP);
            avatar.setLayoutParams(alp);
            row.addView(avatar);
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(mine ? Gravity.END : Gravity.START);
        TextView bubble = text(m.text,
                plain ? Dimens.BUBBLE_PLAIN_TEXT_SP : Dimens.BUBBLE_TEXT_SP,
                mine ? pal.ink : pal.textStrong, false);
        bubble.setMaxWidth(dp(plain ? Dimens.BUBBLE_PLAIN_MAX_W : Dimens.BUBBLE_MAX_W));
        if (plain) {
            // 纯文字：不要气泡底，只留文字，像聊天记录摘录
            bubble.setBackground(null);
            bubble.setPadding(dp(2), dp(2), dp(2), dp(2));
        } else {
            bubble.setBackground(sticker(mine ? pal.accentSoft : pal.card, Dimens.BUBBLE_RX,
                    mine ? pal.rule : pal.accentSoft));
            bubble.setPadding(dp(Dimens.BUBBLE_PAD_H), dp(Dimens.BUBBLE_PAD_V),
                    dp(Dimens.BUBBLE_PAD_H), dp(Dimens.BUBBLE_PAD_V));
        }
        if (m.pending) bubble.setAlpha(0.65f);
        if (m.failed) {
            bubble.setAlpha(0.75f);
            bubble.setOnClickListener(v -> resendExtra(m));
        }
        col.addView(bubble);
        String meta = fmt.format(new java.util.Date(m.at))
                + (m.pending ? " · 发送中…" : m.failed ? " · 没发出去，点我重试" : "");
        TextView time = text(meta, Dimens.BUBBLE_TIME_SP, pal.inkFaint, false);
        time.setPadding(dp(4), dp(2), dp(4), 0);
        col.addView(time);
        row.addView(col);
        return row;
    }

    // ---------- 语音听写（系统 SpeechRecognizer） ----------
    private android.speech.SpeechRecognizer speechRecognizer;
    private boolean speechListening = false;

    private void startVoiceInput() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 1001);
            return;
        }
        if (speechListening && speechRecognizer != null) {
            try { speechRecognizer.stopListening(); } catch (Exception ignored) {}
            speechListening = false;
            return;
        }
        if (speechRecognizer == null) {
            speechRecognizer = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
            speechRecognizer.setRecognitionListener(new android.speech.RecognitionListener() {
                @Override public void onReadyForSpeech(android.os.Bundle b) {}
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float v) {}
                @Override public void onBufferReceived(byte[] b) {}
                @Override public void onEndOfSpeech() { speechListening = false; }
                @Override public void onError(int error) {
                    speechListening = false;
                    Toast.makeText(MainActivity.this, "没听清，再说一次吧", Toast.LENGTH_SHORT).show();
                }
                @Override public void onResults(android.os.Bundle results) {
                    speechListening = false;
                    ArrayList<String> list = results.getStringArrayList(
                            android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                    if (list != null && !list.isEmpty() && chatInput != null) {
                        chatInput.setText(list.get(0));
                        chatInput.setSelection(chatInput.getText().length());
                    }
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
            speechRecognizer.startListening(intent);
            speechListening = true;
            Toast.makeText(this, "听你说…再点一下可以停", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            speechListening = false;
            Toast.makeText(this, "这台手机没有可用的语音识别", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 1001 && grantResults.length > 0
                && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            startVoiceInput();
        } else if (requestCode == 1001) {
            Toast.makeText(this, "没有麦克风权限，听写用不了；打字也一样能聊", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (speechRecognizer != null) {
            try { speechRecognizer.destroy(); } catch (Exception ignored) {}
            speechRecognizer = null;
        }
    }

    private void sendChat() {
        if (chatInput == null) return;
        String t = chatInput.getText().toString().trim();
        if (t.isEmpty()) return;
        if (prefs.token().isEmpty()) {
            Toast.makeText(this, "还没配对，去「她」页配对先", Toast.LENGTH_SHORT).show();
            switchTab("her");
            return;
        }
        chatInput.setText("");
        bumpIntimacy();
        touchCompanion("visit");
        String confirm = handleCommandLocal(t);
        Msg extra = new Msg("user", t, System.currentTimeMillis());
        extra.pending = true;
        extra.confirm = confirm;
        localExtras.add(extra);
        if (drawerState == 0) setDrawerState(1, true);
        renderChat(true);
        postExtra(extra);
    }

    private void resendExtra(Msg extra) {
        extra.failed = false;
        extra.pending = true;
        extra.at = System.currentTimeMillis();
        renderChat(true);
        postExtra(extra);
    }

    private void postExtra(Msg extra) {
        new Thread(() -> {
            boolean ok;
            try {
                JSONObject b = new JSONObject();
                b.put("text", extra.text);
                if (extra.confirm != null) b.put("command", extra.confirm);
                Api.postJsonChecked("/user-reply", b, prefs.token());
                ok = true;
            } catch (Exception e) {
                ok = false;
            }
            boolean sent = ok;
            handler.post(() -> {
                extra.pending = false;
                extra.failed = !sent;
                if (sent && extra.confirm != null) {
                    localExtras.add(new Msg("muse", extra.confirm, System.currentTimeMillis()));
                }
                renderChat(true);
                if (sent) handler.postDelayed(this::pollChat, 600);
                else Toast.makeText(this, "没发出去，检查网络点气泡重试", Toast.LENGTH_SHORT).show();
            });
        }).start();
    }

    /** 快捷指令本地识别（与悬浮气泡一致），返回确认语，未命中 null。 */
    private String handleCommandLocal(String t) {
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
        if (confirm != null) {
            Api.postState(prefs, PetService.isRunning());
            refreshStatus();
        }
        return confirm;
    }

    // ---------- 记忆页 ----------

    private View buildMemoryPage() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(Dimens.PAGE_PAD_H), dp(Dimens.PAGE_PAD_TOP),
                dp(Dimens.PAGE_PAD_H), dp(Dimens.PAGE_PAD_BOTTOM));
        scroll.addView(root);
        root.addView(text("她记得的事", Dimens.PAGE_TITLE_SP, pal.textStrong, true));
        TextView sub = text("只存在这台手机和 Muse 的陪看记录里，不存你的屏幕截图。", Dimens.PAGE_SUB_SP, pal.textMuted, false);
        sub.setPadding(0, dp(4), 0, 0);
        root.addView(sub);
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(rounded(pal.accentSoft, Dimens.SEG_RX));
        seg.setPadding(dp(Dimens.SEG_PAD), dp(Dimens.SEG_PAD), dp(Dimens.SEG_PAD), dp(Dimens.SEG_PAD));
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(Dimens.SEG_H));
        segLp.topMargin = dp(Dimens.CARD_GAP);
        seg.setLayoutParams(segLp);
        segAll = text("全部", 14, pal.ink, true);
        segHers = text("她主动说的", 14, pal.textMuted, true);
        for (TextView t : new TextView[]{segAll, segHers}) {
            t.setGravity(Gravity.CENTER);
            t.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.MATCH_PARENT, 1f));
            seg.addView(t);
        }
        segAll.setBackground(rounded(Color.WHITE, Dimens.SEG_THUMB_RX));
        segAll.setOnClickListener(v -> setMemoryFilter("all"));
        segHers.setOnClickListener(v -> setMemoryFilter("hers"));
        root.addView(seg);
        root.addView(groupLabel("陪看记忆"));
        root.addView(buildMemorySwitchCard());
        root.addView(buildMemoriesCard());
        root.addView(buildMemoryCard());
        return scroll;
    }

    private void setMemoryFilter(String f) {
        memoryFilter = f;
        if (segAll != null) {
            segAll.setBackground("all".equals(f) ? rounded(Color.WHITE, Dimens.SEG_THUMB_RX) : null);
            segAll.setTextColor("all".equals(f) ? pal.ink : pal.textMuted);
            segHers.setBackground("hers".equals(f) ? rounded(Color.WHITE, Dimens.SEG_THUMB_RX) : null);
            segHers.setTextColor("hers".equals(f) ? pal.ink : pal.textMuted);
        }
        if (lastHistoryArr != null) renderHistory(lastHistoryArr);
    }

    private String relativeTime(long at) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        java.util.Calendar d = java.util.Calendar.getInstance();
        d.setTimeInMillis(at);
        java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA);
        if (c.get(java.util.Calendar.YEAR) == d.get(java.util.Calendar.YEAR)
                && c.get(java.util.Calendar.DAY_OF_YEAR) == d.get(java.util.Calendar.DAY_OF_YEAR))
            return "今天 " + hm.format(new java.util.Date(at));
        c.add(java.util.Calendar.DAY_OF_YEAR, -1);
        if (c.get(java.util.Calendar.YEAR) == d.get(java.util.Calendar.YEAR)
                && c.get(java.util.Calendar.DAY_OF_YEAR) == d.get(java.util.Calendar.DAY_OF_YEAR))
            return "昨天 " + hm.format(new java.util.Date(at));
        return new java.text.SimpleDateFormat("MM月dd日 HH:mm", java.util.Locale.CHINA)
                .format(new java.util.Date(at));
    }

    private View buildMemorySwitchCard() {
        LinearLayout card = card();
        Switch memorySwitch = museSwitch();
        memorySwitch.setText("陪看记忆 · 开了她会记住陪你的要点，关了只留聊天文字");
        memorySwitch.setTextSize(13);
        memorySwitch.setTextColor(pal.inkMuted);
        memorySwitch.setChecked(prefs.memoryEnabled());
        memorySwitch.setOnCheckedChangeListener((v, checked) -> {
            prefs.setMemoryEnabled(checked);
            Api.postState(prefs, PetService.isRunning());
            Toast.makeText(this, checked ? "好，陪你的事我会记住" : "好，只留聊天文字，不记长期记忆", Toast.LENGTH_SHORT).show();
        });
        card.addView(memorySwitch);
        Switch recallSwitch = museSwitch();
        recallSwitch.setText("自动想起 · 把最近 5 条记忆带进上下文，让她接得上旧梗");
        recallSwitch.setTextSize(13);
        recallSwitch.setTextColor(pal.inkMuted);
        recallSwitch.setChecked(prefs.recallEnabled());
        recallSwitch.setOnCheckedChangeListener((v, checked) -> {
            prefs.setRecallEnabled(checked);
            Api.postState(prefs, PetService.isRunning());
            Toast.makeText(this, checked ? "好，她聊天时会想起最近的事" : "好，她不会主动带出记忆", Toast.LENGTH_SHORT).show();
        });
        card.addView(recallSwitch);
        return card;
    }

    /** 她记得的事：Muse 自己写的长期记忆，手机端可看、可单条删、可清空。 */
    private View buildMemoriesCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("她记得的事（长期）"));
        memoryHint = text("她还一条都没记。开了上面的陪看记忆，她才会把值得记住的事写成一句话留在这里。",
                12, pal.textMuted, false);
        memoryHint.setPadding(0, dp(4), 0, dp(6));
        card.addView(memoryHint);
        memorySearch = new EditText(this);
        memorySearch.setHint("搜一搜她记得的事…");
        memorySearch.setTextSize(13);
        memorySearch.setHintTextColor(pal.inkFaint);
        memorySearch.setTextColor(pal.ink);
        memorySearch.setSingleLine(true);
        memorySearch.setBackground(sticker(pal.card, Dimens.BTN_RX, pal.rule));
        memorySearch.setPadding(dp(12), dp(8), dp(12), dp(8));
        memorySearch.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            public void onTextChanged(CharSequence c, int a, int b, int d) {
                memoryQuery = c.toString().trim();
                if (lastMemories != null) renderMemories(lastMemories);
            }
            public void afterTextChanged(android.text.Editable e) {}
        });
        card.addView(memorySearch);
        memoryListBox = new LinearLayout(this);
        memoryListBox.setOrientation(LinearLayout.VERTICAL);
        card.addView(memoryListBox);
        TextView clearBtn = text("清空她记得的全部", 12, pal.accent, true);
        clearBtn.setPadding(0, dp(12), 0, 0);
        clearBtn.setOnClickListener(v -> {
            long now = System.currentTimeMillis();
            if (now - memoryClearArmedAt > 3000) {
                memoryClearArmedAt = now;
                Toast.makeText(this, "再点一次就清空（3 秒内）", Toast.LENGTH_SHORT).show();
                return;
            }
            memoryClearArmedAt = 0;
            new Thread(() -> {
                try {
                    JSONObject b = new JSONObject();
                    b.put("clear", true);
                    Api.postJson("/memory/delete", b, prefs.token());
                    handler.post(() -> {
                        Toast.makeText(this, "清空好了", Toast.LENGTH_SHORT).show();
                        refreshMemories();
                    });
                } catch (Exception ignored) {}
            }).start();
        });
        card.addView(clearBtn);
        refreshMemories();
        return card;
    }

    private void refreshMemories() {
        if (memoryListBox == null || prefs.token().isEmpty()) return;
        new Thread(() -> {
            try {
                JSONObject res = Api.getJson("/memory?limit=100", prefs.token());
                org.json.JSONArray arr = res.optJSONArray("memories");
                handler.post(() -> renderMemories(arr == null ? new org.json.JSONArray() : arr));
            } catch (Exception ignored) {
            }
        }).start();
    }

    private void deleteMemory(long id) {
        if (id < 0) return;
        new Thread(() -> {
            try {
                JSONObject b = new JSONObject();
                b.put("id", id);
                Api.postJson("/memory/delete", b, prefs.token());
                handler.post(this::refreshMemories);
            } catch (Exception ignored) {}
        }).start();
    }

    /** 记忆的「⋯」菜单（玻璃弹窗）：编辑 / 删除。 */
    private void showMemoryMenu(long id, String text, int rev) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        Button edit = button("编辑", pal.accentSoft, pal.ink);
        edit.setOnClickListener(v -> editMemory(id, text, rev));
        box.addView(edit);
        Button del = button("删除", pal.accentSoft, pal.accent);
        del.setOnClickListener(v -> deleteMemory(id));
        box.addView(del);
        glassDialog(null, box, null, null, null);
    }

    /** 改一条记忆的正文（服务端 /memory/update），空内容不让存。 */
    private void editMemory(long id, String oldText, int rev) {
        if (id < 0) return;
        final EditText input = new EditText(this);
        input.setText(oldText);
        input.setTextSize(14);
        input.setSelection(input.getText().length());
        glassDialog("改一改她记得的事", input, "保存", () -> {
                    String text = input.getText().toString().trim();
                    if (text.isEmpty()) {
                        Toast.makeText(this, "不能留空，要删就用 ✕", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    new Thread(() -> {
                        try {
                            JSONObject b = new JSONObject();
                            b.put("id", id);
                            b.put("text", text);
                            b.put("rev", rev);
                            JSONObject res = Api.postJson("/memory/update", b, prefs.token());
                            if ("conflict".equals(res.optString("error"))) {
                                handler.post(() -> {
                                    Toast.makeText(this, "这条被别人改过了，刷新一下再试", Toast.LENGTH_SHORT).show();
                                    refreshMemories();
                                });
                            } else {
                                handler.post(this::refreshMemories);
                            }
                        } catch (Exception ignored) {}
                    }).start();
        }, null);
    }

    private void renderMemories(org.json.JSONArray arr) {
        if (memoryListBox == null) return;
        lastMemories = arr;
        memoryListBox.removeAllViews();
        if (arr.length() == 0) {
            memoryHint.setText("她还一条都没记。开了上面的陪看记忆，她才会把值得记住的事写成一句话留在这里。");
            return;
        }
        // 搜索：按内容过滤（大小写不敏感），过滤后一条都不剩也要有提示
        java.util.List<JSONObject> shown = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject m = arr.optJSONObject(i);
            if (m == null) continue;
            String text = m.optString("text", "");
            if (!memoryQuery.isEmpty()
                    && !text.toLowerCase(java.util.Locale.ROOT).contains(memoryQuery.toLowerCase(java.util.Locale.ROOT))) continue;
            shown.add(m);
        }
        if (shown.isEmpty()) {
            memoryHint.setText("没找到跟「" + memoryQuery + "」有关的记忆。");
            return;
        }
        memoryHint.setText("共 " + shown.size() + " 条" + (memoryQuery.isEmpty() ? "" : "（已按「" + memoryQuery + "」筛选）")
                + "。点右边的 ⋯ 可以改或删掉一条。");
        for (int i = shown.size() - 1, seq = 0; i >= 0; i--, seq++) {
            JSONObject m = shown.get(i);
            final long id = m.optLong("id", -1);
            long at = m.optLong("at", 0);
            memoryListBox.addView(timelineMemoryItem(
                    m.optString("text", ""),
                    at > 0 ? relativeTime(at) : "",
                    () -> showMemoryMenu(id, m.optString("text", ""), m.optInt("rev", 0)),
                    seq == 0, i == 0));
        }
    }

    /** 记忆时间线的一行：左侧圆点 + 竖线，右侧正文 / 时间 / ⋯。 */
    private View timelineMemoryItem(String body, String when, Runnable onMore,
                                    boolean first, boolean last) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(first ? 2 : 0), 0, 0);

        FrameLayout axis = new FrameLayout(this);
        View line = new View(this);
        line.setBackgroundColor(pal.rule);
        FrameLayout.LayoutParams lineLp = new FrameLayout.LayoutParams(
                dp(1), FrameLayout.LayoutParams.MATCH_PARENT);
        lineLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lineLp.topMargin = dp(16);
        line.setLayoutParams(lineLp);
        if (last) line.setVisibility(View.GONE);
        axis.addView(line);

        View dot = new View(this);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(pal.card);
        dotBg.setStroke(dp(2), pal.accent);
        dot.setBackground(dotBg);
        FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(dp(9), dp(9));
        dotLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        dotLp.topMargin = dp(10);
        dot.setLayoutParams(dotLp);
        axis.addView(dot);

        LinearLayout.LayoutParams axisLp = new LinearLayout.LayoutParams(
                dp(18), LinearLayout.LayoutParams.MATCH_PARENT);
        row.addView(axis, axisLp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(10), 0, 0, dp(18));

        TextView bodyView = text(body, 16, pal.ink, false);
        bodyView.setLineSpacing(0, 1.25f);
        col.addView(bodyView);

        LinearLayout metaRow = new LinearLayout(this);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView time = text(when, 11, pal.inkFaint, false);
        time.setPadding(0, dp(4), 0, 0);
        metaRow.addView(time, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView more = text("⋯", 16, pal.inkFaint, true);
        more.setContentDescription("更多操作");
        more.setPadding(dp(12), 0, dp(2), 0);
        more.setOnClickListener(v -> onMore.run());
        metaRow.addView(more);
        col.addView(metaRow);

        row.addView(col, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    // ---------- 交代页 ----------

    private View buildTasksPage() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(Dimens.PAGE_PAD_H), dp(Dimens.PAGE_PAD_TOP),
                dp(Dimens.PAGE_PAD_H), dp(Dimens.PAGE_PAD_BOTTOM));
        scroll.addView(root);
        root.addView(text("交代的事", Dimens.PAGE_TITLE_SP, pal.textStrong, true));
        TextView sub = text("跟她说一句，她就记在这里。", Dimens.PAGE_SUB_SP, pal.textMuted, false);
        sub.setPadding(0, dp(4), 0, 0);
        root.addView(sub);

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams irlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        irlp.topMargin = dp(14);
        inputRow.setLayoutParams(irlp);
        taskInput = new EditText(this);
        taskInput.setHint("交代我一件事…");
        taskInput.setTextSize(14);
        taskInput.setSingleLine(true);
        taskInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        taskInput.setBackground(sticker(pal.card, Dimens.CARD_RX, pal.rule));
        taskInput.setPadding(dp(14), dp(10), dp(14), dp(10));
        taskInput.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        taskInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) { addTask(); return true; }
            return false;
        });
        inputRow.addView(taskInput);
        Button add = new Button(this);
        add.setText("交代");
        add.setTextSize(13);
        add.setTextColor(Color.WHITE);
        add.setBackground(sticker(pal.accent, 18, pal.accent));
        add.setPadding(dp(16), dp(8), dp(16), dp(8));
        add.setMinHeight(dp(42));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        alp.leftMargin = dp(8);
        add.setLayoutParams(alp);
        add.setOnClickListener(v -> addTask());
        inputRow.addView(add);
        root.addView(inputRow);
        root.addView(groupLabel("我交代的"));

        taskList = new LinearLayout(this);
        taskList.setOrientation(LinearLayout.VERTICAL);
        root.addView(taskList);
        renderTasks();
        return scroll;
    }

    private java.util.List<org.json.JSONObject> loadTasks() {
        java.util.List<org.json.JSONObject> list = new ArrayList<>();
        try {
            org.json.JSONArray arr = new org.json.JSONArray(prefs.tasksJson());
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.optJSONObject(i);
                if (o != null) list.add(o);
            }
        } catch (Exception ignored) {}
        return list;
    }

    private void saveTasks(java.util.List<org.json.JSONObject> list) {
        org.json.JSONArray arr = new org.json.JSONArray();
        for (org.json.JSONObject o : list) arr.put(o);
        prefs.setTasksJson(arr.toString());
    }

    private void addTask() {
        if (taskInput == null) return;
        String t = taskInput.getText().toString().trim();
        if (t.isEmpty()) return;
        java.util.List<org.json.JSONObject> list = loadTasks();
        org.json.JSONObject o = new org.json.JSONObject();
        try {
            o.put("text", t);
            o.put("done", false);
            o.put("at", System.currentTimeMillis());
            long due = TaskTime.parse(t, System.currentTimeMillis());
            o.put("due", due);
            o.put("repeat", TaskTime.repeatsDaily(t) ? "daily" : "once");
        } catch (Exception ignored) {}
        list.add(0, o);
        saveTasks(list);
        taskInput.setText("");
        renderTasks();
        Toast.makeText(this, "好，我记下了 💜", Toast.LENGTH_SHORT).show();
    }

    /** 点交代文本改内容（保留原来的时间与提醒设置）。 */
    private void editTask(int idx, String oldText) {
        java.util.List<org.json.JSONObject> cur = loadTasks();
        if (idx >= cur.size()) return;
        final EditText input = new EditText(this);
        input.setText(oldText);
        input.setTextSize(14);
        input.setSelection(input.getText().length());
        glassDialog("改一改交代的事", input, "保存", () -> {
                    String text = input.getText().toString().trim();
                    if (text.isEmpty()) {
                        Toast.makeText(this, "不能留空，要删就点 ✕", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    java.util.List<org.json.JSONObject> cur2 = loadTasks();
                    if (idx >= cur2.size()) return;
                    try {
                        cur2.get(idx).put("text", text);
                        long parsedDue = TaskTime.parse(text, System.currentTimeMillis());
                        if (parsedDue > 0) {
                            cur2.get(idx).put("due", parsedDue);
                            cur2.get(idx).put("repeat", TaskTime.repeatsDaily(text) ? "daily" : "once");
                        }
                    } catch (Exception ignored) {}
                    saveTasks(cur2);
                    renderTasks();
        }, null);
    }

    private void renderTasks() {
        if (taskList == null) return;
        taskList.removeAllViews();
        java.util.List<org.json.JSONObject> list = loadTasks();
        if (list.isEmpty()) {
            BoatView boat = new BoatView(this);
            boat.setColors(pal.accent, pal.inkFaint);
            LinearLayout.LayoutParams boatLp = new LinearLayout.LayoutParams(dp(150), dp(140));
            boatLp.gravity = Gravity.CENTER_HORIZONTAL;
            boatLp.topMargin = dp(48);
            boat.setLayoutParams(boatLp);
            taskList.addView(boat);
            TextView empty = text("你还没交代我什么事呢。", 17, pal.ink, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(10), 0, dp(4));
            taskList.addView(empty);
            TextView emptySub = text("跟我说一句「明早九点叫我」，我就记下来。", 15, pal.textMuted, false);
            emptySub.setGravity(Gravity.CENTER);
            taskList.addView(emptySub);
            TextView example = text("试试：明早九点叫我", 13, pal.accent, true);
            example.setGravity(Gravity.CENTER);
            example.setBackground(rounded(pal.accentSoft, 16));
            example.setPadding(dp(16), dp(8), dp(16), dp(8));
            LinearLayout.LayoutParams exLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            exLp.gravity = Gravity.CENTER_HORIZONTAL;
            exLp.topMargin = dp(16);
            example.setLayoutParams(exLp);
            example.setOnClickListener(v -> {
                if (taskInput != null) { taskInput.setText("明早九点叫我"); taskInput.requestFocus(); }
            });
            taskList.addView(example);
            return;
        }
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA);
        for (int i = 0; i < list.size(); i++) {
            final int idx = i;
            org.json.JSONObject o = list.get(i);
            boolean done = o.optBoolean("done", false);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(sticker(done ? pal.accentSoft : pal.card, 12,
                    done ? pal.accentSoft : pal.accentSoft));
            row.setPadding(dp(10), dp(10), dp(6), dp(10));
            row.setMinimumHeight(dp(64));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(8);
            row.setLayoutParams(rlp);

            TextView check = text(done ? "✓" : "○", 16, done ? Color.WHITE : pal.accent, true);
            check.setGravity(Gravity.CENTER);
            check.setIncludeFontPadding(false);
            GradientDrawable cb = new GradientDrawable();
            cb.setShape(GradientDrawable.OVAL);
            cb.setColor(done ? pal.accent : pal.card);
            cb.setStroke(dp(2), pal.rule);
            check.setBackground(cb);
            check.setLayoutParams(new LinearLayout.LayoutParams(dp(28), dp(28)));
            check.setOnClickListener(v -> {
                java.util.List<org.json.JSONObject> cur = loadTasks();
                if (idx < cur.size()) {
                    try { cur.get(idx).put("done", !cur.get(idx).optBoolean("done", false)); }
                    catch (Exception ignored) {}
                    saveTasks(cur);
                    renderTasks();
                }
            });
            row.addView(check);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = dp(10);
            col.setLayoutParams(clp);
            TextView tv = text(o.optString("text"), 14, done ? pal.inkFaint : pal.textStrong, false);
            if (done) tv.setPaintFlags(tv.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            tv.setOnClickListener(v -> editTask(idx, o.optString("text", "")));
            col.addView(tv);
            col.addView(text(fmt.format(new java.util.Date(o.optLong("at"))), 10, pal.inkFaint, false));
            long due = o.optLong("due", 0);
            boolean daily = "daily".equals(o.optString("repeat", "once"));
            if (due > 0 && !done) {
                java.text.SimpleDateFormat dm = new java.text.SimpleDateFormat(
                        daily ? "HH:mm" : "MM-dd HH:mm", java.util.Locale.CHINA);
                TextView dueLine = text((daily ? "每天 " : "提醒 ") + dm.format(new java.util.Date(due)),
                        11, pal.accent, true);
                dueLine.setPadding(0, dp(3), 0, 0);
                col.addView(dueLine);
            }
            row.addView(col);

            TextView clock = text(due > 0 ? "⏰" : "⏱", 14, due > 0 ? pal.accent : pal.inkFaint, true);
            clock.setGravity(Gravity.CENTER);
            clock.setPadding(dp(8), dp(6), dp(8), dp(6));
            clock.setOnClickListener(v -> pickTaskTime(idx));
            clock.setOnLongClickListener(v -> {
                java.util.List<org.json.JSONObject> cur = loadTasks();
                if (idx < cur.size()) {
                    try { cur.get(idx).put("due", 0); } catch (Exception ignored) {}
                    saveTasks(cur);
                    renderTasks();
                    Toast.makeText(this, "取消提醒了", Toast.LENGTH_SHORT).show();
                }
                return true;
            });
            row.addView(clock);

            TextView del = text("✕", 14, pal.accent, true);
            del.setGravity(Gravity.CENTER);
            del.setPadding(dp(8), dp(6), dp(8), dp(6));
            del.setOnClickListener(v -> {
                java.util.List<org.json.JSONObject> cur = loadTasks();
                if (idx < cur.size()) {
                    cur.remove(idx);
                    saveTasks(cur);
                    renderTasks();
                }
            });
            row.addView(del);
            taskList.addView(row);
        }
    }

    /** 点小闹钟：挑一个每天提醒的时刻；长按可以取消（见行内长按）。 */
    private void pickTaskTime(int idx) {
        java.util.List<org.json.JSONObject> cur = loadTasks();
        if (idx >= cur.size()) return;
        java.util.Calendar c = java.util.Calendar.getInstance();
        long due = cur.get(idx).optLong("due", 0);
        if (due > 0) c.setTimeInMillis(due);
        new android.app.TimePickerDialog(this, (v, h, m) -> {
            java.util.List<org.json.JSONObject> cur2 = loadTasks();
            if (idx >= cur2.size()) return;
            java.util.Calendar t = java.util.Calendar.getInstance();
            t.set(java.util.Calendar.HOUR_OF_DAY, h);
            t.set(java.util.Calendar.MINUTE, m);
            t.set(java.util.Calendar.SECOND, 0);
            t.set(java.util.Calendar.MILLISECOND, 0);
            if (t.getTimeInMillis() <= System.currentTimeMillis()) {
                t.add(java.util.Calendar.DAY_OF_YEAR, 1);
            }
            try {
                cur2.get(idx).put("due", t.getTimeInMillis());
                cur2.get(idx).put("repeat", "daily");
            } catch (Exception ignored) {}
            saveTasks(cur2);
            renderTasks();
            Toast.makeText(this, String.format(java.util.Locale.CHINA, "每天 %02d:%02d 提醒你", h, m),
                    Toast.LENGTH_SHORT).show();
        }, c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE), true).show();
    }

    // ---------- 门廊（离线明信片） ----------

    private EditText porchName, porchLine, porchTags, porchImport;
    private TextView porchCode, porchListHint;
    private LinearLayout porchList;

    private View buildCardEditor() {
        LinearLayout card = card();
        card.addView(sectionTitle("外出名片"));
        porchName = field(prefs.cardName(), "她的名字");
        porchLine = field(prefs.cardLine(), "一句话");
        porchTags = field(prefs.cardTags(), "标签，用逗号隔开（最多3个）");
        card.addView(porchName);
        card.addView(porchLine);
        card.addView(porchTags);
        Button gen = button("生成口令", pal.accent, Color.WHITE);
        gen.setOnClickListener(v -> makePostcardCode());
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        glp.topMargin = dp(8);
        card.addView(gen, glp);
        porchCode = text("", 11, pal.inkMuted, false);
        porchCode.setPadding(dp(10), dp(8), dp(10), dp(8));
        porchCode.setBackground(rounded(pal.accentSoft, 12));
        porchCode.setTextIsSelectable(true);
        porchCode.setVisibility(View.GONE);
        LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp2.topMargin = dp(8);
        porchCode.setLayoutParams(clp2);
        card.addView(porchCode);
        Button copy = button("复制口令", pal.accentSoft, pal.inkMuted);
        copy.setOnClickListener(v -> {
            if (porchCode == null || porchCode.getText().toString().isEmpty()) {
                Toast.makeText(this, "先点「生成口令」", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Muse 明信片", porchCode.getText().toString()));
                Toast.makeText(this, "口令已复制，发给朋友就行", Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {}
        });
        LinearLayout.LayoutParams copylp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        copylp.topMargin = dp(8);
        card.addView(copy, copylp);
        return card;
    }

    private View buildPorchPage() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(Dimens.PAGE_PAD_H), dp(Dimens.PAGE_PAD_TOP),
                dp(Dimens.PAGE_PAD_H), dp(Dimens.PAGE_PAD_BOTTOM));
        scroll.addView(root);
        root.addView(text("门廊", Dimens.PAGE_TITLE_SP, pal.textStrong, true));
        TextView sub = text("离线明信片：不联网、不经过任何服务器，把名片编成一段口令，朋友复制过去就能看。", Dimens.PAGE_SUB_SP, pal.textMuted, false);
        sub.setPadding(0, dp(4), 0, 0);
        root.addView(sub);

        // 外出名片：直接摆成一张卡，点卡片就能改
        LinearLayout nameCard = card();
        nameCard.setClickable(true);
        TextView nameText = text(prefs.cardName(), 22, pal.textStrong, true);
        nameCard.addView(nameText);
        TextView lineText = text(prefs.cardLine(), 13, pal.textMuted, false);
        lineText.setPadding(0, dp(6), 0, 0);
        nameCard.addView(lineText);
        String tagsRaw = prefs.cardTags();
        if (!tagsRaw.trim().isEmpty()) {
            LinearLayout tagRow = new LinearLayout(this);
            tagRow.setOrientation(LinearLayout.HORIZONTAL);
            tagRow.setPadding(0, dp(10), 0, 0);
            for (String tag : tagsRaw.split("[,，\\s]+")) {
                if (tag.trim().isEmpty()) continue;
                TextView chip = text(tag.trim(), 11, pal.accent, false);
                chip.setBackground(rounded(pal.accentSoft, 11));
                chip.setPadding(dp(10), dp(4), dp(10), dp(4));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                clp.rightMargin = dp(6);
                tagRow.addView(chip, clp);
            }
            nameCard.addView(tagRow);
        }
        TextView editHint = text("点一下改名片", 11, pal.inkFaint, false);
        editHint.setPadding(0, dp(12), 0, 0);
        nameCard.addView(editHint);
        nameCard.setOnClickListener(v -> showCardDialog("外出名片", buildCardEditor()));
        root.addView(nameCard);

        TextView importValue = herValueText();
        importValue.setText("粘贴口令");
        root.addView(settingRow(IconView.SEND, "收朋友的明信片", "把朋友发的口令粘进来，收进手账本", importValue,
                () -> showCardDialog("收朋友的明信片", buildImportCard())));

        LinearLayout card3 = card();
        card3.addView(sectionTitle("明信片手账本"));
        porchListHint = text("", 12, pal.textMuted, false);
        porchListHint.setPadding(0, dp(4), 0, dp(4));
        card3.addView(porchListHint);
        porchList = new LinearLayout(this);
        porchList.setOrientation(LinearLayout.VERTICAL);
        card3.addView(porchList);
        root.addView(card3);
        renderPostcards();
        return scroll;
    }

    private View buildImportCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("收朋友的明信片"));
        porchImport = field("", "把朋友发的口令粘到这里");
        porchImport.setSingleLine(false);
        card.addView(porchImport);
        Button imp = button("收进手账本", pal.accent, Color.WHITE);
        imp.setOnClickListener(v -> importPostcard());
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = dp(8);
        card.addView(imp, ilp);
        return card;
    }

    private EditText field(String value, String hint) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setTextSize(14);
        e.setHintTextColor(pal.inkFaint);
        e.setTextColor(pal.ink);
        e.setSingleLine(true);
        e.setBackground(sticker(pal.card, Dimens.BTN_RX, pal.rule));
        e.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        e.setLayoutParams(lp);
        return e;
    }

    private void makePostcardCode() {
        String name = porchName.getText().toString();
        String line = porchLine.getText().toString();
        java.util.List<String> tags = new ArrayList<>();
        for (String t : porchTags.getText().toString().split("[,，\\s]+")) {
            if (!t.trim().isEmpty()) tags.add(t.trim());
        }
        prefs.setCardName(name);
        prefs.setCardLine(line);
        prefs.setCardTags(porchTags.getText().toString());
        Postcard c = Postcard.of(name, line, tags, System.currentTimeMillis());
        if (c == null) {
            Toast.makeText(this, "名字不能空着", Toast.LENGTH_SHORT).show();
            return;
        }
        String code = c.encode();
        if (code.isEmpty()) {
            Toast.makeText(this, "生成失败了，再试一次", Toast.LENGTH_SHORT).show();
            return;
        }
        porchCode.setText(code);
        porchCode.setVisibility(View.VISIBLE);
    }

    private void importPostcard() {
        Postcard c = Postcard.decode(porchImport.getText().toString());
        if (c == null) {
            Toast.makeText(this, "这段口令不对，让朋友重新发一次", Toast.LENGTH_SHORT).show();
            return;
        }
        if (prefs.isBlocked(c.name)) {
            Toast.makeText(this, "你屏蔽了「" + c.name + "」，这张就不收了", Toast.LENGTH_SHORT).show();
            return;
        }
        java.util.List<org.json.JSONObject> list = loadPostcards();
        for (org.json.JSONObject o : list) {
            if (c.name.equals(o.optString("name")) && c.at == o.optLong("at")) {
                Toast.makeText(this, "这张已经收过了", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("name", c.name);
            o.put("line", c.line);
            o.put("tags", new org.json.JSONArray(c.tags));
            o.put("at", c.at);
            list.add(0, o);
            while (list.size() > 60) list.remove(list.size() - 1);
            savePostcards(list);
        } catch (Exception ignored) {}
        porchImport.setText("");
        renderPostcards();
        Toast.makeText(this, "收下了 " + c.name + " 的明信片 💜", Toast.LENGTH_SHORT).show();
    }

    private java.util.List<org.json.JSONObject> loadPostcards() {
        java.util.List<org.json.JSONObject> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.postcardsJson());
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.optJSONObject(i);
                if (o != null) list.add(o);
            }
        } catch (Exception ignored) {}
        return list;
    }

    private void savePostcards(java.util.List<org.json.JSONObject> list) {
        JSONArray arr = new JSONArray();
        for (org.json.JSONObject o : list) arr.put(o);
        prefs.setPostcardsJson(arr.toString());
    }

    private void renderPostcards() {
        if (porchList == null) return;
        porchList.removeAllViews();
        java.util.List<org.json.JSONObject> list = loadPostcards();
        if (list.isEmpty()) {
            porchListHint.setText("还没有明信片。朋友的「外出名片」口令收进来，会摆在这里。");
            return;
        }
        porchListHint.setText("共 " + list.size() + " 张，只存在这台手机里。");
        for (int i = 0; i < list.size(); i++) {
            final int idx = i;
            org.json.JSONObject o = list.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(8), 0, 0);
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(text(o.optString("name", "?"), 15, pal.textStrong, true));
            String line = o.optString("line", "");
            if (!line.isEmpty()) col.addView(text(line, 13, pal.inkMuted, false));
            JSONArray tags = o.optJSONArray("tags");
            if (tags != null && tags.length() > 0) {
                StringBuilder sb = new StringBuilder();
                for (int j = 0; j < tags.length(); j++) {
                    if (j > 0) sb.append(" · ");
                    sb.append(tags.optString(j));
                }
                TextView tagLine = text(sb.toString(), 11, pal.accent, false);
                tagLine.setPadding(0, dp(2), 0, 0);
                col.addView(tagLine);
            }
            long at = o.optLong("at", 0);
            if (at > 0) {
                TextView time = text(relativeTime(at), 10, pal.inkFaint, false);
                col.addView(time);
            }
            // 内容指纹：收的人可以核对没被改过（SHA-256 前 10 位）
            try {
                java.util.List<String> tl = new java.util.ArrayList<>();
                if (tags != null) for (int j = 0; j < tags.length(); j++) tl.add(tags.optString(j));
                Postcard pc = Postcard.of(o.optString("name", ""), o.optString("line", ""), tl, at);
                if (pc != null) {
                    TextView fp = text("指纹 " + pc.fingerprint(), 10, pal.inkFaint, false);
                    fp.setPadding(0, dp(2), 0, 0);
                    col.addView(fp);
                }
            } catch (Exception ignored) {}
            row.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            final String who = o.optString("name", "");
            TextView block = text("🚫", 13, pal.inkFaint, true);
            block.setContentDescription("屏蔽这个人");
            block.setPadding(dp(8), dp(6), dp(2), dp(6));
            block.setOnClickListener(v -> {
                prefs.blockName(who);
                java.util.List<org.json.JSONObject> cur = loadPostcards();
                cur.removeIf(x -> who.equals(x.optString("name", "")));
                savePostcards(cur);
                renderPostcards();
                Toast.makeText(this, "屏蔽了「" + who + "」，他的明信片都不收了", Toast.LENGTH_SHORT).show();
            });
            row.addView(block);
            TextView del = text("✕", 14, pal.accent, true);
            del.setContentDescription("删除这张明信片");
            del.setPadding(dp(10), dp(6), dp(4), dp(6));
            del.setOnClickListener(v -> {
                java.util.List<org.json.JSONObject> cur = loadPostcards();
                if (idx < cur.size()) {
                    cur.remove(idx);
                    savePostcards(cur);
                    renderPostcards();
                }
            });
            row.addView(del);
            porchList.addView(row);
            View divider = new View(this);
            divider.setBackground(rounded(pal.rule, 1));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
            dlp.topMargin = dp(8);
            porchList.addView(divider, dlp);
        }
        // 已屏蔽名单：显示出来，点一下就解除
        String blocked = prefs.blockedNames();
        if (blocked != null && !blocked.trim().isEmpty()) {
            LinearLayout blockRow = new LinearLayout(this);
            blockRow.setOrientation(LinearLayout.VERTICAL);
            blockRow.setPadding(0, dp(10), 0, 0);
            blockRow.addView(text("已屏蔽的人（点名字解除）", 12, pal.textMuted, true));
            LinearLayout chips = new LinearLayout(this);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            chips.setPadding(0, dp(6), 0, 0);
            for (String n : blocked.split("[,\n]")) {
                final String name = n.trim();
                if (name.isEmpty()) continue;
                TextView chip = text(name + " ✕", 12, pal.accent, true);
                chip.setPadding(dp(10), dp(6), dp(10), dp(6));
                chip.setBackground(rounded(pal.accentSoft, 14));
                chip.setOnClickListener(v -> {
                    prefs.unblockName(name);
                    renderPostcards();
                    Toast.makeText(this, "解除对「" + name + "」的屏蔽了", Toast.LENGTH_SHORT).show();
                });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                clp.rightMargin = dp(6);
                chips.addView(chip, clp);
            }
            blockRow.addView(chips);
            porchList.addView(blockRow);
        }
    }

    // ---------- 她的模型（Live2D 模型包位） ----------

    private java.io.File live2dPackDir() {
        return new java.io.File(new java.io.File(getFilesDir(), "live2d"), "pack");
    }

    private View buildModelCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("她的模型（Live2D）"));
        TextView state = text("", 12, pal.textMuted, false);
        state.setPadding(0, dp(4), 0, dp(6));
        card.addView(state);
        TextView where = text("", 11, pal.inkFaint, false);
        where.setPadding(0, dp(2), 0, 0);
        card.addView(where);
        Runnable refresh = () -> {
            String reason = Live2DPack.check(live2dPackDir());
            state.setText(Live2DPack.describe(reason));
            where.setText("目录：" + live2dPackDir().getAbsolutePath()
                    + "（runtime/ + character/index.json，缺一样就继续用 2D 姿势）");
            state.setTextColor(reason == null ? 0xFF7ED6A5 : pal.accent);
        };
        Button check = button("检查一下模型包", pal.accentSoft, pal.inkMuted);
        check.setOnClickListener(v -> {
            refresh.run();
            Toast.makeText(this, "检查过了，看上面的状态", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp2.topMargin = dp(8);
        card.addView(check, lp2);
        refresh.run();
        return card;
    }

    // ---------- 她页（设置全家桶） ----------

    private View buildHerPage() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(Dimens.PAGE_PAD_H), dp(Dimens.PAGE_PAD_TOP),
                dp(Dimens.PAGE_PAD_H), dp(Dimens.PAGE_PAD_BOTTOM));
        scroll.addView(root);
        LinearLayout herHead = new LinearLayout(this);
        herHead.setOrientation(LinearLayout.HORIZONTAL);
        herHead.setGravity(Gravity.CENTER_VERTICAL);
        ImageView herAvatar = new ImageView(this);
        herAvatar.setImageResource(R.drawable.pet_idle);
        herAvatar.setScaleType(ImageView.ScaleType.FIT_CENTER);
        herAvatar.setBackground(rounded(pal.accentSoft, 36));
        herHead.addView(herAvatar, new LinearLayout.LayoutParams(dp(72), dp(72)));
        LinearLayout herCol = new LinearLayout(this);
        herCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams hcLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        hcLp.leftMargin = dp(14);
        herCol.setLayoutParams(hcLp);
        herCol.addView(text("Muse", 24, pal.textStrong, true));
        herCol.addView(text("邪王真眼陪你看屏幕", 14, pal.textMuted, false));
        intimacyLine = text("", 12, pal.accent, false);
        intimacyLine.setPadding(0, dp(2), 0, 0);
        herCol.addView(intimacyLine);
        herHead.addView(herCol);
        // 页头「隐藏一会」：让悬浮小人收回半隐藏，和扇形菜单里的隐藏同一个效果
        FrameLayout hideBtn = new FrameLayout(this);
        hideBtn.setBackground(rounded(pal.card, Dimens.HEAD_ACT / 2));
        hideBtn.setElevation(dp(2));
        hideBtn.setContentDescription("隐藏一会");
        hideBtn.setClickable(true);
        IconView hideIcon = new IconView(this, IconView.EYE_OFF, pal.inkMuted);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(dp(18), dp(18));
        hlp.gravity = Gravity.CENTER;
        hideBtn.addView(hideIcon, hlp);
        LinearLayout.LayoutParams hbLp = new LinearLayout.LayoutParams(
                dp(Dimens.HEAD_ACT), dp(Dimens.HEAD_ACT));
        hbLp.leftMargin = dp(8);
        hideBtn.setLayoutParams(hbLp);
        hideBtn.setOnClickListener(v -> {
            prefs.setMutedUntil(System.currentTimeMillis() + 3600_000);
            PetService.hidePetBriefly();
            refreshStatus();
            Toast.makeText(this, "她先躲起来一会儿", Toast.LENGTH_SHORT).show();
        });
        herHead.addView(hideBtn);
        root.addView(herHead);
        root.addView(buildQuickActions());
        root.addView(groupLabel("连接与权限"));
        root.addView(buildStatusCard());
        root.addView(buildPermissionCard());
        root.addView(groupLabel("陪伴"));
        root.addView(buildModeCard());
        capValue = herValueText();
        root.addView(settingRow(IconView.CLOCK, "每小时最多说几句", "跟着档位，或者自己定", capValue,
                () -> { showCardDialog("每小时最多说几句", buildHourlyCapCard()); refreshHerValues(); }));
        root.addView(groupLabel("她"));
        modelValue = herValueText();
        root.addView(settingRow(IconView.HOME, "她的模型（Live2D）", "模型包位", modelValue,
                () -> { showCardDialog("她的模型（Live2D）", buildModelCard()); refreshHerValues(); }));
        voiceValue = herValueText();
        root.addView(settingRow(IconView.MUSIC, "她的声音", "手机自带 / 在线 TTS", voiceValue,
                () -> { showCardDialog("她的声音", buildVoiceCard()); refreshHerValues(); }));
        themeValue = herValueText();
        root.addView(settingRow(IconView.PALETTE, "小屋外观", "配色 / 背景图", themeValue,
                () -> { showCardDialog("小屋外观", buildThemeCard()); refreshHerValues(); }));
        noticeValue = herValueText();
        root.addView(settingRow(IconView.BELL, "通知留意", "默认关，逐 App 不看 / 只提醒 / 看内容", noticeValue,
                () -> { showCardDialog("通知留意", buildNoticeCard()); refreshHerValues(); }));
        blacklistValue = herValueText();
        root.addView(settingRow(IconView.EYE, "不看这些应用", "银行/支付默认不看，可自己加", blacklistValue,
                () -> { showCardDialog("不看这些应用", buildBlacklistCard()); refreshHerValues(); }));
        TextView assistValue = herValueText();
        assistValue.setText("去设置");
        root.addView(settingRow(IconView.SEND, "系统数字助理", "用助理手势唤起小屋", assistValue,
                () -> showCardDialog("系统数字助理", buildAssistantCard())));
        TextView projValue = herValueText();
        projValue.setText("实验");
        root.addView(settingRow(IconView.EYE, "录屏备用采集", "无障碍截图不可用时", projValue,
                () -> showCardDialog("录屏备用采集", buildProjectionCard())));
        refreshHerValues();
        TextView footer = text("Muse 小宠物 v4.2 · 我只是 Muse 的眼睛和嘴巴\n只看不操控，关掉无障碍即失效", 11, pal.inkFaint, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(16), 0, 0);
        root.addView(footer);
        return scroll;
    }


    /** 顶部快捷动作（对齐原型：横排 4 枚圆形交互钮 + 11sp 标签）。 */
    private View buildQuickActions() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(16);
        row.setLayoutParams(rlp);
        // 原先的 5 个设置入口都有别的入口：聊天记录=小屋抽屉，看屏/声音/外观=下方卡片，记忆=页签
        row.addView(quickAction(IconView.FEED, "喂她", () -> {
            touchCompanion("snack");
            stageReact(R.drawable.pet_happy, "嗯，好吃。");
        }), quickLp(0));
        row.addView(quickAction(IconView.PAT, "摸头", () -> {
            touchCompanion("pet");
            stagePat();
        }), quickLp(1));
        row.addView(quickAction(IconView.SHAKE, "摇一摇", () -> {
            touchCompanion("play");
            wiggleStage();
            stageReact(R.drawable.pet_surprise, "别摇啦，晕。");
        }), quickLp(2));
        row.addView(quickAction(IconView.EYE, "陪我看", () -> {
            showCardDialog("陪你看屏幕", buildModeCard());
            refreshHerValues();
        }), quickLp(3));
        return row;
    }

    /** 快捷动作的等分布局参数；index>0 时补一个左间距。 */
    private LinearLayout.LayoutParams quickLp(int index) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (index > 0) lp.leftMargin = dp(Dimens.QUICK_GAP);
        return lp;
    }

    /** 一枚圆形快捷钮：玻璃圆底 + 主题色图标 + 11sp 标签。 */
    private View quickAction(int iconKind, String label, Runnable action) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setContentDescription(label);
        box.setClickable(true);
        FrameLayout circle = new FrameLayout(this);
        circle.setBackground(rounded(pal.card, Dimens.QUICK_SIZE / 2));
        circle.setElevation(dp(2));
        IconView icon = new IconView(this, iconKind, pal.accent);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(
                dp(Dimens.QUICK_ICON), dp(Dimens.QUICK_ICON));
        ilp.gravity = Gravity.CENTER;
        circle.addView(icon, ilp);
        box.addView(circle, new LinearLayout.LayoutParams(
                dp(Dimens.QUICK_SIZE), dp(Dimens.QUICK_SIZE)));
        TextView t = text(label, Dimens.QUICK_LABEL_SP, pal.textMuted, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(Dimens.QUICK_LABEL_GAP), 0, 0);
        box.addView(t);
        box.setOnClickListener(v -> action.run());
        return box;
    }

    /** 摇一摇的舞台抖动：左右两下，纯本地动画，不碰传感器。 */
    private void wiggleStage() {
        if (stageRoot == null) return;
        android.animation.ObjectAnimator oa = android.animation.ObjectAnimator.ofFloat(
                stageRoot, "translationX", 0f, dp(9), -dp(9), dp(5), 0f);
        oa.setDuration(360);
        oa.start();
    }

    private View buildPermissionCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("连接与权限"));
        card.addView(settingRow(IconView.PENCIL, "长期配对码", "换手机 / 重装时用它回来", herValueText(),
                () -> showLongtermDialog()));
        sizeValue = herValueText();
        card.addView(settingRow(IconView.PERSON, "悬浮小人大小", "小 / 中 / 大", sizeValue,
                () -> showSizeDialog()));
        codeView = text("", 19, pal.accent, true);
        codeView.setGravity(Gravity.CENTER);
        codeView.setPadding(0, dp(10), 0, 0);
        codeView.setVisibility(View.GONE);
        card.addView(codeView);
        TextView hint = text("在无障碍列表里找到「Muse 小宠物（只读陪看）」并开启。若提示“受限设置”，先到 设置→应用→Muse 小宠物→右上角菜单→允许受限设置，再回来开启。小宠物容易消失的话，再打开自启动和后台运行，并在最近任务里锁定它。", 12, pal.textMuted, false);
        hint.setPadding(0, dp(10), 0, 0);
        card.addView(hint);
        refreshSizeValue();
        return card;
    }

    private void showLongtermDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        longtermStatus = text("", 12, pal.textMuted, false);
        box.addView(longtermStatus);
        longtermInput = new EditText(this);
        longtermInput.setHint("至少8位，字母+数字混合");
        longtermInput.setTextSize(14);
        longtermInput.setSingleLine(true);
        longtermInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        longtermInput.setBackground(sticker(pal.card, 18, pal.rule));
        longtermInput.setPadding(dp(14), dp(10), dp(14), dp(10));
        box.addView(longtermInput);
        longtermBtn = button("留一把长期钥匙", pal.accent, Color.WHITE);
        longtermBtn.setOnClickListener(v -> longtermAction());
        box.addView(longtermBtn);
        updateLongtermUi();
        glassDialog("长期配对码", box, "好", null, null);
    }

    private void showSizeDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        sizeChips.clear();
        String[] sizeNames = {"小", "中", "大"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setText(sizeNames[i]);
            b.setTextSize(13);
            b.setMinHeight(dp(38));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) blp.leftMargin = dp(8);
            b.setLayoutParams(blp);
            b.setOnClickListener(v -> {
                prefs.setPetSize(idx);
                PetService.applyPetSize();
                refreshSizeChips();
                Toast.makeText(this, "小人变" + sizeNames[idx] + "啦", Toast.LENGTH_SHORT).show();
            });
            sizeChips.put(i, b);
            box.addView(b);
        }
        refreshSizeChips();
        glassDialog("悬浮小人大小", box, "好", null, null);
    }

    private void refreshSizeValue() {
        if (sizeValue == null) return;
        int s = prefs.petSize();
        sizeValue.setText(s == 2 ? "大" : s == 1 ? "中" : "小");
    }

    /** 状态贴纸卡：一排小卡，可点跳转对应设置。 */
    private View buildStatusCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("她一直在这"));
        String[][] rows = {
                {"pair", "和 Muse 配对", "配对后她才能陪你看屏", String.valueOf(IconView.HEART)},
                {"a11y", "无障碍", "开着她才能看见画面", String.valueOf(IconView.EYE)},
                {"battery", "电池白名单", "防止系统把她杀掉", String.valueOf(IconView.BELL)},
                {"watch", "陪看", "陪看中 / 已暂停", String.valueOf(IconView.EYE)},
                {"mute", "安静", "安静一小时", String.valueOf(IconView.MOON)},
        };
        for (String[] r : rows) {
            TextView value = text("", 13, pal.textMuted, false);
            value.setPadding(dp(8), 0, dp(2), 0);
            statusChips.put(r[0], value);
            card.addView(settingRow(Integer.parseInt(r[3]), r[1], r[2], value, () -> onStatusChip(r[0])));
        }
        statsLine = text("观测记录加载中…", 12, pal.textMuted, false);
        statsLine.setPadding(0, dp(10), 0, 0);
        card.addView(statsLine);
        return card;
    }

    private void onStatusChip(String key) {
        switch (key) {
            case "pair":
                startPairing();
                break;
            case "a11y":
                try {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                } catch (Exception e) {
                    Toast.makeText(this, "打不开设置，请手动去 设置→无障碍", Toast.LENGTH_LONG).show();
                }
                break;
            case "battery":
                requestBatteryWhitelist();
                break;
            case "mode":
                break;
            case "watch":
                prefs.setPaused(!prefs.paused());
                Api.postState(prefs, PetService.isRunning());
                refreshStatus();
                Toast.makeText(this, prefs.paused() ? "好，我先休息" : "我回来啦", Toast.LENGTH_SHORT).show();
                break;
            case "mute":
                boolean muted = System.currentTimeMillis() < prefs.mutedUntil();
                prefs.setMutedUntil(muted ? 0 : System.currentTimeMillis() + 3600_000);
                if (!muted) touchCompanion("rest");   // 安静一会儿 = 她去歇会儿
                Api.postState(prefs, PetService.isRunning());
                refreshStatus();
                Toast.makeText(this, muted ? "好，我又能说话啦" : "好，我安静一小时 🌙", Toast.LENGTH_SHORT).show();
                break;
        }
    }

    /** 让她出声：系统 TTS 本机合成，不联网。默认关。 */
    private View buildVoiceCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("让她出声"));
        TextView hint = text("打开后，Muse 的话会念出来。可选手机自带（本机合成、不联网）或在线 TTS"
                + "（把她说的话发给下面填的服务，需要你自己有 Key）。暂停、静音、夜间安静时自动闭嘴。",
                12, pal.textMuted, false);
        hint.setPadding(0, dp(4), 0, dp(6));
        card.addView(hint);
        Switch sw = museSwitch();
        sw.setText("朗读她说的话");
        sw.setTextSize(13);
        sw.setTextColor(pal.inkMuted);
        sw.setChecked(prefs.ttsEnabled());
        sw.setOnCheckedChangeListener((v, checked) -> {
            prefs.setTtsEnabled(checked);
            Toast.makeText(this, checked ? "好，以后我说话会念给你听" : "好，我安静打字", Toast.LENGTH_SHORT).show();
        });
        card.addView(sw);

        // 音源：手机自带 / 在线 TTS
        final String[] modes = {"system", "online"};
        final String[] names = {"手机自带", "在线 TTS"};
        final Button[] chips = new Button[2];
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(8);
        row.setLayoutParams(rlp);

        final LinearLayout onlineBox = new LinearLayout(this);
        onlineBox.setOrientation(LinearLayout.VERTICAL);

        // 服务商预设：点一下填好地址/模型/音色（Key 仍要自己填）
        final String[] presetKeys = TtsPresets.keys();
        final String[] presetNames = TtsPresets.names();
        final String[] curPreset = {"custom"};
        final LinearLayout voiceRow = new LinearLayout(this);
        voiceRow.setOrientation(LinearLayout.HORIZONTAL);
        voiceRow.setPadding(0, dp(6), 0, 0);
        final Runnable[] rebuildVoices = new Runnable[1];

        final EditText ep = field(prefs.ttsEndpoint(), "接口地址，如 https://api.openai.com/v1/audio/speech");
        final EditText key = field(prefs.ttsKey(), "API Key");
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText model = field(prefs.ttsModel(), "模型，如 tts-1");
        final EditText voice = field(prefs.ttsVoice(), "音色，如 alloy");
        rebuildVoices[0] = () -> {
            voiceRow.removeAllViews();
            String[] vs = TtsPresets.voices(curPreset[0]);
            if (vs.length == 0) {
                voiceRow.addView(text("自定义接口：音色自己填", 11, pal.inkFaint, false));
                return;
            }
            for (String v : vs) {
                Button vb = button(v, pal.accentSoft, pal.inkMuted);
                vb.setTextSize(11);
                vb.setPadding(dp(2), dp(4), dp(2), dp(4));
                vb.setMinWidth(0);
                vb.setMinimumWidth(0);
                LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                if (voiceRow.getChildCount() > 0) vlp.leftMargin = dp(3);
                vb.setLayoutParams(vlp);
                vb.setOnClickListener(x -> voice.setText(v));
                voiceRow.addView(vb);
            }
        };

        // 预设行
        LinearLayout presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetRow.setPadding(0, dp(6), 0, 0);
        Button[] presetChips = new Button[presetKeys.length];
        for (int i = 0; i < presetKeys.length; i++) {
            final int pi = i;
            Button chip = button(presetNames[i], pal.accentSoft, pal.inkMuted);
            chip.setTextSize(12);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) plp.leftMargin = dp(4);
            chip.setLayoutParams(plp);
            chip.setOnClickListener(v -> {
                TtsPresets.Preset pr = TtsPresets.ALL[pi];
                curPreset[0] = pr.key;
                if (!pr.endpoint.isEmpty()) ep.setText(pr.endpoint);
                model.setText(pr.model);
                voice.setText(pr.voice);
                for (int j = 0; j < presetChips.length; j++) {
                    boolean active = j == pi;
                    presetChips[j].setBackground(sticker(active ? pal.accent : pal.accentSoft, 12, pal.rule));
                    presetChips[j].setTextColor(active ? Color.WHITE : pal.inkMuted);
                }
                rebuildVoices[0].run();
            });
            presetChips[i] = chip;
            presetRow.addView(chip);
        }
        onlineBox.addView(text("服务商预设（Key 还是要自己填）", 11, pal.textMuted, false));
        onlineBox.addView(presetRow);
        onlineBox.addView(ep);
        onlineBox.addView(key);
        onlineBox.addView(model);
        onlineBox.addView(voice);
        onlineBox.addView(text("音色（点一下填入）", 11, pal.textMuted, false));
        onlineBox.addView(voiceRow);
        rebuildVoices[0].run();
        Button save = button("保存在线配置", pal.accent, Color.WHITE);
        save.setOnClickListener(v -> {
            prefs.setTtsEndpoint(ep.getText().toString().trim());
            prefs.setTtsKey(key.getText().toString().trim());
            prefs.setTtsModel(model.getText().toString().trim());
            prefs.setTtsVoice(voice.getText().toString().trim());
            Toast.makeText(this, "在线 TTS 配置存好了", Toast.LENGTH_SHORT).show();
        });
        onlineBox.addView(save);
        Button test = button("试听一句", pal.accentSoft, pal.inkMuted);
        test.setOnClickListener(v -> {
            prefs.setTtsEndpoint(ep.getText().toString().trim());
            prefs.setTtsKey(key.getText().toString().trim());
            prefs.setTtsModel(model.getText().toString().trim());
            prefs.setTtsVoice(voice.getText().toString().trim());
            if (prefs.ttsEndpoint().isEmpty()) {
                Toast.makeText(this, "先填接口地址", Toast.LENGTH_SHORT).show();
                return;
            }
            PetService.previewSpeak("你好呀，我是 Muse，这样念好听吗？");
            Toast.makeText(this, "试听中…（服务没开时不会出声）", Toast.LENGTH_SHORT).show();
        });
        onlineBox.addView(test);
        TextView note = text("在线 TTS 会把她说的话发给上面这个服务。Key 只存在这台手机。",
                11, pal.inkFaint, false);
        note.setPadding(0, dp(8), 0, 0);
        onlineBox.addView(note);
        card.addView(onlineBox);

        Runnable syncMode = () -> {
            String cur = prefs.ttsMode();
            for (int i = 0; i < 2; i++) {
                boolean active = modes[i].equals(cur);
                chips[i].setBackground(sticker(active ? pal.accent : pal.accentSoft, 12, pal.rule));
                chips[i].setTextColor(active ? Color.WHITE : pal.inkMuted);
            }
            onlineBox.setVisibility("online".equals(cur) ? View.VISIBLE : View.GONE);
        };
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            Button chip = button(names[i], pal.accentSoft, pal.inkMuted);
            chip.setTextSize(13);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                prefs.setTtsMode(modes[idx]);
                syncMode.run();
            });
            chips[i] = chip;
            row.addView(chip);
        }
        card.addView(row);
        syncMode.run();
        return card;
    }

    /** 参考实现那种设置行：左标题+灰副标，右值/勾，行高 64dp。 */
    private LinearLayout settingRow(String title, String subtitle, View right, Runnable onClick) {
        return settingRow(0, title, subtitle, right, onClick);
    }

    /** 带左侧线条图标的设置行（参考实现：32dp 图标位 + 标题/副标 + 右侧值/箭头）。 */
    private LinearLayout settingRow(int iconKind, String title, String subtitle, View right, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(64));
        row.setPadding(dp(4), dp(8), dp(4), dp(8));
        if (iconKind > 0) {
            IconView iv = new IconView(this, iconKind, pal.inkMuted);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    dp(Dimens.ICON_ROW), dp(Dimens.ICON_ROW));
            ilp.rightMargin = dp(14);
            row.addView(iv, ilp);
        }
        try {
            android.util.TypedValue tv = new android.util.TypedValue();
            if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
                row.setBackgroundResource(tv.resourceId);
            }
        } catch (Exception ignored) {}
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(text(title, 16, pal.textStrong, false));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView st = text(subtitle, 13, pal.textMuted, false);
            st.setPadding(0, dp(2), 0, 0);
            col.addView(st);
        }
        row.addView(col);
        if (right != null) {
            row.addView(right);
        } else if (onClick != null) {
            TextView chev = text("›", 20, pal.inkFaint, false);
            chev.setPadding(dp(6), 0, 0, 0);
            row.addView(chev);
        }
        if (onClick != null) {
            row.setOnClickListener(v -> onClick.run());
            pressDeform(row);
        }
        return row;
    }

    private View buildModeCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("陪你看屏幕"));
        String[][] modes = {
                {"quiet", "安静", "60 秒看一眼"}, {"daily", "日常", "30 秒看一眼"},
                {"roast", "吐槽", "15 秒看一眼"}, {"together", "一起看", "8 秒看一眼"},
        };
        modeMarks.clear();
        for (String[] m : modes) {
            TextView mark = text(prefs.mode().equals(m[0]) ? "✓" : "", 16, pal.accent, true);
            mark.setPadding(dp(8), 0, dp(4), 0);
            modeMarks.put(m[0], mark);
            final String key = m[0];
            card.addView(settingRow(IconView.SMILE, m[1], m[2], mark, () -> {
                prefs.setMode(key);
                Api.postState(prefs, PetService.isRunning());
                refreshStatus();
                for (java.util.Map.Entry<String, TextView> e : modeMarks.entrySet()) {
                    e.getValue().setText(e.getKey().equals(key) ? "✓" : "");
                }
                Toast.makeText(this, "档位已切换", Toast.LENGTH_SHORT).show();
            }));
        }
        Switch nightSwitch = museSwitch();
        nightSwitch.setChecked(prefs.nightQuiet());
        nightSwitch.setOnCheckedChangeListener((v, checked) -> {
            prefs.setNightQuiet(checked);
            Api.postState(prefs, PetService.isRunning());
            refreshStatus();
        });
        card.addView(settingRow(IconView.MOON, "夜间安静", "23:00–07:00 她小声陪你", nightSwitch, null));
        Switch recordSwitch = museSwitch();
        recordSwitch.setChecked(prefs.recordOnly());
        recordSwitch.setOnCheckedChangeListener((v, checked) -> {
            prefs.setRecordOnly(checked);
            Api.postState(prefs, PetService.isRunning());
            refreshStatus();
        });
        card.addView(settingRow(IconView.CHAT, "只记不说", "安静陪着，不冒泡", recordSwitch, null));
        TextView cmdHint = text("小贴士：在聊天里回我「别看了」「安静一会儿」「继续看」「话多一点」，我会立刻照做。聊天记录也在 Muse 的「邪王真眼陪看记录」空间里。密码、银行、支付页面我会自动跳过不看。", 12, pal.textMuted, false);
        cmdHint.setPadding(0, dp(10), 0, 0);
        card.addView(cmdHint);
        return card;
    }

    private static final String[][] PAT_LINES = {
            {"happy", "摸头杀…邪王真眼要融化了"},
            {"surprise", "哇，被主人摸头了！"},
            {"happy", "嘿嘿，再摸一下也可以哦"},
            {"surprise", "邪王真眼感应到了你的手！"},
    };

    /** 喂食的小点心：从「喂她」按钮飞到她嘴边再消失（纯本地，不耗网络）。 */
    private void flySnack(View from) {
        if (!(stageRoot instanceof FrameLayout) || stagePet == null || from == null) return;
        final FrameLayout stage = (FrameLayout) stageRoot;
        final TextView snack = text("🍬", 22, 0xFFFFFFFF, false);
        snack.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        stage.addView(snack);
        float sx = from.getLeft();
        float sy = from.getTop();
        float tx = stagePet.getLeft() + stagePet.getWidth() / 2f - dp(12);
        float ty = stagePet.getTop() + stagePet.getHeight() * 0.40f;
        snack.setTranslationX(sx);
        snack.setTranslationY(sy);
        snack.setAlpha(0f);
        snack.animate()
                .alpha(1f)
                .translationX(tx).translationY(ty)
                .setDuration(420)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(() -> snack.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f)
                        .setDuration(140)
                        .withEndAction(() -> { try { stage.removeView(snack); } catch (Exception ignored) {} })
                        .start())
                .start();
    }

    private void stageReact(int sprite, String line) {
        setPetSprite(sprite);
        if (stagePet != null) {
            stagePet.animate().translationY(-dp(10)).setDuration(160)
                    .withEndAction(() -> stagePet.animate().translationY(0).setDuration(240).start())
                    .start();
        }
        if (stageLine != null) stageLine.setText(line);
        if (stageRestore != null) handler.removeCallbacks(stageRestore);
        stageRestore = this::refreshStatus;
        handler.postDelayed(stageRestore, 2600);
    }

    private void stagePat() {
        bumpIntimacy();
        touchCompanion("pet");
        String[] pick = PAT_LINES[(int) (Math.random() * PAT_LINES.length)];
        if (stagePet != null) {
            setPetSprite("happy".equals(pick[0]) ? R.drawable.pet_happy : R.drawable.pet_surprise);
            stagePet.animate().scaleX(1.08f).scaleY(1.08f).setDuration(140)
                    .withEndAction(() -> stagePet.animate().scaleX(1f).scaleY(1f).setDuration(180).start()).start();
        }
        if (stageLine != null) stageLine.setText(pick[1]);
        if (stageRestore != null) handler.removeCallbacks(stageRestore);
        stageRestore = this::refreshStatus;
        handler.postDelayed(stageRestore, 2600);
    }

    private View buildMemoryCard() {
        LinearLayout card = card();
        TextView body = text("陪看时我们说的话，排成她的小日记（只记文字，不记你的屏幕）。", 13, pal.textMuted, false);
        body.setPadding(0, dp(6), 0, dp(6));
        card.addView(body);
        historyList = new LinearLayout(this);
        historyList.setOrientation(LinearLayout.VERTICAL);
        card.addView(historyList);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button refresh = button("↻ 刷新记录", pal.rule, pal.ink);
        refresh.setOnClickListener(v -> loadHistory());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        refresh.setLayoutParams(rlp);
        row.addView(refresh);
        Button clear = button("清空记录", pal.accentSoft, pal.inkMuted);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = dp(8);
        clear.setLayoutParams(clp);
        clear.setOnClickListener(v -> clearHistory());
        row.addView(clear);
        card.addView(row);
        loadHistory();
        return card;
    }

    private void loadHistory() {
        if (historyList == null) return;
        String token = prefs.token();
        if (token.isEmpty()) {
            historyList.removeAllViews();
            historyList.addView(text("还没配对，配对后这里会出现我们的话。", 12, pal.inkFaint, false));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject res = Api.getJson("/history?limit=30", token);
                org.json.JSONArray arr = res.optJSONArray("history");
                handler.post(() -> renderHistory(arr));
            } catch (Exception e) {
                handler.post(() -> {
                    if (historyList == null) return;
                    historyList.removeAllViews();
                    historyList.addView(text("暂时联系不上陪看通道，稍后再刷新。", 12, pal.inkFaint, false));
                });
            }
        }).start();
    }

    private void renderHistory(org.json.JSONArray arr) {
        if (historyList == null) return;
        lastHistoryArr = arr;
        historyList.removeAllViews();
        if (arr == null || arr.length() == 0) {
            historyList.addView(text("还没有记录，回到桌面让我陪你吧。", 14, pal.inkFaint, false));
            return;
        }
        String hidden = prefs.hiddenMemory();
        int shown = 0;
        for (int i = arr.length() - 1; i >= 0; i--) { // 最新在上，像日记
            JSONObject h = arr.optJSONObject(i);
            if (h == null) continue;
            String type = h.optString("type");
            if ("system".equals(type)) {
                // 系统事件（切档/静音/暂停…）以前直接丢掉，现在画成一条灰色小字，
                // 让记录读起来像一条完整的时间线，又不会抢聊天气泡的注意力。
                if ("hers".equals(memoryFilter)) continue;
                TextView sys = text("· " + h.optString("text") + " ·", 12, pal.inkFaint, false);
                sys.setGravity(Gravity.CENTER);
                sys.setPadding(dp(8), dp(6), dp(8), dp(6));
                historyList.addView(sys);
                continue;
            }
            boolean mine = "user".equals(type);
            if ("hers".equals(memoryFilter) && mine) continue;
            String key = h.optLong("at") + "|" + h.optString("text").hashCode();
            if (hidden.contains(key)) continue;
            shown++;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            // 时间线：小圆点 + 竖线
            LinearLayout rail = new LinearLayout(this);
            rail.setOrientation(LinearLayout.VERTICAL);
            rail.setGravity(Gravity.CENTER_HORIZONTAL);
            View dot = new View(this);
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            dg.setColor(mine ? pal.accent : pal.accent);
            dot.setBackground(dg);
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(9), dp(9));
            dotLp.topMargin = dp(7);
            rail.addView(dot, dotLp);
            View line = new View(this);
            line.setBackgroundColor(pal.accentSoft);
            rail.addView(line, new LinearLayout.LayoutParams(dp(2), 0, 1f));
            rail.setLayoutParams(new LinearLayout.LayoutParams(dp(22),
                    LinearLayout.LayoutParams.MATCH_PARENT));
            row.addView(rail);
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView body = text((mine ? "主人说：" : "她说：") + h.optString("text"),
                    16, pal.textStrong, false);
            body.setLineSpacing(0, 1.35f);
            head.addView(body, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView more = text("···", 16, pal.inkFaint, true);
            more.setPadding(dp(8), dp(2), dp(2), dp(2));
            more.setOnClickListener(v -> {
                prefs.setHiddenMemory(prefs.hiddenMemory() + key + ";");
                Toast.makeText(this, "这条从她的日记里藏起来了", Toast.LENGTH_SHORT).show();
                renderHistory(lastHistoryArr);
            });
            head.addView(more);
            col.addView(head);
            TextView time = text(relativeTime(h.optLong("at")), 12, pal.inkFaint, false);
            time.setPadding(0, dp(3), 0, dp(14));
            col.addView(time);
            row.addView(col);
            historyList.addView(row);
        }
        if (shown == 0) {
            historyList.addView(text("这一类还没有记录。", 14, pal.inkFaint, false));
        }
    }

    private void clearHistory() {
        String token = prefs.token();
        if (token.isEmpty()) return;
        new Thread(() -> {
            try {
                Api.postJson("/history/clear", new JSONObject(), token);
                handler.post(() -> {
                    Toast.makeText(this, "记录已清空，配对还在", Toast.LENGTH_SHORT).show();
                    loadHistory();
                    serverMsgs.clear();
                    localExtras.clear();
                    lastChatKey = "";
                    renderChat(true);
                });
            } catch (Exception e) {
                handler.post(() -> Toast.makeText(this, "清空失败，稍后再试", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    // ---------- 通知留意 ----------

    private boolean hasNoticeAccess() {
        try {
            String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            return flat != null && flat.contains(getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    private View buildNoticeCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("通知留意"));
        TextView desc = text("开启后她只知道「哪个 App 来了通知」，默认不读内容。想让她看懂某个 App 的消息，"
                + "就把那个 App 单独切成「看内容」——内容只递给她、不落库，锁屏和银行/支付类一律不看。",
                12, pal.textMuted, false);
        desc.setPadding(0, dp(4), 0, dp(10));
        card.addView(desc);

        noticeToggleBtn = button("", pal.accent, Color.WHITE);
        noticeToggleBtn.setOnClickListener(v -> {
            prefs.setNoticeEnabled(!prefs.noticeEnabled());
            Api.postState(prefs, PetService.isRunning());
            refreshNoticeCard();
        });
        card.addView(noticeToggleBtn);

        noticeStatusText = text("", 12, pal.accent, false);
        noticeStatusText.setPadding(0, dp(8), 0, 0);
        card.addView(noticeStatusText);

        Button grant = button("去系统设置里授权「通知使用权」", pal.accentSoft, pal.inkMuted);
        grant.setOnClickListener(v -> openNoticeAccessSettings());
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        glp.topMargin = dp(8);
        card.addView(grant, glp);

        noticeAppList = new LinearLayout(this);
        noticeAppList.setOrientation(LinearLayout.VERTICAL);
        noticeAppList.setPadding(0, dp(10), 0, 0);
        card.addView(noticeAppList);
        refreshNoticeCard();
        return card;
    }

    private void openNoticeAccessSettings() {
        try {
            startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) {}
        }
    }

    private void refreshNoticeCard() {
        if (noticeToggleBtn == null) return;
        boolean on = prefs.noticeEnabled();
        boolean access = hasNoticeAccess();
        noticeToggleBtn.setText(on ? "通知留意：已开启" : "通知留意：已关闭");
        noticeStatusText.setText(!access
                ? "还没授权「通知使用权」，点下面的按钮去系统设置里打开。"
                : (on ? "已授权，按下面每个 App 的档位来。" : "已授权，但总开关关着，现在什么都不看。"));
        if (noticeAppList == null) return;
        noticeAppList.removeAllViews();
        JSONArray arr;
        try { arr = new JSONArray(prefs.noticeSeen()); } catch (Exception e) { arr = new JSONArray(); }
        if (arr.length() == 0) {
            noticeAppList.addView(text("还没有记录到通知。开启并授权后，来过通知的 App 会出现在这里。",
                    11, pal.inkFaint, false));
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            final String pkg = o.optString("pkg");
            if (pkg.isEmpty()) continue;
            String name = o.optString("name", pkg);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(6), 0, 0);
            TextView label = text(name, 13, pal.textStrong, false);
            row.addView(label, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            final Button lv = button(noticeLevelName(prefs.noticeLevel(pkg)), pal.accentSoft, pal.inkMuted);
            lv.setOnClickListener(v -> {
                String next = nextNoticeLevel(prefs.noticeLevel(pkg));
                prefs.setNoticeLevel(pkg, next);
                lv.setText(noticeLevelName(next));
                String[] pair = {"off", "remind", "content"};
                int idx = next.equals("off") ? 0 : next.equals("remind") ? 1 : 2;
                lv.setBackground(sticker(idx == 0 ? pal.accentSoft : idx == 1 ? pal.accentSoft : pal.accent,
                        16, pal.rule));
                lv.setTextColor(idx == 2 ? Color.WHITE : pal.inkMuted);
            });
            lv.setMinimumHeight(dp(36));
            row.addView(lv, new LinearLayout.LayoutParams(dp(84), LinearLayout.LayoutParams.WRAP_CONTENT));
            noticeAppList.addView(row);
        }
    }

    private static String nextNoticeLevel(String cur) {
        if ("remind".equals(cur)) return "content";
        if ("content".equals(cur)) return "off";
        return "remind";
    }

    private static String noticeLevelName(String level) {
        if ("remind".equals(level)) return "只提醒";
        if ("content".equals(level)) return "看内容";
        return "不看";
    }

    /** 每小时发言上限：跟随档位 / 不限 / 10 / 20 / 40。 */
    private View buildHourlyCapCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("每小时最多说几句"));
        TextView hint = text("超过这个数她就先不说话，等下一个小时。选「跟随档位」就按当前档位的默认值"
                + "（安静 10 / 日常 20 / 吐槽 30 / 一起看 40）。", 12, pal.textMuted, false);
        hint.setPadding(0, dp(4), 0, dp(8));
        card.addView(hint);
        int[] vals = {-1, 0, 10, 20, 40};
        String[] labels = {"跟随档位", "不限", "10", "20", "40"};
        Button[] chips = new Button[vals.length];
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < vals.length; i++) {
            final int val = vals[i];
            Button chip = button(labels[i], pal.accentSoft, pal.inkMuted);
            chip.setTextSize(12);
            chip.setPadding(dp(2), dp(6), dp(2), dp(6));
            chip.setMinWidth(0);
            chip.setMinimumWidth(0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(4);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                prefs.setHourlyCap(val);
                refreshHourlyCapChips(chips, vals);
                Api.postState(prefs, PetService.isRunning());
                Toast.makeText(this, val < 0 ? "好，跟着档位来" : (val == 0 ? "好，不限次数" : "好，每小时最多 " + val + " 句"),
                        Toast.LENGTH_SHORT).show();
            });
            chips[i] = chip;
            row.addView(chip);
        }
        card.addView(row);
        refreshHourlyCapChips(chips, vals);
        return card;
    }

    private void refreshHourlyCapChips(Button[] chips, int[] vals) {
        int cur = prefs.hourlyCap();
        for (int i = 0; i < chips.length; i++) {
            boolean active = vals[i] == cur;
            chips[i].setBackground(sticker(active ? pal.accent : pal.accentSoft, 12, pal.rule));
            chips[i].setTextColor(active ? Color.WHITE : pal.inkMuted);
        }
    }

    // ---------- 小屋外观 + 你们的关系 ----------

    private int[] pageColors() { return new int[]{pal.pageTop, pal.pageBottom}; }

    private int[] stageColors() { return new int[]{pal.stage1, pal.stage2, pal.stage3}; }

    private void applyTheme() {
        if (rootView != null) {
            // 页面底：渐变 + 极光柔光（给半透明玻璃卡一点底光）
            rootView.setBackground(new AuroraDrawable(
                    pal.pageTop, pal.pageBottom, pal.accent, pal.accentSoft));
        }
        if (stageRoot != null) {
            stageRoot.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, stageColors()));
        }
        // 背景图（如果选了）：盖在渐变上、压暗层再盖在图上
        String uri = prefs.bgUri();
        boolean hasBg = uri != null && !uri.isEmpty();
        if (stageBgImage != null) {
            if (hasBg) {
                try {
                    stageBgImage.setImageURI(Uri.parse(uri));
                    stageBgImage.setVisibility(View.VISIBLE);
                } catch (Exception e) {
                    stageBgImage.setVisibility(View.GONE);
                    hasBg = false;
                }
            } else {
                stageBgImage.setVisibility(View.GONE);
            }
        }
        if (stageBgDim != null) {
            stageBgDim.setVisibility(hasBg ? View.VISIBLE : View.GONE);
            stageBgDim.setBackgroundColor(0xFF000000 | (Math.round(prefs.bgDim() * 2.55f) << 24));
        }
    }

    private static final int REQ_PICK_BG = 1002;

    private void pickBackgroundImage() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, REQ_PICK_BG);
        } catch (Exception e) {
            Toast.makeText(this, "这台手机没有文件选择器", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_BG && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            prefs.setBgUri(uri.toString());
            applyTheme();
            Toast.makeText(this, "背景换好啦", Toast.LENGTH_SHORT).show();
        }
        if (requestCode == REQ_PROJECTION && resultCode == RESULT_OK && data != null) {
            try {
                Intent i = new Intent(this, ProjectionService.class);
                i.putExtra(ProjectionService.EXTRA_RESULT_CODE, resultCode);
                i.putExtra(ProjectionService.EXTRA_RESULT_DATA, data);
                startForegroundService(i);
                Toast.makeText(this, "录屏备用采集开了", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "起不来，可能是系统不让", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private View buildThemeCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("小屋外观"));
        TextView hint = text("换一套配色，只改背景，不改布局。", 12, pal.textMuted, false);
        hint.setPadding(0, dp(4), 0, dp(8));
        card.addView(hint);
        String[] keys = Themes.keys();
        String[] names = Themes.names();
        Button[] chips = new Button[keys.length];
        for (int rowIdx = 0; rowIdx * 3 < keys.length; rowIdx++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 3 && rowIdx * 3 + col < keys.length; col++) {
                final int i = rowIdx * 3 + col;
                final String key = keys[i];
                Button chip = button(names[i], pal.accentSoft, pal.inkMuted);
                chip.setTextSize(13);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                if (col > 0) lp.leftMargin = dp(6);
                if (rowIdx > 0) lp.topMargin = dp(6);
                chip.setLayoutParams(lp);
                chip.setOnClickListener(v -> {
                    prefs.setThemeKey(key);
                    pal = Themes.byKey(key);
                    applyTheme();
                    refreshThemeChips(chips, keys);
                    // 主题是全局的：重建界面让卡片、强调色、文字色一起换掉
                    handler.postDelayed(this::recreate, 180);
                });
                chips[i] = chip;
                row.addView(chip);
            }
            card.addView(row);
        }
        refreshThemeChips(chips, keys);

        // 聊天样式：气泡 / 纯文字（参考实现的小屋外观里也有这一项）
        TextView styleHint = text("聊天样式", 12, pal.inkMuted, false);
        styleHint.setPadding(0, dp(12), 0, dp(4));
        card.addView(styleHint);
        final String[] styles = {"bubble", "plain"};
        final String[] styleNames = {"气泡", "纯文字"};
        final Button[] styleChips = new Button[2];
        LinearLayout styleRow = new LinearLayout(this);
        styleRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 2; i++) {
            final int si = i;
            Button chip = button(styleNames[i], pal.accentSoft, pal.inkMuted);
            chip.setTextSize(13);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                prefs.setChatStyle(styles[si]);
                refreshChatStyleChips(styleChips, styles);
                renderChat(true);
            });
            styleChips[i] = chip;
            styleRow.addView(chip);
        }
        card.addView(styleRow);
        refreshChatStyleChips(styleChips, styles);

        // 背景图 + 压暗
        TextView bgHint = text("背景图（可选，存在手机里）", 12, pal.textMuted, false);
        bgHint.setPadding(0, dp(12), 0, 0);
        card.addView(bgHint);
        LinearLayout bgRow = new LinearLayout(this);
        bgRow.setOrientation(LinearLayout.HORIZONTAL);
        Button pick = button("选一张背景图", pal.accentSoft, pal.inkMuted);
        pick.setTextSize(12);
        pick.setOnClickListener(v -> pickBackgroundImage());
        Button clear = button("不用背景图", pal.accentSoft, pal.inkMuted);
        clear.setTextSize(12);
        clear.setOnClickListener(v -> {
            prefs.setBgUri("");
            applyTheme();
            Toast.makeText(this, "背景图拿掉了", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        pick.setLayoutParams(plp);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = dp(6);
        clear.setLayoutParams(clp);
        bgRow.addView(pick);
        bgRow.addView(clear);
        card.addView(bgRow);

        int[] dims = {0, 20, 40, 60};
        String[] dimNames = {"不压暗", "淡", "中", "深"};
        Button[] dimChips = new Button[dims.length];
        LinearLayout dimRow = new LinearLayout(this);
        dimRow.setOrientation(LinearLayout.HORIZONTAL);
        dimRow.setPadding(0, dp(6), 0, 0);
        for (int i = 0; i < dims.length; i++) {
            final int d = dims[i];
            Button chip = button(dimNames[i], pal.accentSoft, pal.inkMuted);
            chip.setTextSize(12);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) dlp.leftMargin = dp(4);
            chip.setLayoutParams(dlp);
            chip.setOnClickListener(v -> {
                prefs.setBgDim(d);
                applyTheme();
                for (int j = 0; j < dimChips.length; j++) {
                    boolean active = dims[j] == d;
                    dimChips[j].setBackground(sticker(active ? pal.accent : pal.accentSoft, 12, pal.rule));
                    dimChips[j].setTextColor(active ? Color.WHITE : pal.inkMuted);
                }
            });
            dimChips[i] = chip;
            dimRow.addView(chip);
        }
        card.addView(dimRow);
        for (int j = 0; j < dimChips.length; j++) {
            boolean active = dims[j] == prefs.bgDim();
            dimChips[j].setBackground(sticker(active ? pal.accent : pal.accentSoft, 12, pal.rule));
            dimChips[j].setTextColor(active ? Color.WHITE : pal.inkMuted);
        }
        return card;
    }

    private void refreshChatStyleChips(Button[] chips, String[] styles) {
        String cur = prefs.chatStyle();
        for (int i = 0; i < chips.length; i++) {
            boolean active = styles[i].equals(cur);
            chips[i].setBackground(sticker(active ? pal.accent : pal.accentSoft, 12, pal.rule));
            chips[i].setTextColor(active ? Color.WHITE : pal.inkMuted);
        }
    }

    private void refreshThemeChips(Button[] chips, String[] keys) {
        String cur = prefs.themeKey();
        for (int i = 0; i < chips.length; i++) {
            boolean active = keys[i].equals(cur);
            chips[i].setBackground(sticker(active ? pal.accent : pal.accentSoft, 12, pal.rule));
            chips[i].setTextColor(active ? Color.WHITE : pal.inkMuted);
        }
    }

    /** 亲密度：累计互动次数换算等级，只存本机。 */
    /** 用陪伴状态决定胶囊里那句状态（参考实现的 thought）。 */
    private String moodStatus() {
        if (mood == null) return "在陪你";
        String t = mood.thought(System.currentTimeMillis());
        if ("enjoy-snack".equals(t)) return "在吃点心";
        if ("enjoy-play".equals(t)) return "在玩";
        if ("rest".equals(t)) return "在休息";
        if ("take-it-easy".equals(t)) return "有点累了";
        return "在陪你";
    }

    private void refreshIntimacy() {
        if (intimacyLine == null) return;
        int n = prefs.intimacy();
        int level = Math.min(99, 1 + n / 10);
        String extra = "";
        if (mood != null) {
            mood.advance(System.currentTimeMillis());
            extra = " · 心情 " + Math.round(mood.valence * 100) + " · 精力 " + Math.round(mood.energy * 100);
        }
        intimacyLine.setText("亲密度 Lv." + level + " · 已互动 " + n + " 次" + extra);
    }

    private void bumpIntimacy() {
        prefs.addIntimacy(1);
        refreshIntimacy();
    }

    /** 陪伴状态事件：visit / pet / snack / play / rest（30 秒冷却，冷却中不改）。 */
    private void touchCompanion(String type) {
        if (mood == null) return;
        if (mood.applyEvent(type, System.currentTimeMillis())) {
            prefs.setCompanionState(mood.serialize());
            refreshIntimacy();
        }
    }

    // ---------- 录屏备用采集 ----------
    private static final int REQ_PROJECTION = 1004;
    private TextView projectionStatus;

    private View buildProjectionCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("录屏备用采集（实验）"));
        TextView hint = text("无障碍截图不可用时的备用抓屏路线。需要系统录屏授权，会常驻一条通知。"
                + "和主路线同一套门槛：锁屏、暂停、静音、键盘弹出、敏感页、黑名单都不看。",
                12, pal.textMuted, false);
        hint.setPadding(0, dp(4), 0, dp(6));
        card.addView(hint);
        projectionStatus = text("", 12, pal.textMuted, false);
        projectionStatus.setPadding(0, 0, 0, dp(6));
        card.addView(projectionStatus);
        Button start = button("开启录屏备用采集（要授权）", pal.accent, Color.WHITE);
        start.setOnClickListener(v -> {
            try {
                android.media.projection.MediaProjectionManager mpm =
                        (android.media.projection.MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
                if (mpm == null) {
                    Toast.makeText(this, "这台手机不支持录屏采集", Toast.LENGTH_SHORT).show();
                    return;
                }
                startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION);
            } catch (Exception e) {
                Toast.makeText(this, "打不开录屏授权", Toast.LENGTH_SHORT).show();
            }
        });
        card.addView(start);
        Button stop = button("停止录屏备用采集", pal.accentSoft, pal.inkMuted);
        stop.setOnClickListener(v -> {
            stopService(new Intent(this, ProjectionService.class));
            refreshProjectionStatus();
            Toast.makeText(this, "停了", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(6);
        card.addView(stop, slp);
        refreshProjectionStatus();
        return card;
    }

    private void refreshProjectionStatus() {
        if (projectionStatus == null) return;
        projectionStatus.setText(ProjectionService.isRunning()
                ? "正在用录屏备用采集" : "没在跑（默认用无障碍截图）");
        projectionStatus.setTextColor(ProjectionService.isRunning() ? 0xFF7ED6A5 : pal.textMuted);
    }

    private View buildAssistantCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("系统数字助理"));
        TextView hint = text("把这个小宠物设成系统数字助理后，用系统的助理手势就能唤起它，直接进小屋聊天。"
                + "小宠物只做入口，不读系统助理的语音、也不替 Muse 思考。注意：选它会顶替现在的默认助理（Muse 本体），想好了再选。", 12, pal.textMuted, false);
        hint.setPadding(0, dp(4), 0, dp(8));
        card.addView(hint);
        Button go = button("去系统里选默认数字助理", pal.accent, Color.WHITE);
        go.setOnClickListener(v -> {
            try { startActivity(new Intent("android.settings.ACTION_VOICE_INPUT_SETTINGS")); }
            catch (Exception e) {
                try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) {}
            }
        });
        card.addView(go);
        return card;
    }

    /**
     * 液态玻璃弹窗：全屏磨砂遮罩（系统 blur-behind，API 31+）+ 28 圆角玻璃卡 + 400ms 形变入场。
     * 点遮罩关闭；有 okText 时底部有一个强调色主按钮。
     */
    private android.app.Dialog glassDialog(String title, View content, String okText,
                                           Runnable onOk, Runnable onDismiss) {
        final android.app.Dialog dlg = new android.app.Dialog(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Glass.SCRIM);

        // 玻璃卡（自定义 FrameLayout：自带斜向高光扫过，圆角裁切）
        GlassCardView card = new GlassCardView(this, dp(70));
        card.setBackground(Glass.card(pal.card, pal.dark, dp(Glass.DIALOG_RX), dp(1)));
        card.setClipToOutline(true);
        card.setElevation(dp(10));
        try { card.setOutlineSpotShadowColor(Glass.glow(pal.accent)); } catch (Exception ignored) {}
        card.setClickable(true);   // 点卡片内部不触发「点遮罩关闭」

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(18), dp(20), dp(16));
        if (title != null && !title.isEmpty()) {
            TextView t = text(title, 17, pal.ink, true);
            t.setPadding(0, 0, 0, dp(10));
            col.addView(t);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(content);
        col.addView(sv);
        if (okText != null) {
            Button ok = button(okText, pal.accent, Color.WHITE);
            ok.setOnClickListener(v -> card.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f)
                    .setDuration(Glass.EXIT_MS)
                    .withEndAction(() -> { dlg.dismiss(); if (onOk != null) onOk.run(); })
                    .start());
            col.addView(ok);
        }
        card.addView(col, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.CENTER;
        blp.leftMargin = dp(20);
        blp.rightMargin = dp(20);
        root.addView(card, blp);
        root.setOnClickListener(v -> card.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f)
                .setDuration(Glass.EXIT_MS).withEndAction(dlg::dismiss).start());
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);   // 不要标题栏
        dlg.setContentView(root);
        dlg.show();

        android.view.Window w = dlg.getWindow();
        boolean blurOn = false;
        if (w != null) {
            w.setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    android.view.WindowManager.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            // 遮罩自己做（0x66），不要再叠一层系统 dim
            w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            try {
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    android.view.WindowManager wmgr = (android.view.WindowManager)
                            getSystemService(WINDOW_SERVICE);
                    blurOn = wmgr == null || wmgr.isCrossWindowBlurEnabled();
                }
                if (blurOn) {
                    android.view.WindowManager.LayoutParams lp = w.getAttributes();
                    lp.setBlurBehindRadius(dp(Glass.BLUR_DP));
                    w.setAttributes(lp);
                    w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                }
            } catch (Exception ignored) {}
        }

        // 滚动时模糊 16 → 24dp（只有系统开了跨窗口模糊才真的变）
        if (blurOn && w != null) {
            final android.view.Window win = w;
            sv.setOnScrollChangeListener((v, sx, sy, osx, osy) -> {
                int childH = sv.getChildAt(0) == null ? 0 : sv.getChildAt(0).getHeight();
                int max = Math.max(1, childH - sv.getHeight());
                float p = Math.min(1f, Math.max(0f, (float) sy / max));
                try {
                    android.view.WindowManager.LayoutParams lp = win.getAttributes();
                    lp.setBlurBehindRadius(dp(Math.round(16 + 8 * p)));
                    win.setAttributes(lp);
                } catch (Exception ignored) {}
            });
        }

        // 400ms 形变入场（0.92 → 1），随后高光扫过一次
        card.setAlpha(0f);
        card.setScaleX(0.92f);
        card.setScaleY(0.92f);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(Glass.MORPH_MS)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .start();
        card.post(() -> {
            final android.animation.ValueAnimator va = android.animation.ValueAnimator
                    .ofFloat(-dp(70), card.getWidth());
            va.setDuration(700);
            va.setStartDelay(180);
            va.addUpdateListener(a -> card.setSheenX((Float) a.getAnimatedValue()));
            va.start();
        });
        if (onDismiss != null) dlg.setOnDismissListener(d -> onDismiss.run());
        return dlg;
    }

    /** 把一个卡片塞进弹窗里看/改（列表行点开它）。 */
    private void showCardDialog(String title, View content) {
        glassDialog(title, content, "好", null, () -> { refreshHerValues(); refreshStatus(); });
    }

    private TextView herValueText() {
        TextView t = text("", 13, pal.textMuted, false);
        t.setPadding(dp(8), 0, dp(2), 0);
        return t;
    }

    private static String themeName(String key) {
        return Themes.byKey(key).name;
    }

    private static String capText(int cap) {
        if (cap < 0) return "跟随档位";
        if (cap == 0) return "不限";
        return cap + " 句";
    }

    private void refreshHerValues() {
        if (themeValue != null) themeValue.setText(themeName(prefs.themeKey()));
        if (voiceValue != null) {
            voiceValue.setText(!prefs.ttsEnabled() ? "关"
                    : ("online".equals(prefs.ttsMode()) ? "在线 TTS" : "手机自带"));
        }
        if (capValue != null) capValue.setText(capText(prefs.hourlyCap()));
        if (modelValue != null) modelValue.setText(Live2DPack.describe(Live2DPack.check(live2dPackDir())));
        if (noticeValue != null) noticeValue.setText(prefs.noticeEnabled() ? "开" : "关");
        if (blacklistValue != null) blacklistValue.setText((Prefs.DEFAULT_BLACKLIST.size() + extraBlacklistCount()) + " 个");
    }

    private int extraBlacklistCount() {
        String extra = prefs.extraBlacklist();
        if (extra == null || extra.trim().isEmpty()) return 0;
        int n = 0;
        for (String p : extra.split("[,\\s]+")) if (!p.trim().isEmpty()) n++;
        return n;
    }

    private View buildBlacklistCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("不看这些应用"));
        TextView body = text("支付宝、云闪付和常见银行应用默认不看（共 " + Prefs.DEFAULT_BLACKLIST.size() + " 个）。你自己加的在下面，可随时删：", 12, pal.textMuted, false);
        body.setPadding(0, dp(6), 0, dp(6));
        card.addView(body);
        blacklistList = new LinearLayout(this);
        blacklistList.setOrientation(LinearLayout.VERTICAL);
        card.addView(blacklistList);
        refreshBlacklist();
        blackEdit = new EditText(this);
        blackEdit.setHint("填要屏蔽的应用包名，如 com.example.app");
        blackEdit.setTextSize(13);
        blackEdit.setSingleLine(true);
        blackEdit.setBackground(sticker(pal.accentSoft, 12, pal.accentSoft));
        blackEdit.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams belp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        belp.topMargin = dp(8);
        blackEdit.setLayoutParams(belp);
        card.addView(blackEdit);
        Button saveBlack = button("＋ 加入不看名单", pal.accent, Color.WHITE);
        saveBlack.setOnClickListener(v -> {
            String pkg = blackEdit.getText().toString().trim();
            if (pkg.isEmpty()) return;
            java.util.List<String> list = extraBlacklistList();
            if (!list.contains(pkg)) list.add(pkg);
            prefs.setExtraBlacklist(String.join(",", list));
            blackEdit.setText("");
            refreshBlacklist();
            Toast.makeText(this, "好，这个应用我不看", Toast.LENGTH_SHORT).show();
        });
        card.addView(saveBlack);
        return card;
    }

    // ---------- 摇一摇 ----------
    private android.hardware.SensorManager shakeSensorManager;
    private android.hardware.Sensor shakeAccelerometer;
    private long lastShakeAt = 0;
    private final android.hardware.SensorEventListener shakeListener =
            new android.hardware.SensorEventListener() {
        @Override
        public void onSensorChanged(android.hardware.SensorEvent event) {
            float x = event.values[0], y = event.values[1], z = event.values[2];
            double g = Math.sqrt(x * x + y * y + z * z) / android.hardware.SensorManager.GRAVITY_EARTH;
            long now = System.currentTimeMillis();
            if (g > 2.3 && now - lastShakeAt > 2500) {
                lastShakeAt = now;
                stageReact(R.drawable.pet_surprise, "晕啦晕啦～别摇我");
                bumpIntimacy();
                touchCompanion("play");
            }
        }
        @Override
        public void onAccuracyChanged(android.hardware.Sensor sensor, int accuracy) {}
    };

    private void startShake() {
        try {
            if (shakeSensorManager == null) {
                shakeSensorManager = (android.hardware.SensorManager) getSystemService(SENSOR_SERVICE);
            }
            if (shakeSensorManager == null || shakeAccelerometer != null) return;
            shakeAccelerometer = shakeSensorManager.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
            if (shakeAccelerometer != null) {
                shakeSensorManager.registerListener(shakeListener, shakeAccelerometer,
                        android.hardware.SensorManager.SENSOR_DELAY_UI);
            }
        } catch (Exception ignored) {}
    }

    private void stopShake() {
        try {
            if (shakeSensorManager != null && shakeAccelerometer != null) {
                shakeSensorManager.unregisterListener(shakeListener);
            }
        } catch (Exception ignored) {}
        shakeAccelerometer = null;
    }

    @Override
    protected void onResume() {
        super.onResume();
        startShake();
        refreshStatus();
        pollChat();
        handler.removeCallbacks(statusTicker);
        handler.postDelayed(statusTicker, 3000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(statusTicker);
        stopShake();
    }

    private java.util.List<String> extraBlacklistList() {
        java.util.List<String> list = new java.util.ArrayList<>();
        String extra = prefs.extraBlacklist();
        if (!extra.isEmpty()) {
            for (String p : extra.split("[,\\s]+")) {
                if (!p.trim().isEmpty()) list.add(p.trim());
            }
        }
        return list;
    }

    private void refreshBlacklist() {
        if (blacklistList == null) return;
        blacklistList.removeAllViews();
        java.util.List<String> list = extraBlacklistList();
        if (list.isEmpty()) {
            blacklistList.addView(text("（还没有自己加的）", 12, pal.inkFaint, false));
            return;
        }
        for (String pkg : list) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(sticker(pal.accentSoft, 12, pal.accentSoft));
            row.setPadding(dp(12), dp(6), dp(6), dp(6));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(6);
            row.setLayoutParams(rlp);
            row.addView(text(pkg, 12, pal.inkMuted, false), new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            Button del = new Button(this);
            del.setText("删除");
            del.setTextSize(12);
            del.setTextColor(pal.accent);
            del.setBackground(sticker(pal.accentSoft, 10, pal.rule));
            del.setOnClickListener(v -> {
                java.util.List<String> cur = extraBlacklistList();
                cur.remove(pkg);
                prefs.setExtraBlacklist(String.join(",", cur));
                refreshBlacklist();
            });
            row.addView(del);
            blacklistList.addView(row);
        }
    }

    private void requestBatteryWhitelist() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
                Toast.makeText(this, "已经在电池白名单里啦", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception ignored) {
                Toast.makeText(this, "请手动去 设置→电池→后台耗电管理 放行小宠物", Toast.LENGTH_LONG).show();
            }
        }
    }

    private String modeShort(String mode) {
        switch (mode) {
            case "quiet": return "安静";
            case "roast": return "吐槽";
            case "together": return "一起看";
            case "daily":
            default: return "日常";
        }
    }

    private final Runnable statusTicker = new Runnable() {
        @Override public void run() {
            refreshStatus();
            if ("home".equals(currentTab)) pollChat();
            handler.postDelayed(this, 3000);
        }
    };

    private void setChip(String key, String label, boolean ok) {
        TextView value = statusChips.get(key);
        if (value == null) return;
        value.setText(label);
        value.setTextColor(ok ? pal.ink : pal.inkFaint);
    }

    private void refreshStatus() {
        if (stageLine == null) return;
        boolean paired = !prefs.token().isEmpty();
        boolean running = PetService.isRunning();
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean whitelisted = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        boolean paused = prefs.paused();
        boolean muted = System.currentTimeMillis() < prefs.mutedUntil();
        boolean night = prefs.isNightQuietNow();

        setChip("pair", paired ? "已配对" : "未配对", paired);
        setChip("a11y", running ? "已开启" : "未开启", running);
        setChip("battery", whitelisted ? "已加入" : "未加入", whitelisted);
        setChip("mode", "🎀 " + modeShort(prefs.mode()) + "档", true);
        setChip("watch", paused ? "已暂停" : "陪看中", !paused);
        long muteLeft = prefs.mutedUntil() - System.currentTimeMillis();
        setChip("mute", muted ? "静音" + (muteLeft / 60000 + 1) + "分" : "没静音", !muted);

        for (java.util.Map.Entry<String, TextView> e : modeMarks.entrySet()) {
            e.getValue().setText(e.getKey().equals(prefs.mode()) ? "✓" : "");
        }

        setPetSprite(paused || muted || night ? R.drawable.pet_sleep : R.drawable.pet_idle);
        String line;
        if (!paired) line = "先去设置页配对，我才能陪你呀";
        else if (!running) line = "无障碍还没开，我出不来…";
        else if (paused) line = "休息中，邪王真眼先闭一会儿";
        else if (muted) line = "安静中，我乖乖陪着不说话 🌙";
        else if (night) line = "夜深了，我小声陪你 🌙";
        else if (prefs.recordOnly()) line = "只记不说，我安静盯着呢";
        else line = "邪王真眼盯着你呢，回到桌面我陪你";
        stageLine.setText(line);
        if (statusCapsule != null) {
            String status = !paired ? "等你配对"
                    : !running ? "出不来"
                    : paused ? "休息中"
                    : muted ? "安静中"
                    : night ? "小声陪你"
                    : prefs.recordOnly() ? "只记不说"
                    : moodStatus();
            // 参考实现：名字深色、状态灰色（用 Span 分别上色）
            android.text.SpannableString ss = new android.text.SpannableString("Muse · " + status);
            ss.setSpan(new android.text.style.ForegroundColorSpan(pal.textStrong), 0, 4, 0);
            ss.setSpan(new android.text.style.ForegroundColorSpan(pal.textMuted), 4, ss.length(), 0);
            statusCapsule.setText(ss);
        }
        if (greetingLine != null) greetingLine.setText(greetingText());

        if (guideBar != null) {
            if (!paired) {
                guideBar.setText("💜 还没配对，点我去「她」页配对");
                guideBar.setVisibility(View.VISIBLE);
            } else if (!running) {
                guideBar.setText("👁 无障碍还没开，点我去「她」页开启，我才能陪看");
                guideBar.setVisibility(View.VISIBLE);
            } else {
                guideBar.setVisibility(View.GONE);
            }
        }
        if (chatInput != null) {
            chatInput.setHint(paired ? "和 Muse 说点什么" : "配对后就能和 Muse 说话啦");
        }
        PetWidget.updateAll(this);
        fetchStats(paired);
    }

    private void fetchStats(boolean paired) {
        if (statsLine == null) return;
        if (!paired) { statsLine.setText("配对后这里会显示最近观测和今日发言次数"); return; }
        long now = System.currentTimeMillis();
        if (now - lastStatsFetchAt < 30_000) return;
        lastStatsFetchAt = now;
        new Thread(() -> {
            try {
                JSONObject res = Api.getJson("/stats", prefs.token());
                long lastFrame = res.optLong("last_frame_at", 0);
                JSONObject today = res.optJSONObject("stats_today");
                int frames = today == null ? 0 : today.optInt("frames", 0);
                int replies = today == null ? 0 : today.optInt("replies", 0);
                String when;
                if (lastFrame <= 0) when = "还没观测过";
                else {
                    long mins = (System.currentTimeMillis() - lastFrame) / 60000;
                    when = mins < 1 ? "刚刚观测过" : mins < 60 ? mins + " 分钟前观测" : (mins / 60) + " 小时前观测";
                }
                String txt = "👁 " + when + " · 今日看屏 " + frames + " 次 · 今日发言 " + replies + " 次";
                handler.post(() -> { if (statsLine != null) statsLine.setText(txt); });
            } catch (Exception e) {
                handler.post(() -> { if (statsLine != null) statsLine.setText("观测记录暂时联系不上 Muse"); });
            }
        }).start();
    }

    private void refreshSizeChips() {
        refreshSizeValue();
        for (java.util.Map.Entry<Integer, Button> e : sizeChips.entrySet()) {
            boolean sel = prefs.petSize() == e.getKey();
            e.getValue().setBackground(sticker(sel ? pal.accent : pal.accentSoft, 12, pal.rule));
            e.getValue().setTextColor(sel ? Color.WHITE : pal.inkMuted);
        }
    }

    private void updateLongtermUi() {
        if (longtermBtn == null) return;
        boolean paired = !prefs.token().isEmpty();
        longtermBtn.setText(paired ? "留一把 / 换一把长期钥匙" : "用长期钥匙回来");
        if (!paired) {
            longtermStatus.setText("已经留过钥匙的话，输入长期配对码就能直接回来；还没留过，先点上面「和 Muse 配对」再留。");
            return;
        }
        new Thread(() -> {
            try {
                JSONObject st = Api.getJson("/pair/longterm/status", prefs.token());
                boolean set = st.optBoolean("set");
                handler.post(() -> longtermStatus.setText(set
                        ? "长期钥匙已经留好啦 💜 换手机/重装时输入它就能回来；想换一把就在下面输入新码。"
                        : "还没留长期钥匙。在下面设一个长期配对码，换手机/重装输入就能回来，不用再反复配对。"));
            } catch (Exception ignored) {}
        }).start();
    }

    private void longtermAction() {
        String code = longtermInput.getText().toString().trim();
        if (code.length() < 8) {
            Toast.makeText(this, "长期配对码至少8位，字母+数字混合", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean paired = !prefs.token().isEmpty();
        longtermBtn.setEnabled(false);
        new Thread(() -> {
            try {
                JSONObject req = new JSONObject();
                req.put("code", code);
                if (paired) {
                    Api.postJsonChecked("/pair/longterm/set", req, prefs.token());
                    handler.post(() -> {
                        longtermInput.setText("");
                        Toast.makeText(this, "长期钥匙留好啦 💜", Toast.LENGTH_SHORT).show();
                        updateLongtermUi();
                    });
                } else {
                    req.put("device_name", Build.MODEL == null ? "Android" : Build.MODEL);
                    JSONObject res = Api.postJsonChecked("/pair/longterm", req, "");
                    prefs.setToken(res.getString("token"));
                    handler.post(() -> {
                        longtermInput.setText("");
                        codeView.setVisibility(View.VISIBLE);
                        codeView.setText("用长期钥匙回来啦，我来陪你了 💜");
                        refreshStatus();
                        pollChat();
                        Api.postState(prefs, PetService.isRunning());
                        updateLongtermUi();
                    });
                }
            } catch (Exception e) {
                handler.post(() -> Toast.makeText(this,
                        paired ? "没留成，检查码格式（至少8位字母+数字）和网络"
                               : "钥匙不对或还没留过，检查一下再试",
                        Toast.LENGTH_LONG).show());
            }
            handler.post(() -> longtermBtn.setEnabled(true));
        }).start();
    }

    private void startPairing() {
        if (pairing) return;
        pairing = true;
        codeView.setVisibility(View.VISIBLE);
        codeView.setText("正在生成配对码…");
        new Thread(() -> {
            try {
                JSONObject req = new JSONObject();
                req.put("device_name", Build.MODEL == null ? "Android" : Build.MODEL);
                JSONObject res = Api.postJson("/pair/request", req, "");
                String requestId = res.getString("request_id");
                String code = res.getString("code");
                handler.post(() -> codeView.setText("配对码：" + code + "\n把这个码告诉 Muse"));
                long deadline = System.currentTimeMillis() + 10 * 60_000;
                while (System.currentTimeMillis() < deadline) {
                    Thread.sleep(3000);
                    JSONObject st = Api.getJson("/pair/status?request_id=" + requestId, "");
                    String status = st.optString("status");
                    if ("approved".equals(status)) {
                        prefs.setToken(st.getString("token"));
                        handler.post(() -> {
                            codeView.setText("配对成功，我来陪你了 💜");
                            refreshStatus();
                            updateLongtermUi();
                            pollChat();
                            Api.postState(prefs, PetService.isRunning());
                        });
                        pairing = false;
                        return;
                    }
                    if ("expired".equals(status)) break;
                }
                handler.post(() -> codeView.setText("配对码过期了，再点一次重新生成"));
            } catch (Exception e) {
                handler.post(() -> codeView.setText("连不上 Muse，检查网络后再试"));
            }
            pairing = false;
        }).start();
    }
}
