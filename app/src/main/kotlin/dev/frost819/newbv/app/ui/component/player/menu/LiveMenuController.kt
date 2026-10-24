package dev.frost819.newbv.app.ui.component.player.menu

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Wifi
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.action.player.DanmakuSettingAction
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.design.BiliControlDefaults
import dev.frost819.newbv.app.ui.state.player.PlayerUiState
import dev.frost819.newbv.app.viewmodel.player.VideoPlayerMenuNavItem
import dev.frost819.newbv.biliapi.repositories.LivePlayLine
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.BiliWaveDesign
import dev.frost819.newbv.danmaku.config.DanmakuState
import kotlinx.coroutines.flow.first

/** 直播实际支持的画质、线路、弹幕分类。 */
enum class LivePlayerMenuNavItem(
    val displayName: String,
    val icon: ImageVector,
) {
    Picture("画质", Icons.Outlined.Image),
    Line("线路", Icons.Outlined.Wifi),
    Danmaku("弹幕", Icons.Outlined.ClearAll),
    Information("简介", TvIcons.Info),
}

// 三圆按钮布局共用同一个右下锚点；弹幕内容复用点播面板，位置由直播控制器决定。
private val LivePopupOffset = DpOffset(-40.dp, -144.dp)

private enum class LiveSettingsPage(
    val title: String,
) {
    All("直播设置"),
    Picture("清晰度"),
    Line("线路"),
    Information("简介"),
}

private data class LiveOption(
    val id: String,
    val label: String,
    val checked: Boolean? = null,
    val value: String? = null,
    val submenu: Boolean = false,
    val onClick: () -> Unit,
    val increment: (() -> Unit)? = null,
    val decrement: (() -> Unit)? = null,
)

/**
 * 与点播一致的锚定设置浮层，保留直播线路和全部原有弹幕参数。
 *
 * @param show 是否显示
 * @param availableQualities 服务端实际支持的画质（编号、文案）
 * @param currentQuality 当前画质编号
 * @param onQualityChange 选择真实画质的回调
 * @param availableLines 服务端实际播放线路
 * @param currentLine 当前线路序号（从 1 开始）
 * @param onLineChange 线路变化回调
 * @param danmakuState 当前弹幕配置
 * @param onDanmakuSettingChange 弹幕设置动作回调
 * @param selectedMenu 分类直达入口；null 显示完整设置
 * @param onDismiss 关闭浮层并恢复控制条
 * @param onPlaybackKeyEvent 独立窗口的媒体键交还根控制器
 */
