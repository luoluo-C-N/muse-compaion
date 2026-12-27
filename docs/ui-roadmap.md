# UI 后续方向（现状核查 + 排期）

日期：2026-12-27
基线：main @ `56b948f`（整合 PR #56 #57：暗色玻璃 UI + Live2D 播放器）
核查方式：读 `MainActivity.java` / `PetService.java` / `Themes.java` / `Dimens.java` / `live2d/` 实际文件。

---

## 一、现状（已落地）

| 项 | 状态 | 证据 |
|---|---|---|
| 设计令牌 `Dimens.java` | ✅ 完整 | 页面留白 / 卡片圆角 / 按钮 / 分段控件 / 页签 / 抽屉 / 悬浮层，分段注释齐全 |
| 主题 `Themes.java` | ✅ 10 套 | 浅色 6：奶油粉 / 薄荷 / 樱紫 / 海盐蓝 / 暖杏 / 暮色紫；暗色 4：暮夜紫 / 冷蓝 / 深青 / 炭棕，带 `dark` 标志 |
| 主界面令牌化 | ✅ 基本完成 | `MainActivity` 仅剩 4 处硬编码色：`0xFF7ED6A5`×2（状态绿）、`0xFFFFFFFF`、`0xFF000000` |
| 三级文字色 | ✅ | `ink` / `inkMuted` / `inkFaint` / `rule` |
| 页签滑动胶囊 | ✅ | `tabMark` 220ms 平移 |
| 她页设置页样式 | ✅ | 行 + 图标 + 右箭头 + 弹窗（`showCardDialog`） |
| 开屏动画 | ✅ | `showSplash`：剪影 0.6→1 回弹 + 文字淡入，1.1s |
| 舞台呼吸 | ✅ | `ObjectAnimator` translationY 0 ↔ -3dp 循环 |
| 思考指示 | ✅ | `PetService.thinkingView`：头顶「…」小圆，回复/超时消失 |
| 陪伴状态机 | ✅ | `CompanionState`：心情/精力/亲密度 + 半衰期 + 30s 冷却 |
| 桌面小组件 | ✅ | `PetWidget.java` |

## 二、真实缺口（按优先级）

### P0 · 悬浮层暗色适配（可做，价值最高）

`PetService.java`（82KB，悬浮小人 + 气泡 + 扇形菜单 + 回复栏）里还有 **19 处硬编码浅色**，
暗色主题下这些区域仍是浅色，和主界面割裂。

已核实的具体位置：

| 行 | 硬编码 | 用途 |
|---|---|---|
| 347 | `0xFFFFE3EF` / `0xFFFFC7DC` | 名字胶囊底/描边 |
| 360 | `0xFFB79CED` / `0xFFE7DBFF` | 状态胶囊底/描边 |
| 806 | `0xFFB8B0C9` / `0xFFD9C7E7` / `0xFF7ED6A5` | 状态点（离线/暂停/静音/在线） |
| 836-837 | `0xFFEFE7FF` / `0xFFFFC7DC` / `0xFFD9C7FF` | 胶囊未激活底/描边 |
| 984 | `0xFF4A3A75` | 菜单图标 |
| 1000 | `0xFF4A3A75` | 菜单标签 |
| 1109-1112 | `0xFF333340` + `Color.WHITE` | **气泡正文色 + 气泡底**（最刺眼） |
| 1246 | `0xFF4A3A75` | 回复栏小屋图标 |
| 1261 | `0xFFB8A6C9` / `0xFF333340` | 回复栏占位/正文 |
| 1280 | `0xFF4A3A75` | 麦克风/发送图标 |
| 1285/1301 | `0xFFF1EEF6` | 麦克风圆底 |

`PetService` 已有 `prefs` 字段，且第 981 行已用 `Themes.byKey(prefs.themeKey()).accent`，
说明取主题色的通道是通的，只差把其余 18 处换过去。

