package dev.frost819.newbv.app.ui.component.player.menu

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.frost819.newbv.app.entity.player.VideoAspectRatio
import dev.frost819.newbv.app.remote.RegisterAppRemoteWindow
import dev.frost819.newbv.app.ui.component.player.menu.component.PlayerSettingsMenuHeader
import dev.frost819.newbv.app.ui.component.player.menu.component.PlayerSettingsMenuRow
import dev.frost819.newbv.app.ui.component.settings.ValueEditor
import dev.frost819.newbv.app.ui.component.settings.ValueScale
import dev.frost819.newbv.app.ui.state.player.PlayerUiState
import dev.frost819.newbv.app.viewmodel.player.VideoPlayerMenuNavItem
import dev.frost819.newbv.app.viewmodel.player.VideoPlayerPictureMenuItem
import dev.frost819.newbv.biliapi.entity.video.Subtitle
import dev.frost819.newbv.biliapi.entity.video.SubtitleAiStatus
import dev.frost819.newbv.biliapi.entity.video.SubtitleAiType
import dev.frost819.newbv.biliapi.entity.video.SubtitleType
import dev.frost819.newbv.core.theme.BiliWaveDesign
import dev.frost819.newbv.danmaku.config.DanmakuMaskStatus
import dev.frost819.newbv.data.datastore.Audio
import dev.frost819.newbv.data.datastore.DanmakuPreferences
import dev.frost819.newbv.data.datastore.DanmakuType
import dev.frost819.newbv.data.datastore.PlaybackSpeeds
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.SubtitleStyle
import dev.frost819.newbv.data.datastore.VideoCodec
import kotlinx.coroutines.flow.first

/** 实际播放器能力的菜单回调，浮层不直接操作播放引擎。 */
@Suppress("LongParameterList")
internal data class PlayerMenuActions(
    val resolution: (Int) -> Unit,
    val codec: (VideoCodec) -> Unit,
    val aspectRatio: (VideoAspectRatio) -> Unit,
    val playSpeed: (Float) -> Unit,
    val audio: (Audio) -> Unit,
    val danmakuTypes: (List<DanmakuType>) -> Unit,
    val danmakuSize: (Float) -> Unit,
    val danmakuOpacity: (Float) -> Unit,
    val danmakuSpeed: (Float) -> Unit,
    val danmakuArea: (Float) -> Unit,
    val danmakuMask: (Boolean) -> Unit,
    val danmakuBold: (Boolean) -> Unit,
    val danmakuOverlap: (Boolean) -> Unit,
    val subtitle: (Subtitle) -> Unit,
    val subtitleSize: (Int) -> Unit,
    val subtitleOpacity: (Float) -> Unit,
    val subtitlePadding: (Int) -> Unit,
    val retry: () -> Unit,
    val debugInformation: (Boolean) -> Unit,
    val subtitleBold: (Boolean) -> Unit = {},
    val subtitleStyle: (SubtitleStyle) -> Unit = {},
    val danmakuEnabled: (Boolean) -> Unit = {},
    val retryDanmakuMask: () -> Unit = {},
    val compatibleVideoOutput: (Boolean) -> Unit = {},
)

private enum class SettingsPage(
    val title: String,
) {
    All("设置"),
    Danmaku("弹幕"),
    Style("样式"),
    FontSize("字体大小"),
    Types("屏蔽"),
    Mask("防遮挡"),
    AdvancedDanmaku("高级弹幕"),
    Speed("播放速度"),
    Picture("画质"),
    Resolution("画质"),
    Codec("编码"),
    Aspect("画面比例"),
    Audio("音频"),
    Subtitle("字幕"),
    SubtitleTracks("字幕轨道"),
    SubtitleStyle("字幕样式"),
    Debug("DEBUG"),
}

private data class PopupOption(
    val id: String,
    val label: String,
    val value: String? = null,
    val checked: Boolean? = null,
    val submenu: Boolean = false,
    val onClick: () -> Unit,
    val editor: (@Composable (Modifier) -> Unit)? = null,
    val description: String? = null,
)

/**
 * 来自真实菜单的锚定浮层形态，支持分类直达、逐层返回与原设置全集。
 * 直播可直达高级弹幕并限制菜单键返回到弹幕入口，避免展示点播专属选项。
 * @param popupOffset 调用方相对屏幕右下角的偏移；为空时按点播按钮位置计算。
 */
