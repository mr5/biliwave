# UI 组件规范

应用的通用操作、选择和弹窗统一使用 `app/ui/component/design/BiliControls.kt`；尺寸、圆角、焦点与状态视觉由 `core/theme/BiliWaveDesign.kt` 提供。页面负责业务状态与布局，不再复制一套 Material 默认控件配色。

## 组件选择

| 类型 | 标准入口 | 用途与迁移范围 |
|---|---|---|
| 主操作 | `BiliButton` | 确认、重试、登录、刷新、详情操作；替换裸 `Button` |
| 次操作 | `BiliOutlinedButton` | 取消、恢复、辅助操作；替换裸 `OutlinedButton`/`TextButton` |
| 状态选择 | `BiliChoiceChip` | 收藏分类、多选收藏夹、筛选、开关式选项；替换裸 `FilterChip` |
| 导航建议 | `BiliSuggestionChip` | 标签、推荐词等无持久选中状态的入口；替换裸 `SuggestionChip` |
| 弹窗外壳 | `BiliModalDialog` + `BiliDialogSurface` | 确认、收藏夹、投币、更新和设置选项；避免页面自行组合默认 `AlertDialog` 与背景 |
| 设置行 | `SettingListItem` / `SettingSwitchListItem` | 整行一个操作，状态显示在尾部；不嵌套第二个可聚焦 `Switch` |
| 播放器选项 | `PlayerSettingsMenuRow` / `PlayerSettingsMenuHeader` | 点播与直播活动浮层共用固定列；旧多列菜单继续使用 `MenuListItem` |
| 媒体内容卡片 | `SmallVideoCard` / `SeasonCard` / `LiveRoomCard` | 保留封面比例、信息叠层与导航焦点恢复；通用操作按钮仍用标准动作入口 |

图标按钮也是动作控件：统一使用 `BiliIconButton`，保留无障碍名称，不能借“只有图标”继续新增裸 `IconButton`。新类型先补设计组件，再接业务页面。

## 图标语义

- 顶栏、侧栏和 Tab 配置从 `MainSection.icon` 取图标。同一入口在不同位置使用相同图形。直播用广播波纹，播放次数用圆形播放键，同时观看人数用眼睛。
- 通用图标放在 `TvIcons`，播放专用图标放在 `PlayerControlIcons`。快捷操作和设置菜单共用相同图形。沿用 24 × 24 视口、1.7 的圆头描边，由控件提供颜色和焦点反色。
- 播放和暂停显示按下后执行的动作。弹幕开关显示当前状态，关闭时加斜线。检查小尺寸和聚焦效果时，也要核对图形、文字和无障碍名称是否一致。

## 尺寸、间距与文字

- 尺寸与圆角取 `BiliWaveDesign` 中对应语义 token；不要在页面复制按钮高度、焦点缩放、描边或默认圆角。

| `BiliWaveDesign` token | 当前值 | 用途 |
|---|---|---|
| `ControlHeight` | 36dp | 按钮/选项最小高度 |
| `ControlHorizontalPadding` / `ControlVerticalPadding` | 16dp / 8dp | 控件内容留白 |
| `RowRadius` / `PanelRadius` | 18dp / 24dp | 选项行与弹层圆角 |
| `ChoiceMarkerSize` / `ChoiceHorizontalPadding` | 16dp / 32dp | 分类标记与文字的对称留白，标记独立定位 |
| `PanelPadding` / `ControlGap` | 24dp / 8dp | 面板留白与控件间距 |
| `FocusInset` / `FocusScale` | 6dp / 1.025 | 焦点外扩空间与缩放；减少动画时缩放为 1 |
| `IconControlSize` | 40dp | 圆形图标操作尺寸 |
| `ControlTextSize` / `ControlLineHeight` | 14sp / 20sp | 标准操作文字与行高 |
| `DisabledAlpha` | 0.38 | 禁用文字/图标透明度 |
| `Accent` | `#FF5E9B` | 持久选中标记，与焦点反色独立 |

