package com.luo.musepet;

/**
 * 尺寸令牌：页面、卡片、按钮、分段控件、页签的 dp / sp 统一收在这里。
 * 纯常量，不依赖 Android，可以直接单测；改一处就能整站换一套尺径。
 *
 * 约定：
 * - DP_* / 其它 dp 令牌是「dp 数值」，调用处仍需用 dp() 换算成像素；
 * - SP_* 是「sp 数值」，直接传给 setTextSize；
 * - 命名用「部件_属性」，例如 CARD_PAD_H = 卡片内边距（横向）。
 */
public final class Dimens {
    private Dimens() {}

    // ---------- 页面 ----------
    public static final int PAGE_PAD_H = 16;       // 页面左右边距
    public static final int PAGE_PAD_TOP = 16;     // 页面顶部留白
    public static final int PAGE_PAD_BOTTOM = 24;  // 页面底部留白（滚动到底时）
    public static final int PAGE_TITLE_SP = 26;    // 页面大标题
    public static final int PAGE_SUB_SP = 14;      // 标题下的说明行

    // ---------- 卡片 ----------
    public static final int CARD_RX = 14;          // 卡片圆角
    public static final int CARD_PAD_H = 16;       // 卡片内边距（横向）
    public static final int CARD_PAD_V = 14;       // 卡片内边距（纵向）
    public static final int CARD_GAP = 14;         // 卡片之间的间距

    // ---------- 分组标题 ----------
    public static final int GROUP_GAP_TOP = 16;    // 分组标题与上方内容的距离
    public static final int GROUP_SP = 15;         // 卡外分组小标题
    public static final int SECTION_SP = 15;       // 卡内小标题

    // ---------- 按钮 ----------
    public static final int BTN_RX = 12;           // 主按钮圆角
    public static final int BTN_MIN_H = 40;        // 主按钮最小高度
    public static final int BTN_PAD_H = 12;        // 主按钮左右内边距
    public static final int BTN_PAD_V = 6;         // 主按钮上下内边距
    public static final int BTN_GAP_TOP = 8;       // 按钮与上方内容的距离

    // ---------- 分段控件 ----------
    public static final int SEG_RX = 22;           // 外层胶囊圆角
    public static final int SEG_H = 44;            // 控件高度
    public static final int SEG_PAD = 4;           // 外层内边距
    public static final int SEG_THUMB_RX = 18;     // 选中块圆角

    // ---------- 页签 ----------
    public static final int TAB_BAR_PAD_H = 10;     // 页签栏左右内边距
    public static final int TAB_BAR_PAD_TOP = 6;    // 页签栏上内边距
    public static final int TAB_BAR_PAD_BOTTOM = 8; // 页签栏下内边距
    public static final int TAB_MARK_W = 54;       // 选中胶囊宽
    public static final int TAB_MARK_H = 28;       // 选中胶囊高
    public static final int TAB_MARK_TOP = 2;      // 胶囊相对页签顶部的偏移
    public static final int TAB_ICON = 24;         // 图标边长
    public static final int TAB_ICON_W = 56;       // 图标容器宽
    public static final int TAB_ICON_H = 32;       // 图标容器高
    public static final int TAB_LABEL_SP = 12;     // 页签文字

    // ---------- 聊天：抽屉与底部输入区 ----------
    public static final int CHAT_DRAWER_RX = 24;        // 抽屉上圆角
    public static final int CHAT_DRAWER_PAD_H = 16;     // 抽屉左右内边距
    public static final int CHAT_DRAWER_PAD_TOP = 8;
    public static final int CHAT_DRAWER_PAD_BOTTOM = 6;
    public static final int CHAT_HANDLE_W = 44;         // 抽屉把手宽
    public static final int CHAT_HANDLE_H = 5;          // 抽屉把手高
    public static final int CHAT_HANDLE_RX = 3;
    public static final int CHAT_TITLE_SP = 15;         // 「聊天记录」
    public static final int CHAT_ACTION_SP = 13;        // 展开 / 收起
    public static final int CHAT_ACTION_PAD_L = 10;
    public static final int CHAT_ACTION_PAD_V = 6;
    public static final int CHAT_ACTION_PAD_R = 4;
    public static final int CHAT_SEARCH_SP = 12;        // 搜索框文字
    public static final int CHAT_SEARCH_RX = 14;
    public static final int CHAT_SEARCH_PAD_H = 10;
    public static final int CHAT_SEARCH_PAD_V = 6;
    public static final int CHAT_BOTTOM_PAD_H = 16;     // 底部区左右内边距
    public static final int CHAT_BOTTOM_PAD_TOP = 6;
    public static final int CHAT_BOTTOM_PAD_BOTTOM = 10;
    public static final int CHAT_BOTTOM_RESERVE = 118;  // 抽屉避开底部输入区的高度
    public static final int CHAT_GUIDE_RX = 14;         // 引导条圆角
    public static final int CHAT_GUIDE_PAD_H = 10;
    public static final int CHAT_GUIDE_PAD_V = 7;
    public static final int CHAT_GUIDE_GAP = 8;
    public static final int CHAT_GUIDE_SP = 13;
    public static final int CHAT_GREETING_SP = 17;      // 她说的那句话
    public static final int CHAT_INPUT_RX = 27;         // 输入胶囊圆角
    public static final int CHAT_INPUT_MIN_H = 54;      // 输入胶囊最小高度
    public static final int CHAT_INPUT_PAD_L = 18;      // 输入胶囊左内边距
    public static final int CHAT_INPUT_PAD_V = 6;       // 输入胶囊上下内边距
    public static final int CHAT_INPUT_SP = 16;         // 输入框文字
    public static final int CHAT_MIC_SIZE = 42;         // 语音/发送圆
    public static final int CHAT_MIC_ICON = 22;