@Composable
@Suppress("LongParameterList", "LongMethod", "CyclomaticComplexMethod")
internal fun PlayerSettingsPopup(
    modifier: Modifier,
    uiState: PlayerUiState,
    selectedMenu: VideoPlayerMenuNavItem,
    selectedPicture: VideoPlayerPictureMenuItem?,
    showDebug: Boolean,
    showAllSettings: Boolean,
    onDismiss: () -> Unit,
    onPlaybackKeyEvent: (KeyEvent) -> Boolean,
    actions: PlayerMenuActions,
    danmakuAdvanced: Boolean = false,
    danmakuOnly: Boolean = false,
    popupOffset: DpOffset? = null,
) {
    val entry =
        when {
            danmakuAdvanced -> SettingsPage.AdvancedDanmaku
            showDebug -> SettingsPage.Debug
            showAllSettings -> SettingsPage.All
            selectedPicture == VideoPlayerPictureMenuItem.Audio -> SettingsPage.Audio
            selectedPicture == VideoPlayerPictureMenuItem.AspectRatio -> SettingsPage.Aspect
            selectedPicture == VideoPlayerPictureMenuItem.Codec -> SettingsPage.Codec
            selectedPicture == VideoPlayerPictureMenuItem.Resolution -> SettingsPage.Resolution
            selectedMenu == VideoPlayerMenuNavItem.Danmaku -> SettingsPage.Danmaku
            selectedMenu == VideoPlayerMenuNavItem.Picture -> SettingsPage.Picture
            selectedMenu == VideoPlayerMenuNavItem.ClosedCaption -> SettingsPage.Subtitle
            else -> SettingsPage.Speed
        }
    var pages by remember(entry) { mutableStateOf(listOf(entry)) }
    val focusedRows = remember { mutableMapOf<SettingsPage, String>() }
    val page = pages.last()
    val open: (SettingsPage) -> Unit = { pages = pages + it }
    var editing by remember(page) { mutableStateOf<String?>(null) }
    val back: () -> Unit = {
        when {
            editing != null -> editing = null
            pages.size > 1 -> pages = pages.dropLast(1)
            else -> onDismiss()
        }
    }
    val types =
        DanmakuPreferences.types(
            uiState.danmakuState.enabledTypes.mapNotNull { type -> DanmakuType.entries.getOrNull(type.ordinal) },
        )

    fun link(
        label: String,
        destination: SettingsPage,
        value: String? = null,
    ) = PopupOption(destination.name, label, value, submenu = true, onClick = { open(destination) })

    fun toggle(
        label: String,
        enabled: Boolean,
        action: (Boolean) -> Unit,
    ) = PopupOption(label, label, checked = enabled, onClick = { action(!enabled) })

    fun choices(
        labels: List<String>,
        selected: Int,
        select: (Int) -> Unit,
    ) = labels.mapIndexed {
        index,
        label,
        ->
        PopupOption("choice_$index", label, checked = selected == index, onClick = { select(index) })
    }

    fun adjustment(
        label: String,
        scale: ValueScale,
        value: Float,
        hint: String? = null,
        action: (Float) -> Unit,
    ) = PopupOption(
        id = label,
        label = label,
        onClick = { editing = label },
        editor = { modifier ->
            ValueEditor(
                scale = scale,
                value = value,
                onChange = action,
                editing = editing == label,
                onEditingChange = { editing = if (it) label else null },
                compact = true,
            ) { editorModifier, toggle, controls ->
                PlayerSettingsMenuRow(
                    label = label,
                    onClick = toggle,
                    modifier = modifier.then(editorModifier),
                    value = scale.label(value),
                    description = hint,
                    submenu = controls == null,
                    controls = controls,
                )
            }
        },
    )

    val rows =
        when (page) {
            SettingsPage.All ->
                listOf(
                    link("播放速度", SettingsPage.Speed),
                    link("画质", SettingsPage.Picture),
                    link("弹幕", SettingsPage.Danmaku),
                    link("字幕", SettingsPage.Subtitle),
                )
            SettingsPage.Danmaku ->
                listOf(
                    toggle(
                        "启用弹幕",
                        uiState.danmakuState.enabled,
                        actions.danmakuEnabled,
                    ),
                    link("样式", SettingsPage.Style),
                    link("屏蔽", SettingsPage.Types),
                    link("防遮挡", SettingsPage.Mask),
                    adjustment("显示范围", ValueScale.Area, uiState.danmakuState.area, action = actions.danmakuArea),
                    adjustment("大小精调", ValueScale.Font, uiState.danmakuState.scale, action = actions.danmakuSize),
                    adjustment(
                        "弹幕滚动速度",
                        ValueScale.Speed,
                        uiState.danmakuState.speedFactor,
                        action = actions.danmakuSpeed,
                    ),
                )
            SettingsPage.Style ->
                listOf(
                    toggle("允许重叠", uiState.danmakuState.allowOverlap, actions.danmakuOverlap),
                    toggle("粗体", uiState.danmakuState.bold, actions.danmakuBold),
                    link("字体大小", SettingsPage.FontSize),
                    adjustment(
                        "弹幕不透明度",
                        ValueScale.Opacity,
                        uiState.danmakuState.opacity,
                        action = actions.danmakuOpacity,
                    ),
                )
            SettingsPage.FontSize -> {
                // Android 引擎的五档映射；不覆盖用户已保存的比例，细调仍在高级弹幕中。
                val values = DanmakuPreferences.fontScales
                val current = ValueScale.Font.tick(uiState.danmakuState.scale)
                val selected = values.indexOfFirst { ValueScale.Font.tick(it) == current }
                choices(listOf("极大", "大", "默认", "小", "极小"), selected) {
                    actions.danmakuSize(values[it])
                }
            }
            SettingsPage.Types ->
                DanmakuType.entries.map { type ->
                    val enabled = types.contains(type)
                    PopupOption(
                        type.name,
                        type.menuName,
                        value = if (enabled) "显示" else "屏蔽",
                        checked = enabled,
                        onClick = {
                            val next = DanmakuPreferences.withType(types, type, !enabled)
                            actions.danmakuTypes(next)
                        },
                    )
                }
            SettingsPage.Mask -> {
                val status =
                    when (uiState.danmakuState.maskStatus) {
                        DanmakuMaskStatus.Idle -> "尚未获取"
                        DanmakuMaskStatus.Loading -> "正在获取蒙版"
                        DanmakuMaskStatus.Ready -> "当前视频蒙版可用"
                        DanmakuMaskStatus.Unavailable -> "当前视频未提供蒙版"
                        DanmakuMaskStatus.Error -> "蒙版获取失败"
                    }
                val options =
                    choices(listOf("关闭", "开启"), if (uiState.danmakuState.maskEnabled) 1 else 0) {
                        actions.danmakuMask(it == 1)
                    }.map { option -> if (option.checked == true) option.copy(description = status) else option }
                if (uiState.danmakuState.maskStatus == DanmakuMaskStatus.Error) {
                    options + PopupOption("retry_mask", "重试获取蒙版", onClick = actions.retryDanmakuMask)
                } else {
                    options
                }
            }
            SettingsPage.AdvancedDanmaku ->
                listOf(
                    adjustment("大小精调", ValueScale.Font, uiState.danmakuState.scale, action = actions.danmakuSize),
                    adjustment(
                        "弹幕不透明度",
                        ValueScale.Opacity,
                        uiState.danmakuState.opacity,
                        action = actions.danmakuOpacity,
                    ),
                    adjustment("速度", ValueScale.Speed, uiState.danmakuState.speedFactor, action = actions.danmakuSpeed),
                    adjustment("区域", ValueScale.Area, uiState.danmakuState.area, action = actions.danmakuArea),
                )
            SettingsPage.Speed -> {
                val speeds =
                    PlaybackSpeeds
                        .normalizeCommon(
                            Prefs.commonPlaySpeeds + uiState.playSpeed,
                        ).sortedDescending()
                choices(
                    speeds.map(PlaybackSpeeds::label),
                    speeds.indexOf(uiState.playSpeed),
                ) { actions.playSpeed(speeds[it]) }
            }
            SettingsPage.Picture ->
                listOf(
                    link("分辨率", SettingsPage.Resolution),
                    link("编码", SettingsPage.Codec),
                    link("宽高比", SettingsPage.Aspect),
                    link("音轨", SettingsPage.Audio),
                    toggle("兼容画面输出", uiState.compatibleVideoOutput, actions.compatibleVideoOutput)
                        .copy(description = "部分电视竖屏4K变形时使用"),
                )
            SettingsPage.Resolution -> {
                val values = uiState.availableQuality.keys.sortedDescending()
                choices(
                    values.map {
                        uiState.availableQuality[it].orEmpty().ifBlank {
                            it.toString()
                        }
                    },
                    values.indexOf(uiState.mediaProfileState.qualityId),
                ) { actions.resolution(values[it]) }
            }
            SettingsPage.Codec ->
                choices(
                    uiState.availableVideoCodec.map {
                        it.menuName
                    },
                    uiState.availableVideoCodec.indexOf(uiState.mediaProfileState.videoCodec),
                ) {
                    actions.codec(uiState.availableVideoCodec[it])
                }
            SettingsPage.Aspect ->
                choices(
                    VideoAspectRatio.entries.map {
                        it.menuName
                    },
                    VideoAspectRatio.entries.indexOf(uiState.aspectRatio),
                ) { actions.aspectRatio(VideoAspectRatio.entries[it]) }
            SettingsPage.Audio ->
                choices(
                    uiState.availableAudio.map {
                        it.menuName
                    },
                    uiState.availableAudio.indexOf(
                        uiState.mediaProfileState.audio,
                    ),
                ) { actions.audio(uiState.availableAudio[it]) }
            SettingsPage.Subtitle ->
                listOf(
                    link("轨道", SettingsPage.SubtitleTracks),
                    link("样式", SettingsPage.SubtitleStyle, uiState.subtitleState.style.displayName),
                    toggle("粗体", uiState.subtitleState.bold, actions.subtitleBold),
                    adjustment("大小", ValueScale.SubtitleSize, uiState.subtitleState.fontSize.toFloat()) {
                        actions.subtitleSize(it.toInt())
                    },
                    adjustment(
                        "不透明度",
                        ValueScale.Opacity,
                        uiState.subtitleState.opacity,
                        if (uiState.subtitleState.style == SubtitleStyle.BlackWhite) null else "仅黑底白字",
                        actions.subtitleOpacity,
                    ),
                    adjustment("底部间距", ValueScale.Padding, uiState.subtitleState.bottomPadding.toFloat()) {
                        actions.subtitlePadding(it.toInt())
                    },
                )
            SettingsPage.SubtitleTracks -> {
                val off = Subtitle(-1, "", "关闭", "", SubtitleType.CC, SubtitleAiType.Normal, SubtitleAiStatus.None)
                val values = listOf(off) + uiState.subtitleList.filter { it.id != -1L }
                choices(
                    values.map { it.langDoc },
                    values.indexOfFirst { it.id == uiState.subtitleId },
                ) { actions.subtitle(values[it]) }
            }
            SettingsPage.SubtitleStyle ->
                choices(
                    SubtitleStyle.entries.map { it.displayName },
                    SubtitleStyle.entries.indexOf(uiState.subtitleState.style),
                ) { actions.subtitleStyle(SubtitleStyle.entries[it]) }
            SettingsPage.Debug ->
                listOf(
                    PopupOption("retry", "Retry", onClick = {
                        actions.retry()
                        onDismiss()
                    }),
                    toggle("显示调试信息", uiState.debugInfoEnabled, actions.debugInformation),
                )
        }
    val options = rows.ifEmpty { listOf(PopupOption("empty", "暂无可用选项 · 返回", onClick = back)) }
    val anchorSteps =
        when {
            showDebug -> 1
            showAllSettings -> 0
            selectedPicture == VideoPlayerPictureMenuItem.Audio -> 0
            selectedMenu == VideoPlayerMenuNavItem.Danmaku -> 5
            selectedMenu == VideoPlayerMenuNavItem.PlaySpeed -> 4
            selectedMenu == VideoPlayerMenuNavItem.Picture -> 3
            else -> 2
        }
    val density = LocalDensity.current
    val offset =
        with(density) {
            val anchor = popupOffset ?: DpOffset(-(40 + anchorSteps * 44).dp, -150.dp)
            IntOffset(anchor.x.roundToPx(), anchor.y.roundToPx())
        }
    BackHandler(onBack = back)
    Box(modifier = modifier.fillMaxSize()) {
        Popup(
            alignment = Alignment.BottomEnd,
            offset = offset,
            onDismissRequest = onDismiss,
            properties = PopupProperties(focusable = true, dismissOnBackPress = false, dismissOnClickOutside = true),
        ) {
            RegisterAppRemoteWindow(onBack = back)
            key(page) {
                val requester = remember { FocusRequester() }
                val windowInfo = LocalWindowInfo.current
                val selectedIndex =
                    options.indexOfFirst { it.id == focusedRows[page] }.takeIf { it >= 0 }
                        ?: options.indexOfFirst { it.checked == true }.coerceAtLeast(0)
                val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
                var initialFocusSettled by remember { mutableStateOf(false) }
                var targetHasFocus by remember(selectedIndex) { mutableStateOf(false) }
                LaunchedEffect(page, selectedIndex) {
                    if (initialFocusSettled) return@LaunchedEffect
                    // Popup 使用独立窗口；组合完成不代表窗口已接收焦点。
                    snapshotFlow { windowInfo.isWindowFocused }.first { it }
                    if (listState.layoutInfo.visibleItemsInfo.none { it.index == selectedIndex }) {
                        listState.scrollToItem(selectedIndex)
                    }
                    repeat(8) {
                        snapshotFlow {
                            windowInfo.isWindowFocused &&
                                listState.layoutInfo.visibleItemsInfo.any { it.index == selectedIndex }
                        }.first { it }
                        val accepted = runCatching { requester.requestFocus() }.getOrDefault(false)
                        if (accepted && targetHasFocus) {
                            initialFocusSettled = true
                            return@LaunchedEffect
                        } else {
                            // 目标已布局但焦点节点仍可能在本帧挂载，逐帧重试，销毁时自动取消。
                            withFrameNanos { }
                        }
                    }
                }
                Column(
                    modifier =
                        Modifier
                            .width(BiliWaveDesign.OverlayPanelWidth)
                            .testTag("player_settings_popup")
                            .shadow(18.dp, RoundedCornerShape(BiliWaveDesign.PanelRadius))
                            .clip(RoundedCornerShape(BiliWaveDesign.PanelRadius))
                            .background(Color(0xFF737373).copy(alpha = 0.72f))
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.White.copy(alpha = 0.08f), Color.Black.copy(alpha = 0.08f)),
                                ),
                            ).border(
                                0.5.dp,
                                Color.White.copy(alpha = 0.18f),
                                RoundedCornerShape(BiliWaveDesign.PanelRadius),
                            ).padding(BiliWaveDesign.OverlayPanelPadding)
                            .onPreviewKeyEvent { event ->
                                when (event.key) {
                                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> onPlaybackKeyEvent(event)
                                    Key.Back, Key.DirectionLeft -> {
                                        if (event.key == Key.DirectionLeft && editing != null) {
                                            return@onPreviewKeyEvent false
                                        }
                                        val firstPress = event.nativeKeyEvent.repeatCount == 0
                                        if (event.type == KeyEventType.KeyDown && firstPress) {
                                            back()
                                        }
                                        true
                                    }
                                    Key.Menu -> {
                                        if (event.type ==
                                            KeyEventType.KeyDown
                                        ) {
                                            editing = null
                                            pages =
                                                listOf(
                                                    if (danmakuOnly) entry else SettingsPage.All,
                                                )
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            },
                ) {
                    PlayerSettingsMenuHeader(page.title)
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.heightIn(max = 330.dp),
                        contentPadding = PaddingValues(vertical = BiliWaveDesign.FocusInset),
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        itemsIndexed(options, key = { _, option -> option.id }) { index, option ->
                            PopupMenuRow(
                                option,
                                modifier =
                                    (
                                        if (index ==
                                            selectedIndex
                                        ) {
                                            Modifier.focusRequester(requester)
                                        } else {
                                            Modifier
                                        }
                                    ).onFocusChanged {
                                        if (index == selectedIndex) targetHasFocus = it.isFocused
                                        if (it.hasFocus) {
                                            focusedRows[page] =
                                                option.id
                                        }
                                    },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PopupMenuRow(
    option: PopupOption,
    modifier: Modifier = Modifier,
) {
    option.editor?.let { editor ->
        editor(modifier)
        return
    }
    PlayerSettingsMenuRow(
        label = option.label,
        onClick = option.onClick,
        modifier = modifier,
        value = option.value,
        checked = option.checked,
        submenu = option.submenu,
        description = option.description,
    )
}

private val DanmakuType.menuName: String get() =
    when (this) {
        DanmakuType.All -> "全部弹幕"
        DanmakuType.Top -> "顶部弹幕"
        DanmakuType.Rolling -> "滚动弹幕"
        DanmakuType.Bottom -> "底部弹幕"
    }
private val VideoCodec.menuName: String get() =
    when (this) {
        VideoCodec.AVC -> "AVC/H.264"
        VideoCodec.HEVC -> "HEVC/H.265"
        VideoCodec.AV1 -> "AV1"
        VideoCodec.DVH1 -> "DV H.1"
    }
private val VideoAspectRatio.menuName: String get() =
    when (this) {
        VideoAspectRatio.Default -> "默认"
        VideoAspectRatio.FourToThree -> "4:3"
        VideoAspectRatio.SixteenToNine -> "16:9"
    }
private val Audio.menuName: String get() =
    when (this) {
        Audio.A64K -> "64K"
        Audio.A132K -> "132K"
        Audio.A192K -> "192K"
        Audio.ADolbyAtoms -> "Dolby Atmos"
        Audio.AHiRes -> "Hi-Res"
    }
