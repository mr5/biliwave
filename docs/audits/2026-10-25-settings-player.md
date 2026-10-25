# 播放、连播、字幕设置审计（2026-10-25）

审计范围为三个生产设置页面及其实际消费链；只读生产代码，未构建、未连设备、未修改实现。状态依据静态可达代码，不把 Prefs getter、测试断言或注释视为功能已完成。下列路径均相对仓库根 `/Users/devin/opt/private/biliwave/newBV`，`文件:行` 为定位证据。

## 路径缩写

- `S/` = `app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/settings/content/`
- `V/` = `app/src/main/kotlin/dev/frost819/newbv/app/viewmodel/player/`
- `C/` = `app/src/main/kotlin/dev/frost819/newbv/app/ui/component/player/`
- `D/` = `data/src/main/kotlin/dev/frost819/newbv/data/datastore/`
- `P/` = `player/src/main/kotlin/dev/frost819/newbv/player/`

所有普通 Prefs 写入共用 `D/Prefs.kt:77` → `D/Prefs.kt:722`：先更新内存，再排队 DataStore edit（731）。因此页面显示成功不等于磁盘写入已确认；普通 setter 不向设置页面回传磁盘失败（`D/Prefs.kt:736` 捕获后封装 failure）。恢复默认使用单独可等待的 Result 链。

## 逐项：音视频设置

页面共有 14 个偏好入口和 1 个恢复操作。

