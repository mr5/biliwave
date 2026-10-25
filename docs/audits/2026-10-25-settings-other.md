# 设置审计：弹幕、存储、关于、设备信息

日期：2026-10-25。方法：只读追踪生产源码与真实调用链；未构建、未运行设备、未提交。以下“生效”仅代表源码闭环成立，不代表已通过设备验收。路径均相对项目根目录。

## 判定摘要

- 弹幕页 12 个可交互条目对应 9 个持久化字段，全部有真实渲染消费链；“自动防遮挡”受点播蒙版可用性限制。全局页是下次播放器初始化的默认值，播放器内调整则即时应用并覆盖同一默认值。
- 存储页的两个偏好有消费端，但运行中的图片缓存容量不会随偏好变化重建，存在明显生效时机缺口。手动清理仅覆盖两个磁盘目录，“全部缓存”语义偏大。
- 关于与设备信息都是信息/操作页，无用户偏好写入。默认私有发布配置下，“检查更新”实际提供发布页面与二维码，不能在应用内检查最新版本。
- 本范围未发现完全无消费端的可编辑偏好；不应把有条件功能判成无效设置，也不应把 Prefs 声明当作生效证据。

## 弹幕逐项证据

缩写：`S` = `app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/settings/content/DanmakuSetting.kt`；`VM` = `app/src/main/kotlin/dev/frost819/newbv/app/viewmodel/player/DanmakuViewModel.kt`；`E` = `danmaku-engine/src/main/java/com/kuaishou/akdanmaku/`。这些缩写只用于本节。

公共入口链：`app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/settings/SettingsScreen.kt:83` → S。点播/直播进入均由 `app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/player/PlayerScreens.kt:67`、`:135` 调 `VM.init()`；VM:143 → :147 → :582 → :587 读取偏好并调用 :600 初始化配置，:634 真正交给引擎。全局页 :42 明确告知“下次进入播放器生效”。

| 条目 | 写入 | 真正消费链与结论 |
|---|---|---|
| 启用弹幕 | S:49 → Prefs.defaultDanmakuEnabled | VM:589 → `danmaku/src/main/kotlin/dev/frost819/newbv/danmaku/config/DanmakuState.kt:37` 的 visible / :41 effectiveTypes；`app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/player/VideoPlayerScreen.kt:379` 控制图层透明度，直播 `LivePlayerScreen.kt:106` 控制是否绘制；生效，保留类型选择。 |
| 允许重叠 | S:59 → defaultDanmakuAllowOverlap | VM:596、:631 → E/layout/retainer/AkTopRetainer.kt:80 及 BottomRetainer.kt:286 决定拥挤时布局/碰撞；生效，主要在拥挤时观察到。 |
| 粗体 | S:68 → defaultDanmakuBold | VM:595、:630 → E/render/SimpleRenderer.kt:108 切粗体 Typeface；E/ecs/system/DanmakuSystem.kt:61 触发刷新；生效。 |
| 字体大小 | S:139 → defaultDanmakuScale | VM:590、:626 → E/render/SimpleRenderer.kt:107 实际 textSize 乘比例；生效，五档值见 `data/src/main/kotlin/dev/frost819/newbv/data/datastore/DanmakuPreferences.kt:6`。 |
| 透明度 | S:161 → defaultDanmakuOpacity | VM:591 → DanmakuState.kt:60 → VideoPlayerScreen.kt:379 / LivePlayerScreen.kt:111 的 alpha；生效，0% 时内容不可见。 |
| 显示范围 | S:165 → defaultDanmakuArea | VM:592、:627 → E/ecs/system/layout/LayoutSystem.kt:81 调 layouter.updateScreenPart；生效，描述为滚动弹幕顶部范围。 |
| 屏蔽顶部固定弹幕 | S:91 → S:37–39 → defaultDanmakuTypes | VM:597、:607–620 将未选择的 Top 映射到 CENTER_TOP 过滤器；E/ecs/system/DataSystem.kt:126–128 执行 filterData，E/ecs/system/layout/LayoutSystem.kt:95 排除 filtered；生效。 |
| 屏蔽底部固定弹幕 | S:97 → S:37–39 → defaultDanmakuTypes | 同上，VM:617 映射 CENTER_BOTTOM；生效，独立于主开关。 |
| 自动防遮挡 | S:106 → defaultDanmakuMask | VM:594；VideoPlayerScreen.kt:203 根据 maskEnabled 与蒙版存在性查找对应时刻帧，:380 将帧传给 danmakuMask；`danmaku/src/main/kotlin/dev/frost819/newbv/danmaku/util/MaskModifiers.kt:151–160` 在非空帧时分发真实蒙版绘制；有条件生效，只在点播有可用蒙版时，直播绘制链 LivePlayerScreen.kt:106–113 没有蒙版 modifier。 |
| 屏蔽滚动弹幕 | S:114 → S:37–39 → defaultDanmakuTypes | VM:615 映射 ROLLING，随后上述引擎过滤执行；生效。 |
| 大小精调 | S:169 → defaultDanmakuScale | 与字体大小共用同一值及渲染链；生效，非独立设置。 |
| 弹幕滚动速度 | S:173 → defaultDanmakuSpeedFactor | VM:593、:629 → E/ui/DanmakuPlayer.kt:402–407 更新速度因子，E/DanmakuConfig.kt:133 按因子计算滚动时长，E/layout/locator/RollingLocator.kt:44 按 rollingDurationMs 计算实际位置；生效，与视频倍速分开。 |