以上是当前 token 值，后续更改以代码为准并同步此表。
- 常规内容按 4dp 节奏组织：紧密图文 4–8dp，同组控件 8–12dp，组间 16dp，弹窗内容内边距 24dp。播放器与内容卡片的专用比例可保留，但必须明确用途。
- 外侧安全距离和控件自身内容 padding 分开。`FlowRow`、Lazy 列表和弹窗滚动区域必须给焦点缩放、描边、阴影预留空间，尤其第一/最后一行；焦点装饰不得被 `clip`、滚动容器或邻近按钮裁切。新增布局按实际控件缩放范围验证，不用增大整屏 density 掩盖问题。
- 文字继承 `BVTheme` 的字体族和字号角色。按钮/Chip 继承设计组件提供的内容样式；页面标题、正文、说明分别使用主题 `title`、`body`、`label`。不要新建脱离主题的 `TextStyle` 或固定字体来覆盖用户选定字体。
- 既有 `BVTypography.navigation`、`videoTitle`、`videoCreator`、`videoStats` 是专用角色；可保留紧凑字号与字重。新增角色集中定义。中英文字体保持一致，尊重已有字体合成策略，不在每个页面重复加粗。

## 状态与交互

焦点表示遥控器当前目标，`selected`/`checked` 表示真实业务值；两者必须独立。移动焦点不能自动提交收藏、多选或设置草稿。选中但失焦的选项仍应可辨识；焦点不能依赖选中颜色才看得见。

`enabled = false` 同时阻止遥控器、触屏和语义动作，视觉要清楚表达不可用。提交中由业务层提供 `pending`/`submitting` 状态并禁止重复提交，明确显示进度或“保存中”；失败后恢复可操作状态与错误提示。不能只把透明度调低却保留触控回调。

同一个控件只有一个 TV 焦点节点。不要在可点击 Surface 内再放可聚焦 Checkbox、Switch 或 Button；尾部状态可以是不可交互图标或文字。标准控件内部统一遥控器与触控事件，调用者不再重复叠加 `touchClickable`，避免重复执行。自绘专用控件仍需兼容触屏并保证一次操作只发一次事件。

所有可聚焦的路由入口都接入 `FocusSaver`。主界面的导航栏和内容区共享一个恢复器，独立目的地各自保存。键包含页面标识和稳定的条目标识，避免列表重排后焦点错位。首次进入或目标消失时聚焦可用默认项，返回时等目标完成布局再恢复，不抢走后续按键焦点。

打开模态弹窗时焦点限制在独立窗口内，初始焦点指向可用项，关闭后恢复触发入口。不能用单纯 `AnimatedVisibility` 叠层替代模态焦点隔离。播放器弹出菜单保留已有返回、左右导航与播放控制恢复规则。

分页列表用 `ListFooterTip`，依次优先显示加载、失败、已到底。空列表不提示“没有更多”。播放画面默认保持原比例，验证深浅主题下的黑色留边和浮层文字对比度。

收藏分类与收藏夹使用相同的选择状态语义。收藏夹弹窗保持“编辑草稿 → 确认提交”；取消/返回不写入，取消所有选项仍能确认移除收藏。loading、空列表、失败重试、提交中均应有明确内容和可用焦点，且分类标题过长时不能遮挡选中或焦点标识。

## 保留的专用布局和基础控件

允许保留布局，不代表允许复制视觉状态：

| 区域 | 保留理由 | 仍须统一的部分 |
|---|---|---|
| 播放器底部信息面板、倍速/画质多列弹出菜单 | 依附播放画面，需要定向展开、专用宽度和返回逻辑 | 选项行、焦点/选中、边框、圆角、文字与动作按钮 |
| 分集列表、评论、播放列表 | 长列表和多层内容不能套成简单确认对话框 | 弹窗外壳、操作入口、焦点边缘空间 |
| 主导航、分类侧栏、个人侧栏 | 导航位置、选中路由和焦点恢复有专用语义 | 主题 token、状态区分、触控与单焦点 |
| 搜索输入 | `OutlinedTextField` 保留 IME、光标、selection、候选词与输入法提交行为 | 主题字体、颜色、边框、外部操作按钮；不得为了外观破坏输入行为 |
| 播放进度、音量/亮度与字幕预览 | 时间/数值轨道或渲染预览，不能替换成按钮 | token、可读性、方向键/触控操作与状态反馈 |