| 设置项 | UI / 写入证据 | 真实消费和状态 | 分类、文案、重复结论 |
|---|---|---|---|
| 默认分辨率 | `S/AudioVideoSetting.kt:110,266` → `Prefs.defaultQuality`；定义 `D/Prefs.kt:266` | **有条件生效**：`V/PlayerViewModel.kt:1610` 计算目标、1618 能力感知选流、1774 把选定 URL 交给 player。手动资源档位 preferredProfile 优先（1613）；受资源权限、可用流、本机解码能力限制。 | 应称“默认画质”，因为选项含 HDR / 杜比类档位，不能保证固定输出分辨率。播放器内画质菜单是会话选择，作用不同。 |
| 默认视频编码 | `S/AudioVideoSetting.kt:115,279` → `Prefs.defaultVideoCodec`；`D/Prefs.kt:274` | **有条件生效**：`V/PlayerViewModel.kt:1615,1618` 根据偏好选择本机可解码组合，最终 `1774` 播放；缺失或不支持时回退。 | 可保留；补充“优先选择，下次加载生效，可能回退”。与播放器内当前编码选择非冗余。 |
| 过滤大于60帧的视频流 | `S/AudioVideoSetting.kt:120,124` → `Prefs.filterAbove60Fps`；`D/Prefs.kt:315` | **有条件生效**：`V/PlayerViewModel.kt:1575` 在取流后调用 `app/src/main/kotlin/dev/frost819/newbv/app/util/FrameRateFilter.kt:35` 过滤真实 dashVideos，再供选流；未知帧率保留。 | 现文案准确说明下次加载 / 重试、未知 / 试看保留。与 30 帧项功能重叠，双开按 30 帧；建议合并为“帧率上限：不限/60/30”。 |
| 过滤大于30帧的视频流 | `S/AudioVideoSetting.kt:129,133` → `Prefs.filterAbove30Fps`；`D/Prefs.kt:318` | **有条件生效**：同上；`FrameRateFilter.kt:19` 双开取 30。过滤至空时 `V/PlayerViewModel.kt:1581` 报错提示调整设置。 | 同上；不能解释为设备一定输出≤30fps，也不能保证解决卡顿。 |
| 默认音频编码 | `S/AudioVideoSetting.kt:138,292` → `Prefs.defaultAudio`；`D/Prefs.kt:307` | **有条件生效**：`V/PlayerViewModel.kt:1623` 选择可用音轨；`1743` 匹配音轨，`1750` 生成 URL，`1780` 播放。 | **命名不准确**：`D/PrefEnums.kt:137` 的选项是 64K/132K/192K/杜比/Hi-Res，混合码率及音频档位，并非单纯 codec。建议改“默认音频音质”，说明无对应音轨时回退。 |
| 默认播放速度 | `S/AudioVideoSetting.kt:143,305` → `Prefs.defaultPlaySpeed`；`D/Prefs.kt:396` | **有条件生效**：`V/PlayerViewModel.kt:625` 首次初始化选择初速，`635` 设置底层 player.speed。已有会话速度、记忆上次倍速优先。 | 缺少“新播放器会话生效；开启记忆后优先上次倍速”说明。与当前播放器倍速不是重复持久偏好。 |
| 常用倍速 | `S/AudioVideoSetting.kt:148,316` → `Prefs.commonPlaySpeeds`；`D/Prefs.kt:404` | **生效**：实际菜单 `C/menu/PlayerSettingsPopup.kt:362` 读列表；`C/menu/PlaySpeedMenu.kt:46,49,84` 构造菜单并触发选择；`V/PlayerViewModel.kt:1317` 更新底层速度。 | 属于倍速菜单候选项，不改变默认速度；存储规范化强制保留 1x（`D/Prefs.kt:407`）。与“默认速度”互补。 |
| 记录上次倍速设置 | `S/AudioVideoSetting.kt:153,157` → `Prefs.rememberPlaySpeed`；`D/Prefs.kt:412` | **有条件生效**：`V/PlayerViewModel.kt:628` 初始速度取 lastPlaySpeed；手选速度 `1313` 始终保存 lastPlaySpeed。 | **标题有误导**：关闭仍记录，只是不在新会话采用。建议改“新会话沿用上次倍速”；当前副文案较准确。 |
| 播放结束动作 | `S/AudioVideoSetting.kt:163,329` → `Prefs.actionAfterPlay`；`D/Prefs.kt:285` | **生效**：`V/PlayerViewModel.kt:1021` 循环优先，否则 `1036` 分支暂停 / 退出 / 挑选目录或推荐；`2083` 倒计时后实际切换。退出 effect 由 `app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/player/VideoPlayerScreen.kt:140` popBackStack 消费。 | 与独立连播设置强关联但非重复。播放下一集 / 相关视频缺少候选时 `1059` 会退出播放器，当前这一页仅展示所选动作，未解释此后果；建议在此处交代或提供连播入口。 |
| 自定义播放快捷键 | `S/AudioVideoSetting.kt:168,337` → `S/PlayerCustomShortcutsDialog.kt:95,107,128,140` → `app/src/main/kotlin/dev/frost819/newbv/app/entity/player/shortcut/PlayerCustomShortcutsStore.kt:20` 写 JSON 到 Prefs | **有条件生效**：`C/VideoPlayerController.kt:361` 在控制菜单关闭、允许键、非长按重复条件下读取绑定，369 调用实际 action；动作分发在同文件相邻 executeCustomShortcut。 | 归遥控器/操作合理；应补“点播播放画面，关闭控制菜单时生效”。不是全应用快捷键。 |
| 软解视频 | `S/AudioVideoSetting.kt:174,178` → `Prefs.enableSoftwareVideoDecoder`；`D/Prefs.kt:282` | **有条件生效**：`V/PlayerViewModel.kt:618` 创建播放器 options → `P/impl/exo/ExoMediaPlayer.kt:113` 过滤系统软件解码器；127 找不到时回退全部解码器。能力判定也读取该偏好：`app/src/main/kotlin/dev/frost819/newbv/app/util/VideoCapability.kt:71,98`。 | 文案“使用软件解码器”承诺过强，实际是优先系统软件解码器、无则回退。新建播放器生效；直播初始化未传该开关（`app/src/main/kotlin/dev/frost819/newbv/app/viewmodel/live/LivePlayerViewModel.kt:135`）。 |
| FFmpeg 音频渲染 | `S/AudioVideoSetting.kt:183,187` → `Prefs.enableFfmpegAudioRenderer`；`D/Prefs.kt:321` | **未实现（缺少运行组件）**：`V/PlayerViewModel.kt:617` 虽传 options，`P/impl/exo/ExoMediaPlayer.kt:107` 只设扩展渲染器 ON/OFF；`player/build.gradle.kts:65` 起只有标准 Media3，无 FFmpeg 扩展/native 依赖；生产仓库无 FfmpegAudioRenderer 或加载实现。 | “使用 FFmpeg 进行音频解码渲染”不成立。即使将来补库，ON 也只是允许扩展，不能承诺所有音频强制由 FFmpeg 处理。建议暂隐藏/禁用并标明未接入，补库单独评估。 |
| 播放器调试信息 | `S/AudioVideoSetting.kt:192,196` → `Prefs.showPlayerDebugInfo`；`D/Prefs.kt:429` | **生效**：`V/PlayerViewModel.kt:165,368` 读入状态，`1924` 决定真实 debugInfo 轮询；`C/VideoPlayerController.kt:554` 显示。直播也消费 `app/src/main/kotlin/dev/frost819/newbv/app/viewmodel/live/LivePlayerViewModel.kt:311` 和 `C/LivePlayerController.kt:275`。 | 高级设置合理；播放器内 `C/menu/PlayerSettingsPopup.kt:468` 同一偏好快捷入口（`V/PlayerViewModel.kt:689` 写回），属于有意重复。全局设置改变不会给存量点播 ViewModel 热更新，需重新载入。 |
| 自动选择最优 CDN | `S/AudioVideoSetting.kt:201,205` → `Prefs.autoSelectCdn`；`D/Prefs.kt:261` | **有条件生效**：`V/PlayerViewModel.kt:1758` 对真实候选 URL 调 `P/CdnSelector.kt:64`，Range 采样测速（92），按分数排序（88），1780 使用首项；错误分支 `V/PlayerViewModel.kt:215` 尝试后继节点。 | “最优”是有限样本下吞吐排序，按 host 缓存10分钟（`P/CdnSelector.kt:126`），非持续最优。正文已有起播等待说明，可改“自动测速选择 CDN”。当前不适用于直播选线。 |
| 恢复播放默认设置 | `S/AudioVideoSetting.kt:215,238` → `Prefs.resetPlaybackSettingsToDefaults` | **生效**：`D/Prefs.kt:564` 原子 DataStore edit 后发布快照，失败返回 Result；白名单 `D/PlaybackSettings.kt:29` 含本页14偏好与 lastPlaySpeed 共15键，未清其他设置。 | 操作不是偏好；放页末合理。`S/PlaybackResetDialog.kt:80` 明确“本页”、保留独立连播/字幕、不重启当前播放，范围准确。 |

