# Live2D 角色资源说明

## 这里放了什么

```
live2d/
├── player/                    播放器（运行时 + 源码），随仓库分发
├── packs/
│   ├── rikka/character/       小鸟游六花（带眼罩）
│   └── rikka-plain/character/ 小鸟游六花（无眼罩）
└── tools/make-pack.ps1        把 player 运行时 + character 组装成手机可用的模型包
```

## 版权与使用限制（重要）

- 六花是《中二病也要谈恋爱》的角色，角色形象版权属于原作权利方（京都动画 / 鸟居なごむ 等）。
- 本目录下的 `.moc3`、贴图、physics 为**第三方制作的同人模型**，由仓库作者自行提供，**不附带任何再分发许可**。
- 允许：仓库作者本人个人使用、在本项目内测试与联调。
- 不允许：商业使用、二次分发、二次售卖、随成品应用对外发布。
- 如果这个仓库是公开的，请注意：公开分发同人模型存在版权风险，权利方要求下架时应当立即删除。**建议将本仓库设为私有**，或把这些资源移出仓库、只在本机与私有存储中保留。

## 没有入库的素材

以下模型来自公开资源集合（游戏提取物），版权不属于本项目，全部只在本地保留，不提交：

- Senko（仙狐）
- Fox Hime Zero 系列（mori / ruri）
- LOVE³-LOVE CUBE- 系列（akira / iori / kuroneko / nodoka）

`.gitignore` 已按「只放行六花、其余本地保留」配置。

## 怎么组装成手机可用的包

每个包需要 `runtime/` 和 `character/` 两部分，`runtime/` 来自仓库里的 `live2d/player/`：

```powershell
# 在仓库根目录执行
powershell -File live2d/tools/make-pack.ps1 -ModelDir live2d/packs/rikka -OutDir build/rikka
# 产物：build/rikka/{runtime,character}，推到手机后即可被 Live2DPack 识别
```

推到手机（APK 未开 debuggable 时走外部私有目录）：

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"   # 换成你的 adb 路径
& $adb shell mkdir -p /sdcard/Android/data/com.luo.musepet/files/live2d/packs
& $adb push build/rikka /sdcard/Android/data/com.luo.musepet/files/live2d/packs/rikka
```

## 包的目录约定

```
<包名>/
├── runtime/
│   ├── index.html                  页面骨架（?ui=0 隐藏调试 UI，?model= 指定模型）
│   ├── app.js                      pixi + pixi-live2d-display 打包产物
│   └── live2dcubismcore.min.js     Cubism 4 Core
└── character/
    ├── index.json                  {"schema":1,"name":"展示名","model":"<模型文件名>"}
    ├── <模型>.model3.json          模型入口
    ├── <模型>.moc3                 几何与参数
    ├── <模型>.physics3.json        物理
    ├── <模型>.cdi3.json            参数显示名（可选）
    └── <贴图目录>/texture_00.png   贴图
```

## 换模型

1. 把新的模型文件放进 `live2d/packs/<新包名>/character/`
2. 在 `character/index.json` 里写 `model` 字段指向 `.model3.json`
3. `make-pack.ps1` 组装，推到手机

代码不需要改：`Live2DPack` 只认目录结构和 `index.json`。