`Text`、`Icon`、进度指示器、基础输入和非交互 `Surface` 是底层构建块，不按名字一概禁止。`BasicAlertDialog` 是没有默认可视样式的平台窗口壳；设置弹层可保留它的窗口焦点、模态和恢复规则，但同一文件必须使用 `BiliDialogSurface` 统一面板。设计层内部的原生 `Dialog` 同样允许。可点击 `Surface`、`Box`、`Row` 及原生 `Dialog`/`Popup` 需人工检查：如果只是普通动作、选择或确认框，应复用标准组件；只有上述专用行为才保留局部实现。

## 代码走查与审计

运行：

```sh
python3 scripts/audit_ui_components.py
python3 scripts/audit_ui_components.py --check
python3 -m unittest discover -s scripts -p 'test_audit_ui_components.py'
```

脚本只扫描 `app/src/main/kotlin/**/app/ui` 的生产 Kotlin，忽略注释、字符串与测试；同一生产文件中的预览代码也接受检查；根据 Material import、import alias 和全限定构造调用报告文件/行号。设计组件内部允许使用底层 Material 实现。输入基础单独列为 `INPUT` 信息项，不令 `--check` 失败。配合 `BiliDialogSurface` 的 `BasicAlertDialog` 列为 `PLATFORM`；缺少共享面板调用时列为 `MISSING_SHARED_SURFACE` 并令检查失败。没有违规时退出 0；裸通用构造调用或禁止的 import 令 `--check` 退出 1。

代码走查必须同时确认：没有新增裸 Material `Button`/`Chip`/`AlertDialog`/`Checkbox`/`RadioButton`/`Slider`/`Switch` 等通用交互；没有通过别名或全限定名绕开设计层；没有新增自绘同款动作/选择行；所有专用布局有上述理由并复用状态 token；disabled/pending 的触控回调被阻止；焦点不穿透、无重复焦点且边缘不裁切。脚本是词法扫描，不替代 Kotlin 编译、语义分析和人工/设备验收，也不能自动证明专用布局视觉一致。

主版最低支持 Android 6（API 23），兼容版及共享 UI 最低支持 Android 5.0（API 21）。新窗口、模糊或图形 API 高于 21 时必须有版本检查与清晰回退；不为统一视觉提高 minSdk。

## 项目 skill

仓库内的 [biliwave-ui](../.agents/skills/biliwave-ui/SKILL.md) 提供 UI 开发/迁移的选择规则与验证入口，可通过 `$biliwave-ui` 显式调用；组件参数与 token 的唯一来源仍是本项目实现。

分类胶囊的标签保持几何居中。状态标记独立定位在起始侧，文字两侧使用相同留白；选择切换不改变文字位置、控件宽度或相邻项布局。

播放器浮层的菜单行使用“透明背景胶囊”变体：`BiliControlDefaults.overlayColors()` 与 `overlayScale()`。未聚焦行透明，聚焦行白底深色字，当前值用勾选标记显示；保留浮层自身背景、菜单行高度、锚点和多级返回。页面按钮的常态填充色不用于此处。旧多列菜单可显式传 selected 轻量区分当前栏目。

透明播放器菜单的焦点缩放由 `BiliWaveDesign.OverlayFocusScale`（1.015）定义，与普通页面控件的 `FocusScale`（1.025）分别维护，减少动画偏好对两者均生效。

发现页分类使用 `TopNav(animateTransitions = false)`：关闭默认滑动胶囊指示器和间距动画，既有分类背景即时切换；减少动画偏好同样关闭这两类动画。

视频卡片作者行在作者名后显示已有真实发布日期，使用既有videoCreator字体角色。作者名可省略，日期保留可读宽度；缺日期时不显示占位，不使用观看/收藏时间冒充发布日期，也不为卡片逐条额外查询。
日期固定右对齐，作者占剩余宽度并可省略；今年显示月日，非今年保留真实年份。

## 播放器紧凑浮层对齐

活动点播菜单与直播画质、线路、弹幕菜单统一使用 `player/menu/component/PlayerSettingsMenuRow.kt`。面板沿用 `OverlayPanelWidth`（220dp）和 `OverlayPanelPadding`（7dp），主行使用 `OverlayRowHeight`（34dp）、`OverlayRowPadding`（12dp）、`OverlayRowGap`（6dp）；不套用普通对话框24dp内边距。锚点、媒体键、多级返回及业务回调由各控制器保留。