## 逐项：连播设置

| 设置项 | UI / 写入证据 | 真实消费和状态 | 分类、文案、重复结论 |
|---|---|---|---|
| 分集连播 | `S/ContinuousPlaybackSetting.kt:23,28` → `Prefs.continuousEpisodes`；`D/Prefs.kt:293` | **有条件生效**：`V/PlayerViewModel.kt:2021` → `V/ContinuousPlaybackPolicy.kt:28`；真实后继按当前位置解析，`83` 将同视频分P、PGC、课程归分集；`V/PlayerViewModel.kt:1045,2093` 在选择及提交前检查。 | 默认开启；循环、暂停、退出优先，仅自动跳转；手动选集不限制。页面底部解释准确，单行无副文案，可简述适用来源。 |
| 合集连播 | `S/ContinuousPlaybackSetting.kt:32,37` → `Prefs.continuousCollections`；`D/Prefs.kt:296` | **有条件生效**：`V/PlayerViewModel.kt:2022` → `V/ContinuousPlaybackPolicy.kt:29`；`84` 将目录中不同 aid 的普通视频后继归合集，最终同上切换。 | 不是“分集”的重复开关；合集中的分P跳转仍受分集控制，不跳过关闭的紧邻分集。建议在页面解释这一组合条件。 |
| 推荐连播 | `S/ContinuousPlaybackSetting.kt:41,46` → `Prefs.continuousRecommendations`；`D/Prefs.kt:299` | **有条件生效**：`V/PlayerViewModel.kt:2023,1046` 允许推荐候选；`2028` 排除课程/PGC，2030 从当前视频真实推荐列表选首个有效候选；`2100` 解析目标。 | 仅普通视频，受推荐接口成功和候选有效性约束。标题可保留，建议补“仅普通视频；下一集无后继时尝试推荐”。 |

