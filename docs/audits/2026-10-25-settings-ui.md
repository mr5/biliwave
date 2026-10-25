# 界面、其他设置与设置分类实现审计（2026-10-25）

审计根目录：`/Users/devin/opt/private/biliwave/newBV`。只读检查生产 Kotlin 调用链，并写本报告；未运行 Gradle、未访问设备、未修改生产文件或提交。下列路径均相对于本根目录。生效表示发现真正渲染、导航或业务调用消费者，不代表设备实测；有条件表示存在范围、生命周期或构建条件。未发现本范围内完全无消费者的持久化入口，但崩溃开关当前进程不同步是实际缺陷。

## 逐项结果：UISetting

入口统一位于 `app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/settings/content/UISetting.kt`（下称 UISetting）。

| 项目 | 结论 | 实际消费者与限制（file:line） |
|---|---|---|
| 导航样式 | 生效 | UISetting:164-170 写入；`app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/main/MainScreen.kt:87` 订阅 appearance，:240/:251 传给主导航；`app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/main/MainNavigation.kt:83` 实际切换侧栏；`app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/settings/SettingsScreen.kt:64-65` 同样切换设置布局。 |
| 启动页 | 有条件 | UISetting:174-184；`app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/main/MainScreen.kt:94-96` 仅在 rememberSaveable 初始化时读取，改变不会立刻切当前主页；`app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/main/MainSection.kt:69-80` 转为业务目的地。若目的地被 Tab 配置隐藏，MainScreen:104 与 MainSection:103-107 回退第一个可见入口（最末固定搜索）。应说明“下次主页初始化生效”和隐藏优先级。 |
| 首页置顶 Tab | 生效，但语义重叠 | UISetting:187-197；MainScreen:97-102 订阅 navigationTabsFlow，MainSection:54-65/:85-101 排列真实主导航。`data/src/main/kotlin/dev/frost819/newbv/data/datastore/Prefs.kt:484-496` 同时重写自定义 Tab 顺序中三个 Home 槽位，`data/src/main/kotlin/dev/frost819/newbv/data/datastore/TabConfiguration.kt:93-100` 不保证目标成为全局第一项，也不取消隐藏。设置文案未揭示这一点。 |
| 个人页置顶 Tab | 有条件 | UISetting:200-210；`app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/personal/PersonalContent.kt:74-80` 用真实偏好决定初选和内部栏目排序，但 remember 快照不观察后续修改。进入全局历史/课程等快捷项还会以 requestedTab 覆盖初选（同文件:71-75）。不等同于全局个人 Tab 排序。 |
| Tab 图标 | 生效 | UISetting:99-104；MainScreen:252 传值；MainNavigation:173-174 实际控制顶部图标和搜索文字，`app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/main/SideMainNavigation.kt:108`/:185 控制侧栏图标；并非所有页面所有图标开关。 |
| 减少动画效果 | 生效（局部范围） | UISetting:105-110；`app/src/main/kotlin/dev/frost819/newbv/app/MainActivity.kt:52-62` → `core/src/main/kotlin/dev/frost819/newbv/core/theme/BVTheme.kt:151` 提供 LocalReduceMotion；`app/src/main/kotlin/dev/frost819/newbv/app/ui/navigation/AppNavHost.kt:63-66` 去除转场，`app/src/main/kotlin/dev/frost819/newbv/app/ui/component/design/BiliControls.kt:91`/:112 与 `app/src/main/kotlin/dev/frost819/newbv/app/ui/component/videocard/SmallVideoCard.kt:135` 取消对应焦点缩放。文案说“减少”准确，不应宣称全局禁用所有动画。 |
| 主题模式 | 生效（主题令牌消费范围） | UISetting:213-223；MainActivity:50-62 实时订阅并映射模式；BVTheme:59-101/:140-146 切换真实颜色。但 `app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/settings/TabConfigurationScreen.kt:140-142`/:320 硬编码深色渐变/白字，独立 Tab 配置页不随浅色主题全面改变。 |
| Tab 配置入口 | 生效 | UISetting:116-121 → `app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/settings/SettingsScreen.kt:68` → `app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/settings/SettingsScreens.kt:17`/:21-22 独立 Native route。细项见下。 |
| 显示视频详情 | 有条件 | UISetting:123-130；`app/src/main/kotlin/dev/frost819/newbv/app/ui/navigation/VideoNavigation.kt:21-49` 在点击时读取并真实导航；推荐卡调用在 `app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/home/RecommendScreen.kt:106-109`。番剧卡优先走 PGC 详情，forceDetail 操作始终详情，所以关闭不意味着全部内容都直放。这个项目控制卡片打开方式，归“播放器界面”不准确。 |
| 常显进度条 | 有条件 | UISetting:132-139；`app/src/main/kotlin/dev/frost819/newbv/app/ui/component/player/VideoPlayerController.kt:163` 初始读取，:573-580 实际绘制迷你进度条（主信息进度条可见时不重复）；:339-341 播放快捷动作也写同一偏好。当前控制器是 remember 快照，其他入口修改不会响应式同步。 |
| 界面缩放 | 生效 | UISetting:141-161 关闭弹窗时提交，:266-277 限制 0.5–5；MainActivity:51/:62 订阅并传入，BVTheme:152 用于 LocalDensity，改变实际 dp 布局。属于全局显示/可访问性，不应放“播放器界面”。弹窗返回也提交，没有取消语义。 |