取值边界实际由 `data/src/main/kotlin/dev/frost819/newbv/data/datastore/DanmakuPreferences.kt:9–18` 控制：缩放 0.5–4、透明度 0–1、范围 0.1–1、速度 0.2–5；不是无限加减。类型操作由同文件 :26–35 维护 All 标记。

## 播放器重复入口与语义

真实活动面板是 `app/src/main/kotlin/dev/frost819/newbv/app/ui/component/player/menu/MenuController.kt:61` 的 PlayerSettingsPopup，动作在 :77–86 接线；`VideoPlayerController.kt:759–776` 转为 DanmakuSettingAction，`VideoPlayerScreen.kt:339` 交给 VM.updateDanmakuState。VM:545 更新 StateFlow，:547–577 更新引擎并持久化，因此播放器面板并非仅本次临时值。直播也由 `LivePlayerScreen.kt:96` 交给同一 VM。

- PlayerSettingsPopup.kt:258–277 提供主开关、样式、屏蔽、防遮挡、范围、精调、速度；:327–332 的“高级弹幕”再次链接同一 CustomSize / Opacity / DanmakuSpeed / Area 页面。是同值重复入口，没有第二套状态，但“速度/弹幕滚动速度”“区域/显示范围”命名不一致。建议合并高级入口或显式作为快捷入口。
- 全局页“字体大小”与“大小精调”都写 defaultDanmakuScale（S:139、:169），预设与细调语义成立；自定义值显示“自定义 · 百分比”（S:73），无覆盖问题。
- 全局页把“显示范围”放在“屏蔽”下（S:81–85），播放器弹幕主页也有范围；“屏蔽滚动弹幕”却位于“更多弹幕设置”（S:109–114），与顶部/底部屏蔽分类分裂。建议三个类型放同一屏蔽组，范围独立布局组。
- `app/src/main/kotlin/dev/frost819/newbv/app/ui/component/player/menu/DanmakuMenu.kt:37` 的 DanmakuMenuList 只有声明，无生产调用命中；不能把其旧三层菜单当作活动入口证据。
- 私有发布/系统能力等不是重复设置；全局与播放器入口合理共享默认值，但播放器面板应补“即时应用并保存为默认”说明，避免误认为仅当前视频。

## 存储逐项证据与缺口

路径 `app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/settings/content/StorageSetting.kt`：

| 条目 | 写入或动作 | 消费链与结论 |
|---|---|---|
| 缓存上限 | :156 → Prefs.cacheThreshold，:159 立即 checkCache | `app/src/main/kotlin/dev/frost819/newbv/app/util/CacheManager.kt:28` 动态读最新值，:61–70 在开启自动清理且超限时清到 80%；`app/src/main/kotlin/dev/frost819/newbv/app/BVApplication.kt:134–145` 用启动快照设置 Coil maxSizeBytes。有效但有时机限制，0 不限制。 |
| 自动清空缓存 | :104 → Prefs.cacheAutoClean | CacheManager.kt:29、:62 控制手动阈值检查；BVApplication.kt:134 控制启动时 Coil 容量。有效但运行中 Coil 容量不会随开关变化。 |
| 清理缓存 | :125 → cacheManager.clearAll | CacheManager.kt:36–41 仅纳入 cacheDir/image_cache、cacheDir/update_downloader；:48–51 删除内容。动作真实执行，但不覆盖 Coil 内存缓存/其他 cacheDir 文件，删除失败未在 UI 提示。 |
| 清理日志 | :140 → filesDir/CrashHandler.LOG_DIR.deleteRecursively | 删除真实日志目录，随后 :141 刷新大小。生效；删除失败返回值被忽略，不显示错误。 |