三个开关与“播放结束动作”控制不同维度，但被拆在两个页：此页只能看到开关，若结束动作是暂停/退出会出现“全开却不连播”的合理但不直观状态。建议合并到“连播”分类，或双向入口，并展示当前结束动作。当前页面的播放顺序说明已说明优先级，未发现开关仅落盘而无消费。

## 逐项：字幕设置

共同链：`V/SubtitleViewModel.kt:79` 加载列表时读偏好成 subtitleState；`app/src/main/kotlin/dev/frost819/newbv/app/ui/screen/player/VideoPlayerScreen.kt:82,114` 收集并传入 UI；`C/VideoPlayerController.kt:584` 传给 `C/BottomSubtitle.kt:65`；实际文字绘制 `C/BottomSubtitle.kt:79`。全局页仅本地 remember 状态，并非实时观察播放器内改动；播放器内调整会回写同一 Prefs（`V/SubtitleViewModel.kt:197`）。

| 设置项 | UI / 写入证据 | 真实消费和状态 | 分类、文案、重复结论 |
|---|---|---|---|
| 自动加载视频字幕 | `S/SubtitleSetting.kt:60,65` → `Prefs.autoLoadSubtitles`；`D/Prefs.kt:368` | **有条件生效**：`V/SubtitleViewModel.kt:94,130` 选择轨道，148 下载真实字幕，158 更新数据供上述绘制；`116` 手选/关闭优先，切换来源时重置（75）。 | 取决于服务端有字幕、请求/下载成功。文案符合实际；只在加载轨道时读取，切换全局开关不即时修改已有视频。 |
| 自动加载 AI 字幕 | `S/SubtitleSetting.kt:69,74` → `Prefs.autoLoadAiSubtitles`；`D/Prefs.kt:371` | **有条件生效**：`V/SubtitleViewModel.kt:131` → `V/SubtitleAutoSelection.kt:17` 筛选，19 人工优先、同类系统语言排序；自动字幕关闭则无效；手选 AI 不受限制（`V/SubtitleViewModel.kt:123`）。 | 当前副文案准确。无人工轨时才回退 AI；人工轨下载失败并不继续尝试 AI。可保留。 |
| 字幕样式 | `S/SubtitleSetting.kt:79,145` → `Prefs.defaultSubtitleStyle`；`D/Prefs.kt:377` | **生效**：`V/SubtitleViewModel.kt:212` 读入；`C/BottomSubtitle.kt:88,105` 黑背景/描边真实分支。 | 全局默认与播放器内样式调整用同一偏好，属于快捷入口复用；可保留。 |
| 粗体 | `S/SubtitleSetting.kt:84,89` → `Prefs.defaultSubtitleBold`；`D/Prefs.kt:374` | **生效**：`V/SubtitleViewModel.kt:211` 读入；`C/BottomSubtitle.kt:94,120` 实际字体权重。 | 显示分类合理，无错误文案；全局设置下次字幕列表加载读取，预览立即更新。 |
| 字幕大小 | `S/SubtitleSetting.kt:94,165` → `Prefs.defaultSubtitleFontSize`；`D/Prefs.kt:385` | **生效**：`V/SubtitleViewModel.kt:208` 读8–48sp；`C/VideoPlayerController.kt:588` 传 sp；`C/BottomSubtitle.kt:119` 绘制。 | sp 文案准确；播放器内菜单同偏好快捷入口，非未接线。 |
| 背景不透明度 | `S/SubtitleSetting.kt:99,169` → `Prefs.defaultSubtitleBackgroundOpacity`；`D/Prefs.kt:388` | **有条件生效**：`V/SubtitleViewModel.kt:209` 读有限值0–1；`C/BottomSubtitle.kt:88` 仅 BlackWhite 使用 alpha，Outline 背景透明。 | 当前“仅黑底白字”说明准确。描边模式仍允许调整，建议隐藏/禁用或保留清晰条件提示。 |
| 底部间距 | `S/SubtitleSetting.kt:104,173` → `Prefs.defaultSubtitleBottomPadding`；`D/Prefs.kt:391` | **生效**：`V/SubtitleViewModel.kt:210` 读0–48dp；`C/VideoPlayerController.kt:596` 传 dp，`C/BottomSubtitle.kt:66` 应用底部 padding。 | dp 文案准确；预览与实际共用 renderer。 |