## 逐项结果：TabConfigurationScreen

| 项目 | 结论 | 实际链路 |
|---|---|---|
| 排序模式 | 生效，页面临时状态 | `app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/settings/TabConfigurationScreen.kt:114`/:153-165 控制交互，不是独立持久化偏好；:206-228 拿起/再次确认保存，:124-134 上下暂存与返回取消。 |
| 15 个入口显隐 | 生效 | 同文件:209-215 写配置，:90-99 订阅/持久化；`data/src/main/kotlin/dev/frost819/newbv/data/datastore/TabConfiguration.kt:12-19` 列出内容8项、个人7项；:63-68 实际变更 hidden。MainScreen:97-104 → MainSection:91-107 渲染可见业务入口。标签/业务映射分别见 TabConfigurationScreen:421-438、MainSection:20-45。隐藏只移除全局入口，不删除个人内部栏目。 |
| 组内排序 | 生效 | TabConfigurationScreen:124-130/:237-246/:287-288；TabConfiguration:72-85 将移动限制在所属组，隐藏项保留位置；MainSection:95-101 投影真实顺序。内容/个人不能跨组，搜索固定保留。 |
| 恢复默认设置 | 生效，但标题范围含糊 | TabConfigurationScreen:299-307 → Prefs:500-505 只移除 tab_configuration，保留启动页、首页置顶、个人页置顶。因此恢复后仍受旧首页置顶派生顺序影响，不是全部导航恢复出厂值。建议标题“恢复 Tab 显隐与排序默认”。 |

## 逐项结果：OtherSetting

入口 `app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/settings/content/OtherSetting.kt`。

| 项目 | 结论 | 实际消费者与限制 |
|---|---|---|
| 接口选择 | 生效，有业务能力边界 | OtherSetting:40-44/:72-81；`app/src/main/kotlin/dev/frost819/newbv/app/viewmodel/home/HomeViewModel.kt:85-89` 映射并在 :161/:241/:332 传给推荐/热门/动态仓库；`app/src/main/kotlin/dev/frost819/newbv/app/viewmodel/player/PlayerViewModel.kt:1574-1576`/:2159 用于播放数据偏好，:606-619 用于播放器初始化的 UA/Referer。搜索、字幕、详情等也有调用点。不能推导全部端点都立即切换；已加载列表不因此自动重载，播放器初始化参数也不会原地刷新。建议文案“优先接口（后续请求生效）”。 |
| 上传崩溃日志 | 有条件；当前进程不同步缺陷（P1） | OtherSetting:46-53 只写 Prefs；`app/src/main/kotlin/dev/frost819/newbv/app/BVApplication.kt:122-126` 仅启动时拷贝到 uploader.enabled 并补传。全生产搜索未发现别的 enabled 同步消费者；`core/src/main/kotlin/dev/frost819/newbv/core/log/CrashUploader.kt:69`/:89 仅判自身 enabled 与 token。因此本进程关闭后仍可能上传，本进程开启后仍不上传，直到重启。`app/src/main/kotlin/dev/frost819/newbv/app/di/NetworkModule.kt:69-71` 注入构建 token；token 空时即使开关开也不会上传。修复应让开关实时更新服务状态，并在关闭后复核排队任务，而非只改文案。 |
| 触发测试崩溃 | 生效，DEBUG 条件 | OtherSetting:56-61 直接抛异常；`core/src/main/kotlin/dev/frost819/newbv/core/log/CrashHandler.kt:167` 调上传器，仍受上述进程开关快照/token 门控。并非“开启后点击就一定上传”。 |
| 查看日志 | 生效，下载受局域网条件约束 | OtherSetting:64-68 → SettingsScreens:16/:29-32；`app/src/main/kotlin/dev/frost819/newbv/app/viewmodel/settings/LogViewerViewModel.kt:46-48` 启动服务扫描日志，:75-82 合并手动/崩溃文件，:104-106 生成下载地址，:119-121 停服；`app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/settings/LogViewerScreen.kt:91` 生成二维码，:145 展示真实文件列表。入口不是占位按钮。 |

## 一级分类与重复/归类问题