> 气泡底 `Color.WHITE` 要换成 `pal.card`；正文 `0xFF333340` 换成 `pal.ink`；
> 麦克风圆底 `0xFFF1EEF6` 换成 `pal.accentSoft`；图标/标签 `0xFF4A3A75` 换成 `pal.ink` 或 `pal.inkMuted`。

### P1 · 文档过期（可做，成本低）

`docs/ui-compare.md` 第 22 行仍写「深色主题 ⛔ 主人已选浅色」，但暗色 4 套已经落地。
第 149 行「深色主题 | ⛔ 主人已选奶油粉浅色」同理。

### P2 · Live2D 舞台（⛔ 外部资产未到，做不了）

结构已在 main，但**跑不起来**：

- `live2d/player/` 有 `index.html` / `app.js` / `src/main.js`，**缺 `live2dcubismcore.min.js`**（Cubism Core 运行时，需 Live2D 官方授权，不能进仓库）。
- `live2d/packs/rikka*/character/` 只有 4 个 json，**缺 `.moc3` 与贴图**。
  `rikka.model3.json` 明确引用 `rikka.moc3` 和 `rikka.1024/texture_00.png`，两者都不在仓库。
- `Live2DPack.check()` 会因 `runtime/` 不全或 `MODEL_MISSING` 直接拒绝。

**结论**：需要主人提供 Cubism Core 运行时授权 + 完整的 `.moc3` 模型包，否则舞台只能继续用 2D 六花。

### P3 · 动画细节打磨（可做，锦上添花）

已有基础（开屏、呼吸、页签、按压、思考指示）。可继续：
- 气泡出现上浮 8dp + 淡入 200ms（`ui-study.md` 第 17 条）
- 扇形菜单逐个 60ms 弹性弹出（第 2 条）
- 喂食小点心动画、点脸/身体不同反应（第 18 条）

---

## 三、排期

1. **P0 悬浮层暗色适配**（本轮做）：`PetService` 19 处 → 令牌；补 `pal()` 取值。
2. **P1 文档同步**：`ui-compare.md` 两行改成「暗色 4 套已落地」。
3. **P3 动画细节**：气泡上浮、扇形菜单弹性。
4. **P2 Live2D**：等主人给资产，暂不动。

## 四、约束（不变）

- 不接第三方「思考」模型；手机只传话，看与想都是 Muse 本人。
- 不复制参考项目代码与素材。
- 只做 Java 编译级验证（`javac` 对 `android.jar`）；观感必须主人真机确认。
- 默认冷蓝暗色（#56 起，老奶油粉/夜景自动迁移），浅色主题仍可手动选择。

---

## 五、液态玻璃（2026-12-27 已做）

按主人的 iOS 26 液态玻璃方向，把材质换成玻璃：

- 新增 `Glass.java`：卡片圆角 24 / 弹窗圆角 28、模糊半径 20dp、白 30% 内发光 1px 边、
  浅色玻璃 alpha ~0xB8 / 暗色 ~0xCC（深色更实）、竖向反光渐变、遮罩 0x66 黑、形变 400ms、按下 0.96。
- `card()` 改成玻璃：半透明反光填充 + 1px 内发光白边。
- 所有弹窗改走 `glassDialog()`（原生 `AlertDialog` 已清零）：
  全屏磨砂遮罩（API 31+ `setBlurBehindRadius` + `FLAG_BLUR_BEHIND`）、
  28 圆角玻璃卡、400ms 形变入场（0.92→1 + 淡入）、点遮罩关闭、强调色主按钮。
- 按钮与设置行加「按下形变」：按下缩 0.96、松开回弹（110ms）。
- 第二轮补齐：色散边（`GlassEdgeDrawable`：青→白→品红渐变描边）、外发光（`Glass.glow` 作为 elevation 阴影色）、
  动态高光（`GlassCardView.dispatchDraw` 画斜向白带，弹窗入场后扫过一次）、
  滚动时模糊 16→24dp（弹窗 ScrollView 滚动进度驱动 `setBlurBehindRadius`，仅跨窗口模糊可用时）。
- 叶喻（实时折射/背景位移）原生 View 仍做不到（要 RenderEffect + 位移贴图），没做。