“预览”不是设置项：`S/SubtitleSetting.kt:109,124` 使用示例文字与同一 SubtitleCueText，字号、粗体、样式、背景和底部间距均真实消费。没有把样张误当当前视频字幕；标题已说明为示例。

## 优先处理建议（仅报告）

1. 高：隐藏/禁用未接入 FFmpeg 库的开关，消除确定无效入口及错误承诺。
2. 中：把“记录上次倍速设置”改为“沿用上次倍速”；“默认音频编码”改为“默认音频音质”；软解说明明确系统软件解码优先、缺失回退及新播放器生效。
3. 中：在“播放结束动作”旁解释无候选会退出，并把动作与三个连播来源放在同一区域，减少跨页组合歧义。
4. 低：两个帧率开关合并为单选；给全局默认类项目统一补上生效时机。无需为这些文案调整改动播放逻辑。

未发现需要删除的纯重复功能；重复多为“全局偏好 + 播放器快捷入口”。真正结构冗余是30/60帧两个可同时开启开关。除 FFmpeg 外，其他入口均找到生产实际消费；其中条件性行为不应宣传为必然结果。

## 已落实的低风险修正

上述逐项表记录修正前的审计快照（原始行号），以下为本次已落实的设置层改动：

- 删除未接入运行库的 FFmpeg 音频设置行及其页面状态；底层 Prefs / options 保留兼容，未宣称已实现 FFmpeg 解码。
- “默认音频编码”改“默认音质”，“记录上次倍速设置”改“沿用上次播放倍速”。
- 将结束动作的唯一入口、状态、枚举 OptionDialog 和 Prefs.actionAfterPlay 保存从音视频页整体移到连播页，标题为“播放结束后动作”；没有复制第二个入口。
- 连播页说明三个来源开关受结束动作约束，并明确没有允许且可播候选时退出播放器；播放器自动跳转逻辑保持原样。
- 适配四个设置插桩测试的标题和焦点移动步数；连播测试新增通过真实弹层选择动作并检查内存与独立 DataStore 落盘的路径。按任务限制未运行 Gradle / 设备测试；仅执行静态 diff 检查。

恢复播放默认设置仍沿用原有兼容白名单，包含结束动作；其确认文案需对应说明该跨页范围，避免继续笼统宣称只恢复本页。

主任务补充：帧率两个重叠开关已合并为“不限制/最高60fps/最高30fps”单选，继续使用原字段；旧配置双开时按原优先级显示30fps，打开/取消不重写偏好。恢复默认窗口已明确包含连播页的结束动作；软解说明限定点播、允许硬解回退。