1. 两种导航均保留九类真实页面。`SettingsScreen.kt:66-84` 分派播放、界面、其他、存储、设备、关于、字幕、连播、弹幕；:250-258 是 Top 顺序，`SideSettingsNavigation.kt:47-58` 侧栏改为外观、播放、连播、弹幕、字幕、其他、存储、设备、关于。没有发现点击分类却没有内容的分支。
2. 命名不一致：Top 的“界面设置/更多设置”（SettingsScreen:251-252），Side 改“外观设置/其他”（SideSettingsNavigation:161-166），但页标题仍用 category.displayName（SettingsScreen:127）。同一分类在侧栏和标题名称不同。“外观”还容纳启动页、卡片跳转、常显进度条，应统一为“界面与导航”或拆分导航/显示。
3. UISetting:77-121 的导航样式、启动页、置顶、Tab配置应归同一“导航”段；Tab配置目前放外观段，与置顶分散。首页置顶与全局 Tab 排序会写到共同顺序，属于重叠入口，应该合并或明确优先级。个人页置顶与全局个人快捷项排序则作用域不同，不宜删成一个。
4. UISetting:122-148 的“显示视频详情”控制浏览卡片行为，“界面缩放”控制全局；建议移入浏览行为、全局显示。常显进度条可放播放器显示。减少动画与缩放可作为显示/可访问性组。
5. “其他”实际仅有接口与诊断（OtherSetting:39-69），建议明确为“接口与诊断”，把日志上传、查看和调试崩溃放诊断段。不应使用含糊分类掩盖实现范围。
6. 分类状态是 SettingsScreen:100 的 rememberSaveable，Top 点击 :224 与 Side :168-172 只变本地 category；只有设置、Tab配置、编解码、日志注册独立 Native route（SettingsScreens:13-32）。这是 Android Native 实现，不能误套 Web SPA 路由要求；但不支持直接导航到某一级分类。Back 返回总览/分类侧的实现见 SettingsScreen:118-125。焦点经过 Side 分类不切页，确认才切（SideSettingsNavigation:96）；开发计划:670 所述“获焦切换”与当前实现已过时。

## 建议优先顺序

- P1：实时同步崩溃上传开关到 uploader，修复关闭后仍沿用旧状态。
- P2：说明启动页/个人置顶的初始化时机；合并或解释首页置顶与全局排序的重叠；对隐藏启动目标显示提示。
- P2：统一 Top/Side 分类名称，把导航项放一起，把全局缩放和卡片打开方式移出播放器组。
- P2：Tab配置页复用主题颜色，避免浅色模式下页面仍固定深色；缩小“恢复默认设置”文案范围。

验证边界：所有“生效”均为生产调用链静态证据，不将 Prefs getter/setter 或测试名称作为完成证明。未对网络端点可用性、真机视觉、崩溃上传结果作运行时结论。


## 补充：番剧与影视入口首屏重复（已修复，待统一构建验证）

用户复现两入口相同。根因：`MainSection.kt:25` 的 Cinema 原先未传 pgcType（null），而 `PgcContent.kt:102-106` 默认 Anime；番剧入口 `MainSection.kt:28` 显式 Anime。因此首次点影视也加载番剧；从番剧切影视时 requestedType 为 null，`ShortcutTabSelection.kt:28-35` 不消费请求，不会切换数据。并非两个入口只换了标题，实为影视入口缺少真实类型参数。

修复将 Cinema 显式映射 PgcType.Movie；MainScreen.kt:278/:304/:386 已将非空类型用于刷新key与页面请求，不需改共享状态机制。PgcViewModel.kt:75-79 切区并刷新，:129 请求捕获的 requestType，:169-176 清空旧状态和游标；PgcRepository.kt:35-50 已把 Anime/GuoChuang 送入 V3 name=anime/guochuang，Movie/Tv/Documentary/Variety 送入独立 Feed name=movie 等，轮播图在 :23-25 也传类型，未发现底层统一硬编码番剧。影视页仍保留六个内部类别，入口默认电影；番剧入口默认番剧。

增加三层现有测试：MainSectionTest 验证影视启动偏好与番剧类型不同；MainShortcutNavigationTest 验证共享PGC槽内影视→番剧→影视以及本地切纪录片后重新确认影视；PgcViewModelTest 验证 Movie↔Anime 真正请求各自 Feed/轮播并替换内容。按协调要求未运行 Gradle或设备，执行结果由统一验证报告补充。此段生产修复是用户追加授权，前述初次审计仍为只读检查。

## 主任务后续修正

- 上传器通过 Hilt 注入实时授权读取器，每次崩溃上传、补传和发出下一条请求前读取当前 Prefs；移除 Application 启动快照。关闭设置会阻止后续请求，不声称能撤回已发送请求。无服务 token 的构建不再展示可开启的上传开关。本轮不发真实崩溃日志。
- Top/Side 分类统一为“界面与导航”“接口与诊断”；界面页按导航、外观与显示、浏览行为、播放器界面分组；明确启动、置顶及隐藏入口的关系与生效时机。恢复 Tab 仅宣称重置显隐和排序。
- Tab 配置页固定深色的主题限制仍待后续处理；没有据此判定主题开关整体无效。