@Composable
@Suppress("LongParameterList", "LongMethod", "CyclomaticComplexMethod")
fun LiveMenuController(
    modifier: Modifier = Modifier,
    show: Boolean,
    availableQualities: List<Pair<Int, String>>,
    currentQuality: Int,
    onQualityChange: (Int) -> Unit,
    availableLines: List<LivePlayLine>,
    currentLine: Int,
    onLineChange: (Int) -> Unit,
    danmakuState: DanmakuState,
    onDanmakuSettingChange: (DanmakuSettingAction) -> Unit,
    selectedMenu: LivePlayerMenuNavItem? = null,
    onDismiss: () -> Unit = {},
    onPlaybackKeyEvent: (KeyEvent) -> Boolean = { false },
    isPlaying: Boolean = true,
    onPlayPause: () -> Unit = {},
    onRefresh: () -> Unit = {},
    title: String = "",
    areaName: String = "",
    onlineCount: String = "",
) {
    if (!show) return
    val entry =
        when (selectedMenu) {
            LivePlayerMenuNavItem.Picture -> LiveSettingsPage.Picture
            LivePlayerMenuNavItem.Line -> LiveSettingsPage.Line
            LivePlayerMenuNavItem.Danmaku -> LiveSettingsPage.All
            LivePlayerMenuNavItem.Information -> LiveSettingsPage.Information
            null -> LiveSettingsPage.All
        }
    var pages by remember(entry) { mutableStateOf(listOf(entry)) }
    val focusedRows = remember { mutableMapOf<LiveSettingsPage, String>() }
    val page = pages.last()
    val back = { if (pages.size > 1) pages = pages.dropLast(1) else onDismiss() }

    fun link(destination: LiveSettingsPage) =
        LiveOption(destination.name, destination.title, submenu = true, onClick = { pages = pages + destination })

    var danmakuPage by remember(selectedMenu) {
        mutableStateOf(if (selectedMenu == LivePlayerMenuNavItem.Danmaku) 1 else 0)
    }
    if (danmakuPage != 0) {
        // 复用点播弹幕面板及偏好归一化，分类限制确保不展示点播动作。
        PlayerSettingsPopup(
            modifier = modifier,
            uiState = PlayerUiState(danmakuState = danmakuState),
            selectedMenu = VideoPlayerMenuNavItem.Danmaku,
            selectedPicture = null,
            showDebug = false,
            showAllSettings = false,
            danmakuAdvanced = danmakuPage == 2,
            danmakuOnly = true,
            popupOffset = LivePopupOffset,
            onDismiss = {
                if (selectedMenu == LivePlayerMenuNavItem.Danmaku) onDismiss() else danmakuPage = 0
            },
            onPlaybackKeyEvent = onPlaybackKeyEvent,
            actions =
                PlayerMenuActions(
                    resolution = {},
                    codec = {},
                    aspectRatio = {},
                    playSpeed = {},
                    audio = {},
                    danmakuTypes = { types ->
                        onDanmakuSettingChange(
                            DanmakuSettingAction.SetEnabledTypes(
                                types.map { dev.frost819.newbv.danmaku.entity.DanmakuType.entries[it.ordinal] },
                            ),
                        )
                    },
                    danmakuEnabled = { onDanmakuSettingChange(DanmakuSettingAction.SetEnabled(it)) },
                    danmakuSize = { onDanmakuSettingChange(DanmakuSettingAction.SetScale(it)) },
                    danmakuOpacity = { onDanmakuSettingChange(DanmakuSettingAction.SetOpacity(it)) },
                    danmakuSpeed = { onDanmakuSettingChange(DanmakuSettingAction.SetSpeedFactor(it)) },
                    danmakuArea = { onDanmakuSettingChange(DanmakuSettingAction.SetArea(it)) },
                    danmakuMask = { onDanmakuSettingChange(DanmakuSettingAction.SetMaskEnabled(it)) },
                    danmakuBold = { onDanmakuSettingChange(DanmakuSettingAction.SetBold(it)) },
                    danmakuOverlap = { onDanmakuSettingChange(DanmakuSettingAction.SetAllowOverlap(it)) },
                    retryDanmakuMask = { onDanmakuSettingChange(DanmakuSettingAction.RetryMask) },
                    subtitle = {},
                    subtitleSize = {},
                    subtitleOpacity = {},
                    subtitlePadding = {},
                    retry = {},
                    debugInformation = {},
                ),
        )
        return
    }
    val rows =
        when (page) {
            LiveSettingsPage.All ->
                listOf(
                    link(LiveSettingsPage.Picture),
                    link(LiveSettingsPage.Line),
                    LiveOption("danmaku", "弹幕设置", submenu = true, onClick = { danmakuPage = 1 }),
                    LiveOption("advanced", "高级弹幕", submenu = true, onClick = { danmakuPage = 2 }),
                    LiveOption(
                        "play",
                        "播放/暂停",
                        value = if (isPlaying) "正在播放" else "已暂停",
                        onClick = {
                            onPlayPause()
                            onDismiss()
                        },
                    ),
                    LiveOption("refresh", "刷新", onClick = {
                        onRefresh()
                        onDismiss()
                    }),
                )
            LiveSettingsPage.Information -> listOf(link(LiveSettingsPage.All))
            LiveSettingsPage.Picture ->
                availableQualities.map { (quality, label) ->
                    LiveOption(
                        "quality_$quality",
                        label,
                        checked = quality == currentQuality,
                        onClick = { onQualityChange(quality) },
                    )
                }
            LiveSettingsPage.Line ->
                availableLines.map { line ->
                    LiveOption(
                        "line_${line.order}",
                        "线路 ${line.order}",
                        checked = line.order == currentLine,
                        onClick = {
                            onLineChange(line.order)
                        },
                    )
                }
        }
    val options = rows.ifEmpty { listOf(LiveOption("empty", "暂无可用选项 · 返回", onClick = back)) }
    BackHandler(onBack = back)
    val offset =
        with(LocalDensity.current) {
            IntOffset(LivePopupOffset.x.roundToPx(), LivePopupOffset.y.roundToPx())
        }
    Box(modifier = modifier.fillMaxSize()) {
        Popup(
            alignment = Alignment.BottomEnd,
            offset = offset,
            onDismissRequest = onDismiss,
            properties = PopupProperties(focusable = true, dismissOnBackPress = false, dismissOnClickOutside = true),
        ) {
            key(page) {
                val requester = remember { FocusRequester() }
                val windowInfo = LocalWindowInfo.current
                val selectedIndex =
                    options.indexOfFirst { it.id == focusedRows[page] }.takeIf { it >= 0 }
                        ?: options.indexOfFirst { it.checked == true }.coerceAtLeast(0)
                val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
                var targetHasFocus by remember { mutableStateOf(false) }
                var settled by remember { mutableStateOf(false) }
                LaunchedEffect(page, selectedIndex) {
                    if (settled) return@LaunchedEffect
                    snapshotFlow { windowInfo.isWindowFocused }.first { it }
                    listState.scrollToItem(selectedIndex)
                    while (!settled) {
                        snapshotFlow {
                            windowInfo.isWindowFocused &&
                                listState.layoutInfo.visibleItemsInfo.any { it.index == selectedIndex }
                        }.first { it }
                        if (runCatching { requester.requestFocus() }.getOrDefault(false) && targetHasFocus) {
                            settled = true
                        } else {
                            withFrameNanos { }
                        }
                    }
                }
                Column(
                    modifier =
                        Modifier
                            .width(220.dp)
                            .testTag("live_settings_popup")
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
                            ).padding(7.dp)
                            .onPreviewKeyEvent { event ->
                                when (event.key) {
                                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> onPlaybackKeyEvent(event)
                                    Key.Back, Key.Escape, Key.DirectionLeft -> {
                                        if (event.type == KeyEventType.KeyDown) back()
                                        true
                                    }
                                    Key.Menu -> {
                                        if (event.type == KeyEventType.KeyDown) pages = listOf(LiveSettingsPage.All)
                                        true
                                    }
                                    else -> false
                                }
                            },
                ) {
                    Text(
                        page.title,
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        style = TextStyle(fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
                        color = Color.White.copy(alpha = 0.68f),
                    )
                    if (page == LiveSettingsPage.Information) {
                        Text(
                            title,
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            color = Color.White,
                            style = TextStyle(fontSize = 15.sp, lineHeight = 20.sp),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (areaName.isNotBlank()) {
                            Text(
                                areaName,
                                Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                color = Color.White.copy(alpha = .8f),
                                fontSize = 12.sp,
                            )
                        }
                        if (onlineCount.isNotBlank()) {
                            Text(
                                "人气 $onlineCount",
                                Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                color = Color.White.copy(alpha = .8f),
                                fontSize = 12.sp,
                            )
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.heightIn(max = 330.dp),
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        itemsIndexed(options, key = { _, option -> option.id }) { index, option ->
                            LiveMenuRow(
                                option,
                                Modifier
                                    .then(
                                        if (index ==
                                            selectedIndex
                                        ) {
                                            Modifier.focusRequester(requester)
                                        } else {
                                            Modifier
                                        },
                                    ).onFocusChanged {
                                        if (index == selectedIndex) targetHasFocus = it.isFocused
                                        if (it.hasFocus) focusedRows[page] = option.id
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
private fun LiveMenuRow(
    option: LiveOption,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = option.onClick,
        modifier =
            modifier
                .fillMaxWidth()
                .semantics { option.checked?.let { selected = it } }
                .onPreviewKeyEvent { event ->
                    val adjust =
                        when (event.key) {
                            Key.DirectionUp -> option.increment
                            Key.DirectionDown -> option.decrement
                            else -> null
                        }
                    when {
                        adjust != null -> {
                            if (event.type == KeyEventType.KeyDown) adjust()
                            true
                        }
                        event.key == Key.DirectionRight && option.submenu -> {
                            if (event.type == KeyEventType.KeyDown) option.onClick()
                            true
                        }
                        else -> false
                    }
                }.touchClickable(option.onClick),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(BiliWaveDesign.RowRadius)),
        colors = BiliControlDefaults.overlayColors(),
        scale = BiliControlDefaults.overlayScale(),
    ) {
        Row(
            Modifier.height(34.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (option.checked != null) {
                if (option.checked) {
                    Text(
                        "✓",
                        fontSize = 13.sp,
                        modifier = Modifier.width(13.dp),
                    )
                } else {
                    Spacer(Modifier.width(13.dp))
                }
            }
            Text(
                option.label,
                Modifier.weight(1f),
                style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            option.value?.let { Text(it, fontSize = 10.sp, maxLines = 1) }
            if (option.submenu) Icon(TvIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(12.dp))
        }
    }
}