左侧勾选槽 `OverlayMarkerSize`（13dp）和右侧箭头槽 `OverlayArrowSize`（12dp）始终保留；无勾选/子菜单时仅隐藏图标，不改变标签和值的列位置。主标签、面板标题、辅助说明统一从 `OverlayLabelStart`（31dp，相对行边缘）开始。标签左对齐，值右对齐，使用 `OverlayValueMaxWidth`（64dp）限制值宽并单行省略；长状态解释放在 description，不能挤压选项名称。无值时标签可使用空余空间。

标签字号/行高为 `OverlayLabelTextSize` / `OverlayLabelLineHeight`（12sp/16sp）；值与说明为 `OverlayDetailTextSize` / `OverlayDetailLineHeight`（10sp/14sp）；标题为 `OverlayHeaderTextSize`（10.5sp）。字形继承主题字体，行只用 overlayColors / overlayScale，勾选与焦点相互独立。辅助说明不单独聚焦，主行高度不受它影响。

LazyColumn 只在 contentPadding 的首尾增加 `FocusInset`（6dp）；行的水平外扩由既有7dp面板留白覆盖，不再重复叠加水平内边距。几何验收覆盖普通链接、选中/未选中、值、无值、说明和子菜单：标签起点、值终点、标题及说明起点稳定，长值不遮挡箭头，首尾焦点完整。共享子节点标签为 `player_settings_row_label`、`player_settings_row_value`、`player_settings_row_marker`、`player_settings_row_arrow`、`player_settings_row_description`，使用行祖先或全部节点匹配区分多行。


## 网页遥控与配对管理

搜索键盘功能行「手机」、二维码与配对管理沿用 BiliOutlinedButton / BiliButton / BiliModalDialog，配对列表保持单设备移除、防重复提交与可滚动布局。关闭二维码不关闭已配对浏览器的遥控入口；离开搜索页面即时撤销文字接收资格。

仅分发本应用白名单按键，Activity、Dialog与Popup按实际窗口焦点选择目标。`RegisterAppRemoteWindow`由共享BiliDialogSurface和特殊窗口内部注册，不在窗口外绑定Activity根视图；新增专用窗口应同步接入。返回通过当前窗口自己的回调兼容预测返回；其余按键发送完整按下/抬起。所有请求由主线程实际派发或输入状态更新后才确认，后台、超时、撤销配对后的陈旧请求不能更新UI。网络、设备名与配对凭据不混入组件外观。

网页遥控输入区默认隐藏，仅跟随电视编辑框实际焦点显示并置于顶部；文字双向同步，中文候选期间不提交半成品。清空立即同步空串，取消完成同步后让电视编辑框失焦并回到遥控器，搜索先同步最新文字再确认。电视编辑框上下方向键必须能离开，确认直接提交。小屏与横屏不得出现横向溢出，优先压缩描述与折叠设备信息，保持方向键、返回和音量可操作。系统媒体音量通过 AudioManager 调整，不模拟系统主页或跨应用按键。

网页触控板采用 Pointer Events 和 pointer capture：位移达到14 CSS px 判为滑动，此后每44px映射方向步进，超过滑动阈值后即使回原点也不允许确认；点击需在500ms内且始终未进入滑动。pointercancel、lostpointercapture、多指、长按和隐藏页面均取消确认资格。保留键盘方向键与回车，以及折叠的精确方向按钮。触控操作共用原有有界串行队列，不直接另写页面导航。返回先经过聚焦内容视图按键链；未消费时才调用当前窗口返回回调，不能跳过播放器隐藏控制条或多级菜单。

配对管理展示配对时间及最后使用时间，精度到分钟；旧设备未知时间显示“暂无记录”，首次重新连接后补全。使用记录只来自已认证的成功状态访问/输入/遥控操作，每设备60秒内合并持久化，不改变FIFO淘汰顺序。记录时间失败不能撤销已有授权。

电视搜索键盘上下两行均使用图标入口，顺序为清空、删除、空格、键盘、手机、搜索，所有图标提供中文无障碍名称；手机仍为可选入口。“键盘”先聚焦编辑框，待输入连接稳定一帧后调用系统输入法，支持隐藏后再次打开。普通聚焦保留手机输入与确认搜索，不主动抢到系统键盘；确认仍在抬起时提交，防止导航后的重复激活。原生键盘验证需检查真实系统mInputShown及mIsInputViewShown，不能仅把show调用次数当成已弹出。