确认的行为缺口：Coil 的 DiskCache 在 BVApplication.kt:139–156 仅构建一次，没有 Prefs 订阅/重建。运行中从 50MB 改为无限制或关闭自动清理，旧 Coil 仍可能按 50MB 淘汰；从无限制调小阈值，StorageSetting.kt:159 只执行一次目录清理，后续图片写入仍沿用旧大容量。`rg checkCache` 的生产调用只有启动（BVApplication.kt:161）、改阈值（StorageSetting.kt:159）和更新包完成（UpdateDialog.kt:183），没有每次图片写入后读取最新设置的调用。建议文案标注图片缓存容量重启生效，或实现安全重配置。开关从关变开也不立即 checkCache。

“清理缓存”建议明确为“清理图片与更新包磁盘缓存”；“自动清空缓存”实际是按阈值淘汰到 80%，建议改“超限自动清理”。日志可归“日志管理”，不是图片缓存子类型。默认 Prefs.cacheThreshold 为 0（data/src/main/kotlin/dev/frost819/newbv/data/datastore/Prefs.kt:530），与 PRD.md:1406 的默认 500MB 文档不同，属产品文档漂移。

## 关于逐项证据

`app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/settings/content/AboutSetting.kt:48` 显示 BuildConfig.VERSION_NAME，无写入；:33–42 仅在非私有配置下调用 GithubApi.getLatestBuild 获取最新标签，网络失败显示 Error。

“检查更新” :60 打开 UpdateDialog（:64）。真实实现 `app/src/main/kotlin/dev/frost819/newbv/app/ui/component/settings/UpdateDialog.kt:72–74`：私有配置直接改走 PrivateReleaseDialog；:394 生成发布页二维码，:402 ACTION_VIEW 打开发布页，:424 要求账号有仓库权限。因此私有配置是“前往发布页查看”，不是自动检测、下载或安装。默认配置 `app/build.gradle.kts:51–57` 的 privateReleaseRepository 为 true；这是当前默认行为，不能只按公开更新分支判定已实现应用内自动检查。

公开配置下 UpdateDialog.kt:104–109 拉版本并筛选当前构建适用 APK，:172 下载，:183 缓存阈值检查，:184 调安装，:143–149 校验安装权限，:124–136 FileProvider + 系统安装器执行。判定：有条件生效（网络、匹配附件、权限、系统安装器）；无偏好写入。建议私有配置按钮名直接用“查看发布更新”，减少操作预期差。

## 设备信息逐项证据

`app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/settings/content/InfoSetting.kt` 无偏好写入，归诊断信息页合适：厂商 :90、型号/产品 :91、系统/API :92 直接读取 Build；屏幕 :68–83 读取物理显示 mode 并在 :95 展示；SOC :96–98 仅 API≥31 展示；内存 :42–54 经 ActivityManager 读取；存储 :56–66 经外部存储目录 StatFs 读取。数值使用 remember，为页面快照而非实时监控；屏幕显示的是显示器 mode，并非播放器解码输出分辨率，存储并非应用专用目录独占容量。

“编解码信息” :107 调 onOpenMediaCodec；真实上层 SettingsScreen.kt:76–78 绑定回调，SettingsScreens.kt:15 导航 MediaCodecRoute，:24–26 创建页面；MediaCodecScreen.kt:73 调 CodecUtil.parseCodecs 且只过滤 Decoder，然后 :93、:104 展示列表与详情。判定生效（依赖系统可枚举能力），只是诊断显示，不修改播放器解码选择；可将标题统一为“解码器信息”以匹配实际只列 decoder 的内容。

## 本次低风险修正（2026-10-25）

- 已处理：StorageSetting 的“缓存上限”和“自动清空缓存”说明明确图片磁盘缓存容量策略需重启应用生效；上限说明同时保留“修改后按当前自动清理设置立即检查缓存”的提示。只改说明，原有写入与即时检查逻辑未动。
- 已处理：移除 PlayerSettingsPopup 的 All 设置页中重复的“高级弹幕”入口；普通“弹幕”入口及样式、屏蔽、防遮挡、显示范围、大小精调、滚动速度完整保留。
- 仍有限制：Coil 运行中不重建，故容量策略仍需重启；改阈值即时清理仍受自动清理开关与非零上限条件约束。直播控制器通过 danmakuAdvanced 参数使用的既有高级弹幕快捷页保留，未修改直播入口或行为。
- 验证：只读检查限定文件 diff、菜单选项可达性及原有阈值回调；未运行 Gradle、设备测试或提交。前文 file:line 为审计时位置，文案修改后附近行号可能平移。

主任务补充：直播完整设置中重复的“高级弹幕”入口也已移除，保留“弹幕设置”进入统一完整面板；既有高级页代码仅作调用兼容。关于页私有发布入口是既有产品选择，不在本次改为匿名自动下载。