    // ---------- 聊天气泡（对齐原型：大圆角、宽内边距、更宽的换行） ----------
    public static final int BUBBLE_RX = 18;             // 气泡圆角
    public static final int BUBBLE_PAD_H = 14;          // 气泡左右内边距
    public static final int BUBBLE_PAD_V = 10;          // 气泡上下内边距
    public static final int BUBBLE_TEXT_SP = 15;        // 气泡文字
    public static final int BUBBLE_MAX_W = 280;         // 气泡最大宽度
    public static final int BUBBLE_PLAIN_TEXT_SP = 15;  // 纯文字样式
    public static final int BUBBLE_PLAIN_MAX_W = 320;
    public static final int BUBBLE_ROW_GAP = 8;         // 相邻消息间距
    public static final int BUBBLE_AVATAR_W = 30;       // 对话头像宽
    public static final int BUBBLE_AVATAR_H = 38;       // 对话头像高
    public static final int BUBBLE_AVATAR_GAP = 6;      // 头像与气泡间距
    public static final int BUBBLE_TIME_SP = 10;        // 时间与状态小字

    // ---------- 舞台玻璃球 ----------
    public static final int GLASS_BALL_SIZE = 72;       // 球直径
    public static final int GLASS_BALL_PET = 52;        // 球里的小人
    public static final int GLASS_BALL_STROKE = 2;      // 球描边
    public static final int GLASS_BALL_LIFT = 36;       // 球跨在抽屉上沿时抬起的高度
    public static final int GLASS_BALL_MIN_TOP = 52;    // 球距顶的最小距离

    // ---------- 悬浮层：小人 ----------
    public static final int PET_H_S = 72;               // 小人高度（小）
    public static final int PET_H_M = 88;               // 小人高度（中）
    public static final int PET_H_L = 104;              // 小人高度（大）
    public static final int PET_W_EXTRA = 12;           // 窗口比图片宽出的余量
    public static final int PET_H_EXTRA = 16;           // 窗口比图片高出的余量
    public static final int PET_ELEVATION = 8;
    public static final int PET_DOT_SIZE = 13;          // 右上状态点
    public static final int PET_DOT_STROKE = 2;

    // ---------- 悬浮层：气泡 ----------
    public static final int OV_BUBBLE_RX = 22;          // 气泡圆角（原型 20–22）
    public static final int OV_BUBBLE_PAD_H = 16;       // 气泡左右内边距
    public static final int OV_BUBBLE_PAD_V = 13;       // 气泡上下内边距
    public static final int OV_BUBBLE_SP = 15;          // 气泡文字
    public static final int OV_BUBBLE_W_PCT = 72;       // 气泡宽度占屏宽的百分比
    public static final int OV_BUBBLE_GAP = 8;          // 多条气泡堆叠间距
    public static final int OV_TAIL_SIZE = 12;          // 小尾巴边长
    public static final int OV_TAIL_INSET = 30;         // 尾巴离边的距离

    // ---------- 悬浮层：回复栏 ----------
    public static final int OV_BAR_H = 52;              // 通栏胶囊高度
    public static final int OV_BAR_RX = 26;             // 胶囊圆角
    public static final int OV_BAR_PAD_L = 8;
    public static final int OV_BAR_PAD_V = 6;
    public static final int OV_BAR_GAP = 10;            // 气泡与回复栏间距
    public static final int OV_BAR_ICON = 24;           // 左「去小屋」图标
    public static final int OV_BAR_HOME_W = 42;
    public static final int OV_BAR_HOME_H = 40;
    public static final int OV_MIC_SIZE = 40;           // 右麦克风/发送圆
    public static final int OV_MIC_ICON = 22;
    public static final int OV_REPLY_SP = 15;           // 回复栏占位文字

    // ---------- 悬浮层：扇形菜单 ----------
    public static final int MENU_CIRCLE = 56;           // 圆钮直径
    public static final int MENU_ICON = 24;             // 钮内图标
    public static final int MENU_ELEVATION = 5;
    public static final int MENU_LABEL_W = 84;          // 标签盒子宽
    public static final int MENU_LABEL_H = 26;
    public static final int MENU_LABEL_SP = 14;         // 标签文字
    public static final int MENU_ARC_R0 = 152;          // 弧半径起点（装不下逐档缩小）
    public static final int MENU_GAP = 92;              // 相邻钮的目标中心距
    public static final int MENU_LABEL_OFFSET = 50;     // 标签相对圆心的外推距离
    public static final int MENU_SAFE_L = 8;            // 安全区（留出状态栏/导航条）
    public static final int MENU_SAFE_T = 36;
    public static final int MENU_SAFE_R = 8;
    public static final int MENU_SAFE_B = 28;

    // ---------- 图标 ----------
    public static final float ICON_STROKE_DP = 1.7f;    // 统一线宽（dp），onDraw 里换算成 24 单位
    public static final float ICON_DOT_R = 1.2f;        // 细节圆点半径（24 单位网格）
    public static final int ICON_ROW = 22;              // 设置行图标边长

    // ---------- 「她」页快捷区 ----------
    public static final int QUICK_SIZE = 54;            // 圆形交互钮直径
    public static final int QUICK_ICON = 22;            // 钮内图标
    public static final int QUICK_GAP = 6;              // 钮与钮的间距
    public static final int QUICK_LABEL_SP = 11;        // 钮下标签
    public static final int QUICK_LABEL_GAP = 8;        // 圆与标签的间距
    public static final int HEAD_ACT = 38;              // 页头「隐藏一会」圆钮直径
}
