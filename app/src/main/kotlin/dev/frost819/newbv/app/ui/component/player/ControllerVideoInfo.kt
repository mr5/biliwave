package dev.frost819.newbv.app.ui.component.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.remote.RegisterAppRemoteWindow
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.state.player.SeekerState
import dev.frost819.newbv.app.util.VideoShotImageCache
import dev.frost819.newbv.app.util.formatHourMinSec
import dev.frost819.newbv.app.viewmodel.player.VideoPlayerMenuNavItem
import dev.frost819.newbv.app.viewmodel.player.VideoPlayerPictureMenuItem
import dev.frost819.newbv.biliapi.entity.video.VideoShot
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.BVTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * 播放器控制器信息层。
 *
 * 底部渐变层集中呈现标题、UP 主、观看人数、进度和操作，避免遮挡上半部画面。
 * 通过 [AnimatedVisibility] 控制进出场动画。
 *
 * @param modifier 修饰符
 * @param show 是否显示
 * @param isSeeking 是否正在 seek
 * @param goTime seek 预览位置（毫秒）
 * @param seekerState 进度条状态
 * @param title 视频标题
 * @param clock 时钟（hour, minute）
 * @param authorName UP 主名称，空串时不显示
 * @param onlineWatching 同时观看人数文案（空串时不显示）
 * @param videoShot 缩略图数据（为 null 时不显示预览）
 * @param videoShotCache 缩略图缓存
 * @param isPgc 是否来自番剧（为 true 时隐藏详情/UP/相关视频按钮）
 * @param danmakuEnabled 弹幕是否开启
 * @param isLooping 是否循环播放
 * @param onDirectionLeft seek 左移回调
 * @param onDirectionRight seek 右移回调
 * @param onSeekGoTime 确认 seek 回调
 * @param onSeekToPosition 触屏拖拽/点击进度条时 seek 到指定位置（毫秒）
 * @param onPlayPause 播放/暂停回调
 * @param onDanmakuSwitchChange 弹幕开关回调
 * @param onShowSettings 打开设置回调
 * @param onShowRelatedVideos 打开相关视频回调
 * @param onGoToVideoInfo 跳转视频详情回调
 * @param onToggleLoop 切换循环回调
 * @param onGoToUpPage 跳转 UP 主页面回调
 * @param onShowInteraction 打开视频交互弹窗回调
 * @param onShowComments 打开评论弹窗回调
 * @param onShowVideoList 打开选集回调；为 null 时不显示入口
 * @param authorAvatar UP 主头像地址，空串时显示通用头像
 * @param playCount 服务端播放量的展示文案，空串时隐藏
 * @param commentCount 服务端评论数的展示文案，空串时隐藏
 * @param publishDate 实际发布日期的展示文案，空串时隐藏
 * @param isPlaying 当前是否正在播放，用于进度旁的状态图标
 * @param onShowPlayerMenu 直接打开指定设置分类；未提供时回退到完整设置
 * @param onShowPictureSetting 直接打开音轨子项；未提供时回退到画质分类
 * @param onShowDebugSettings 打开调试设置；未提供时回退到完整设置
 * @param onOverlayVisibilityChange 更多弹层可见性变化，用于暂停根控制器的自动隐藏计时
 * @param onPlaybackKeyEvent 将更多独立窗口中的播放/暂停媒体键交还根控制器
 * @param isCourse 课程保留简介与选集，隐藏仅 UGC 可用的 UP、互动、相关视频和普通评论
 */
@Composable
fun ControllerVideoInfo(
    modifier: Modifier = Modifier,
    show: Boolean,
    isSeeking: Boolean,
    goTime: Long,
    seekerState: SeekerState,
    title: String,
    clock: Pair<Int, Int>,
    onlineWatching: String,
    videoShot: VideoShot?,
    videoShotCache: VideoShotImageCache,
    isPgc: Boolean,
    danmakuEnabled: Boolean,
    isLooping: Boolean,
    onDirectionLeft: () -> Unit,
    onDirectionRight: () -> Unit,
    onSeekGoTime: () -> Unit,
    onSeekToPosition: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onDanmakuSwitchChange: () -> Unit,
    onShowSettings: () -> Unit,
    onShowRelatedVideos: () -> Unit,
    onGoToVideoInfo: () -> Unit,
    onToggleLoop: () -> Unit,
    onGoToUpPage: () -> Unit,
    onShowInteraction: () -> Unit,
    onShowComments: () -> Unit,
    authorName: String = "",
    onShowVideoList: (() -> Unit)? = null,
    authorAvatar: String = "",
    playCount: String = "",
    commentCount: String = "",
    publishDate: String = "",
    isPlaying: Boolean = false,
    onShowPlayerMenu: ((VideoPlayerMenuNavItem) -> Unit)? = null,
    onShowPictureSetting: ((VideoPlayerPictureMenuItem) -> Unit)? = null,
    onShowDebugSettings: (() -> Unit)? = null,
    onOverlayVisibilityChange: (Boolean) -> Unit = {},
    onPlaybackKeyEvent: (KeyEvent) -> Boolean = { false },
    isCourse: Boolean = false,
) {
    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = show && onlineWatching.isNotBlank(),
            modifier = Modifier.align(Alignment.TopStart).padding(start = 40.dp, top = 32.dp),
        ) {
            Row(
                modifier =
                    Modifier
                        .background(Color.Black.copy(alpha = 0.26f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(TvIcons.Watching, contentDescription = null, modifier = Modifier.size(12.dp), tint = Color.White)
                Text("${onlineWatching}人正在看", style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
        AnimatedVisibility(
            modifier = Modifier.align(Alignment.BottomCenter),
            visible = show,
            enter = expandVertically(expandFrom = Alignment.Bottom),
            exit = shrinkVertically(shrinkTowards = Alignment.Bottom),
            label = "ControllerBottomVideoInfo",
        ) {
            ControllerVideoInfoBottom(
                modifier =
                    Modifier
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.54f),
                                    Color.Black.copy(alpha = 0.68f),
                                ),
                            ),
                        ).padding(top = 56.dp, bottom = 18.dp),
                isSeeking = isSeeking,
                goTime = goTime,
                seekerState = seekerState,
                videoShot = videoShot,
                videoShotCache = videoShotCache,
                isPgc = isPgc,
                isCourse = isCourse,
                danmakuEnabled = danmakuEnabled,
                isLooping = isLooping,
                onDirectionLeft = onDirectionLeft,
                onDirectionRight = onDirectionRight,
                onSeekGoTime = onSeekGoTime,
                onSeekToPosition = onSeekToPosition,
                onPlayPause = onPlayPause,
                onDanmakuSwitchChange = onDanmakuSwitchChange,
                onShowSettings = onShowSettings,
                onShowRelatedVideos = onShowRelatedVideos,
                onGoToVideoInfo = onGoToVideoInfo,
                onToggleLoop = onToggleLoop,
                onGoToUpPage = onGoToUpPage,
                onShowInteraction = onShowInteraction,
                onShowComments = onShowComments,
                onShowVideoList = onShowVideoList,
                title = title,
                clock = clock,
                authorName = authorName,
                authorAvatar = authorAvatar,
                playCount = playCount,
                commentCount = commentCount,
                publishDate = publishDate,
                isPlaying = isPlaying,
                onShowPlayerMenu = onShowPlayerMenu,
                onShowPictureSetting = onShowPictureSetting,
                onShowDebugSettings = onShowDebugSettings,
                onOverlayVisibilityChange = onOverlayVisibilityChange,
                onPlaybackKeyEvent = onPlaybackKeyEvent,
            )
        }
    }
}

/**
 * 播放信息区：两行标题、UP 主头像与实际播放量、评论数、日期。
 *
 * 由 [ControllerVideoInfo] 放在底部进度条上方，沿用原名称以保持调用兼容。
 * @param onlineWatching 同时观看人数文案（服务端预格式化，如 "9.4万+"），空串时不显示。
 * @param authorName UP 主名称，空串时不显示。
 * @param authorAvatar UP 主头像地址。
 * @param playCount 播放量展示文案，空串时隐藏。
 * @param commentCount 评论数展示文案，空串时隐藏。
 * @param publishDate 发布日期展示文案，空串时隐藏。
 * @param showClock 是否显示时钟；播放器主控制层关闭此兼容项。
 * @param horizontalPadding 信息区的水平内边距。
 */
@Composable
fun ControllerVideoInfoTop(
    modifier: Modifier = Modifier,
    title: String,
    clock: Pair<Int, Int>,
    onlineWatching: String,
    authorName: String = "",
    authorAvatar: String = "",
    playCount: String = "",
    commentCount: String = "",
    publishDate: String = "",
    showClock: Boolean = true,
    horizontalPadding: Dp = 40.dp,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = title,
                modifier = Modifier.widthIn(max = 400.dp),
                style =
                    MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 25.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.SemiBold,
                        shadow = Shadow(color = Color.Black, blurRadius = 2f),
                    ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                if (authorName.isNotBlank()) {
                    if (authorAvatar.isNotBlank()) {
                        AsyncImage(
                            model = authorAvatar,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(19.dp).clip(CircleShape),
                        )
                    } else {
                        Icon(TvIcons.Account, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    MetadataText(authorName)
                }
                if (playCount.isNotBlank() || commentCount.isNotBlank() || publishDate.isNotBlank()) {
                    if (authorName.isNotBlank()) MetadataText("│")
                    if (playCount.isNotBlank()) MetadataItem(TvIcons.PlayCount, playCount)
                    if (commentCount.isNotBlank()) MetadataItem(TvIcons.Comments, commentCount)
                    if (publishDate.isNotBlank()) MetadataItem(TvIcons.Calendar, publishDate)
                }
                if (onlineWatching.isNotBlank()) MetadataItem(TvIcons.Watching, "${onlineWatching}人正在看")
            }
        }
        if (showClock) Clock(hour = clock.first, minute = clock.second)
    }
}

@Composable
private fun MetadataItem(
    icon: ImageVector,
    text: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(12.dp), tint = Color.White.copy(alpha = 0.72f))
        MetadataText(text)
    }
}

@Composable
private fun MetadataText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
        color = Color.White.copy(alpha = 0.74f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * 控制器底部信息：标题与六个设置入口、可遥控进度条、简介和选集标签。
 *
 * 原有播放、弹幕开关、UP 主、相关视频、循环、交互与评论操作收在「更多」中，
 * 弹层关闭后恢复「更多」焦点。方向上进入设置，下进入标签，返回进度后左右仍控制 seek。
 * 未提供直接分类回调时，设置入口仍可通过完整设置菜单访问。
 */
@Composable
fun ControllerVideoInfoBottom(
    modifier: Modifier = Modifier,
    isSeeking: Boolean,
    goTime: Long,
    seekerState: SeekerState,
    videoShot: VideoShot?,
    videoShotCache: VideoShotImageCache,
    isPgc: Boolean,
    danmakuEnabled: Boolean,
    isLooping: Boolean,
    onDirectionLeft: () -> Unit,
    onDirectionRight: () -> Unit,
    onSeekGoTime: () -> Unit,
    onSeekToPosition: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onDanmakuSwitchChange: () -> Unit,
    onShowSettings: () -> Unit,
    onShowRelatedVideos: () -> Unit,
    onGoToVideoInfo: () -> Unit,
    onToggleLoop: () -> Unit,
    onGoToUpPage: () -> Unit,
    onShowInteraction: () -> Unit,
    onShowComments: () -> Unit,
    onShowVideoList: (() -> Unit)? = null,
    title: String = "",
    clock: Pair<Int, Int> = 0 to 0,
    authorName: String = "",
    authorAvatar: String = "",
    playCount: String = "",
    commentCount: String = "",
    publishDate: String = "",
    isPlaying: Boolean = false,
    onShowPlayerMenu: ((VideoPlayerMenuNavItem) -> Unit)? = null,
    onShowPictureSetting: ((VideoPlayerPictureMenuItem) -> Unit)? = null,
    onShowDebugSettings: (() -> Unit)? = null,
    onOverlayVisibilityChange: (Boolean) -> Unit = {},
    onPlaybackKeyEvent: (KeyEvent) -> Boolean = { false },
    isCourse: Boolean = false,
) {
    val seekFocusRequester = remember { FocusRequester() }
    val controlsFocusRequester = remember { FocusRequester() }
    val tabsFocusRequester = remember { FocusRequester() }
    val moreFocusRequester = remember { FocusRequester() }
    val focusSaver = rememberFocusSaver()
    val initialFocusKey = remember { focusSaver.savedKeyValue() }
    focusSaver.RestoreFocus()
    var isSeekFocused by remember { mutableStateOf(false) }
    var showMoreActions by remember { mutableStateOf(false) }
    var restoreMoreFocus by remember { mutableStateOf(false) }
    val currentOnOverlayVisibilityChange by rememberUpdatedState(onOverlayVisibilityChange)
    val hostWindowInfo = LocalWindowInfo.current

    LaunchedEffect(showMoreActions) {
        currentOnOverlayVisibilityChange(showMoreActions)
    }
    DisposableEffect(Unit) {
        // Popup 位于独立窗口，按键不会经过根控制器；卸载时也必须解除自动隐藏暂停。
        onDispose { currentOnOverlayVisibilityChange(false) }
    }

    LaunchedEffect(Unit) {
        if (initialFocusKey.isEmpty()) {
            delay(50)
            runCatching { seekFocusRequester.requestFocus() }
        }
    }
    LaunchedEffect(showMoreActions) {
        if (!showMoreActions && restoreMoreFocus) {
            // 原窗口的焦点恢复晚于 Popup 的组合卸载，不能仅等一帧就放弃。
            while (true) {
                snapshotFlow { hostWindowInfo.isWindowFocused }.first { it }
                withFrameNanos { }
                if (runCatching { moreFocusRequester.requestFocus() }.getOrDefault(false)) break
            }
            restoreMoreFocus = false
        }
    }
    val dismissMore = { showMoreActions = false }
    val openCategory: (VideoPlayerMenuNavItem) -> Unit = { category ->
        if (onShowPlayerMenu != null) onShowPlayerMenu(category) else onShowSettings()
    }
    val openPicture: (VideoPlayerPictureMenuItem) -> Unit = { setting ->
        if (onShowPictureSetting !=
            null
        ) {
            onShowPictureSetting(setting)
        } else {
            openCategory(VideoPlayerMenuNavItem.Picture)
        }
    }
    val icons =
        listOf(
            ControllerIcon(TvIcons.Danmaku, "弹幕设置", { openCategory(VideoPlayerMenuNavItem.Danmaku) }),
            ControllerIcon(PlayerControlIcons.Speed, "倍速设置", { openCategory(VideoPlayerMenuNavItem.PlaySpeed) }),
            ControllerIcon(PlayerControlIcons.Quality, "画质设置", { openCategory(VideoPlayerMenuNavItem.Picture) }),
            ControllerIcon(TvIcons.Subtitle, "字幕设置", { openCategory(VideoPlayerMenuNavItem.ClosedCaption) }),
            ControllerIcon(PlayerControlIcons.Debug, "调试设置", { (onShowDebugSettings ?: onShowSettings)() }),
            ControllerIcon(PlayerControlIcons.Audio, "音轨设置", { openPicture(VideoPlayerPictureMenuItem.Audio) }),
        )
    val extraActions =
        buildList {
            add(ControllerIcon(if (isPlaying) TvIcons.Pause else TvIcons.Play, "播放/暂停", onPlayPause))
            val switchIcon = if (danmakuEnabled) TvIcons.Danmaku else TvIcons.DanmakuOff
            add(ControllerIcon(switchIcon, "弹幕开关", onDanmakuSwitchChange, danmakuEnabled))
            if (!isPgc && !isCourse) {
                add(ControllerIcon(TvIcons.Up, "up主页", onGoToUpPage))
                add(ControllerIcon(TvIcons.Subscriptions, "相关视频", onShowRelatedVideos))
            }
            add(ControllerIcon(TvIcons.RepeatOne, "循环播放", onToggleLoop, isLooping))
            if (!isCourse) {
                add(ControllerIcon(TvIcons.Interaction, "交互", onShowInteraction))
                add(ControllerIcon(TvIcons.Comments, "评论", onShowComments))
            }
            add(ControllerIcon(TvIcons.Settings, "打开设置", onShowSettings))
        }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (isSeeking && videoShot != null) {
            VideoShot(
                modifier = Modifier.padding(horizontal = 48.dp),
                videoShot = videoShot,
                imageCache = videoShotCache,
                position = goTime,
                duration = seekerState.totalDuration,
                coercedOffset = (-24).dp,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 4.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (title.isNotBlank()) {
                ControllerVideoInfoTop(
                    modifier = Modifier.weight(1f),
                    title = title,
                    clock = clock,
                    onlineWatching = "",
                    authorName = authorName,
                    authorAvatar = authorAvatar,
                    playCount = playCount,
                    commentCount = commentCount,
                    publishDate = publishDate,
                    showClock = false,
                    horizontalPadding = 0.dp,
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            Row(
                modifier =
                    Modifier.onPreviewKeyEvent {
                        when (it.key) {
                            Key.DirectionDown -> {
                                if (it.type == KeyEventType.KeyDown) seekFocusRequester.requestFocus()
                                true
                            }
                            Key.DirectionUp -> true
                            else -> false
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                icons.forEachIndexed { index, item ->
                    key(item.description) {
                        ControllerCircle(
                            item = item,
                            modifier =
                                Modifier
                                    .then(
                                        if (index == 0) Modifier.focusRequester(controlsFocusRequester) else Modifier,
                                    ).focusSaverItem(focusSaver, "player_${item.description}"),
                        )
                    }
                }
            }
        }
        Row(
            modifier =
                Modifier
                    .padding(horizontal = 40.dp)
                    .heightIn(min = 24.dp)
                    .semantics { contentDescription = "播放进度" }
                    .focusRequester(seekFocusRequester)
                    .focusSaverItem(focusSaver, "player_seek")
                    .pointerInput(seekerState.totalDuration) {
                        awaitEachGesture {
                            val firstDown = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            firstDown.consume()
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull() ?: break
                                val width = size.width.toFloat()
                                if ((!change.pressed || change.positionChanged()) &&
                                    width > 0 &&
                                    seekerState.totalDuration > 0
                                ) {
                                    val ratio = (change.position.x / width).coerceIn(0f, 1f)
                                    onSeekToPosition((ratio * seekerState.totalDuration).toLong())
                                    change.consume()
                                }
                                if (!change.pressed) break
                            }
                        }
                    }.onKeyEvent {
                        when (it.key) {
                            Key.DirectionCenter, Key.Enter, Key.Spacebar -> {
                                if (it.type == KeyEventType.KeyDown) {
                                    if (isSeeking) onSeekGoTime() else onPlayPause()
                                }
                                true
                            }
                            Key.DirectionLeft, Key.MediaRewind -> {
                                if (it.type == KeyEventType.KeyDown) onDirectionLeft()
                                true
                            }
                            Key.DirectionRight, Key.MediaFastForward -> {
                                if (it.type == KeyEventType.KeyDown) onDirectionRight()
                                true
                            }
                            Key.DirectionUp -> {
                                if (it.type == KeyEventType.KeyDown) controlsFocusRequester.requestFocus()
                                true
                            }
                            Key.DirectionDown -> {
                                if (it.type == KeyEventType.KeyDown) tabsFocusRequester.requestFocus()
                                true
                            }
                            else -> false
                        }
                    }.onFocusChanged { isSeekFocused = it.isFocused }
                    .focusable(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VideoProgressSeek(
                modifier = Modifier.fillMaxWidth().graphicsLayer(scaleY = if (isSeekFocused) 1f else 0.5f),
                duration = seekerState.totalDuration,
                position = if (isSeeking) goTime else seekerState.currentTime,
                bufferedPercentage = seekerState.bufferedPercentage,
                isPersistentSeek = false,
            )
        }
        val currentTime = if (isSeeking) goTime else seekerState.currentTime
        val fraction =
            if (seekerState.totalDuration > 0) {
                (currentTime.toFloat() / seekerState.totalDuration).coerceIn(0f, 1f)
            } else {
                0f
            }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Spacer(Modifier.weight(fraction.coerceAtLeast(0.0001f)))
            Text(currentTime.formatHourMinSec(), color = Color.White, style = MaterialTheme.typography.bodySmall)
            Icon(
                imageVector = if (isPlaying) TvIcons.Pause else TvIcons.Play,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = Color.White,
            )
            Spacer(Modifier.weight((1f - fraction).coerceAtLeast(0.0001f)))
            Text(
                text = "-${(seekerState.totalDuration - currentTime).coerceAtLeast(0).formatHourMinSec()}",
                color = Color.White.copy(alpha = 0.8f),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 40.dp)
                    .padding(top = 10.dp)
                    .focusRequester(tabsFocusRequester)
                    .onPreviewKeyEvent {
                        if (it.key == Key.DirectionUp) {
                            if (it.type == KeyEventType.KeyDown) seekFocusRequester.requestFocus()
                            true
                        } else {
                            false
                        }
                    },
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!isPgc) {
                ControllerTab("简介", "视频信息", onGoToVideoInfo, Modifier.focusSaverItem(focusSaver, "player_info"))
            }
            if (onShowVideoList != null) {
                ControllerTab("选集", "选集", onShowVideoList, Modifier.focusSaverItem(focusSaver, "player_episodes"))
            }
            ControllerTab(
                label = "更多",
                description = "更多操作",
                onClick = {
                    restoreMoreFocus = true
                    showMoreActions = true
                },
                modifier = Modifier.focusRequester(moreFocusRequester).focusSaverItem(focusSaver, "player_more"),
            )
        }
    }
    if (showMoreActions) {
        PlayerMoreActions(
            actions = extraActions,
            onDismiss = dismissMore,
            onActionSelected = { item ->
                // 导航动作可能已将焦点交给相关视频或另一个弹层，不能下一帧再抢回。
                restoreMoreFocus = false
                showMoreActions = false
                item.action()
            },
            onPlaybackKeyEvent = onPlaybackKeyEvent,
        )
    }
}

@Composable
private fun ControllerCircle(
    item: ControllerIcon,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.size(32.dp).touchClickable(onClick = item.action),
        onClick = item.action,
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = 0.14f),
                contentColor = Color.White.copy(alpha = 0.92f),
                focusedContainerColor = Color.White,
                focusedContentColor = Color.Black,
            ),
    ) {
        Icon(item.icon, contentDescription = item.description, modifier = Modifier.padding(7.dp))
    }
}

@Composable
private fun ControllerTab(
    label: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = description }.touchClickable(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = Color.White.copy(alpha = 0.65f),
                focusedContainerColor = Color.White,
                focusedContentColor = Color.Black,
            ),
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun PlayerMoreActions(
    actions: List<ControllerIcon>,
    onDismiss: () -> Unit,
    onActionSelected: (ControllerIcon) -> Unit,
    onPlaybackKeyEvent: (KeyEvent) -> Boolean,
) {
    Popup(
        alignment = Alignment.BottomStart,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        RegisterAppRemoteWindow(onBack = onDismiss)
        val firstActionFocusRequester = remember { FocusRequester() }
        val windowInfo = LocalWindowInfo.current
        var firstActionLaidOut by remember { mutableStateOf(false) }
        LaunchedEffect(windowInfo) {
            // Popup 使用独立 Android 窗口；宿主的一帧不代表此窗口已挂载并可获焦。
            // 仅执行一次初始化，成功后退出，避免正常上下移动时再次抢回首项。
            while (true) {
                snapshotFlow { windowInfo.isWindowFocused && firstActionLaidOut }.first { it }
                withFrameNanos { }
                if (runCatching { firstActionFocusRequester.requestFocus() }.getOrDefault(false)) break
            }
        }
        Column(
            modifier =
                Modifier
                    .padding(start = 40.dp, bottom = 50.dp)
                    .widthIn(min = 220.dp, max = 300.dp)
                    .background(Color(0xED34343A), RoundedCornerShape(20.dp))
                    .padding(8.dp)
                    .onPreviewKeyEvent {
                        when (it.key) {
                            Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> onPlaybackKeyEvent(it)
                            Key.Back, Key.Escape -> {
                                if (it.type == KeyEventType.KeyDown) onDismiss()
                                true
                            }
                            else -> false
                        }
                    },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            actions.forEachIndexed { index, item ->
                key(item.description) {
                    Surface(
                        onClick = { onActionSelected(item) },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .then(
                                    if (index == 0) {
                                        Modifier.focusRequester(firstActionFocusRequester).onGloballyPositioned {
                                            firstActionLaidOut = true
                                        }
                                    } else {
                                        Modifier
                                    },
                                ).touchClickable(onClick = {
                                    onActionSelected(item)
                                }),
                        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                        colors =
                            ClickableSurfaceDefaults.colors(
                                containerColor = Color.Transparent,
                                contentColor = Color.White.copy(alpha = 0.88f),
                                focusedContainerColor = Color.White,
                                focusedContentColor = Color.Black,
                            ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(item.icon, contentDescription = item.description, modifier = Modifier.size(18.dp))
                            Text(item.description, style = MaterialTheme.typography.bodyMedium)
                            if (item.selected) {
                                Spacer(Modifier.weight(1f))
                                Text("✓", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 操作按钮数据三元组。
 */
private data class ControllerIcon(
    val icon: ImageVector,
    val description: String,
    val action: () -> Unit,
    val selected: Boolean = false,
)

/**
 * 时钟组件。
 */
@Composable
private fun Clock(
    modifier: Modifier = Modifier,
    hour: Int,
    minute: Int,
) {
    Text(
        modifier = modifier,
        color = Color.White.copy(alpha = 0.5f),
        style = MaterialTheme.typography.bodySmall,
        text = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}",
    )
}

// region Previews

@Preview(showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun ControllerVideoInfoPreview() {
    BVTheme {
        ControllerVideoInfo(
            show = true,
            isSeeking = false,
            goTime = 0L,
            seekerState =
                SeekerState(
                    totalDuration = 600_000L,
                    currentTime = 120_000L,
                    bufferedPercentage = 50,
                ),
            title = "示例视频标题",
            clock = Pair(14, 30),
            onlineWatching = "9.4万+",
            videoShot = null,
            videoShotCache = VideoShotImageCache(),
            isPgc = false,
            danmakuEnabled = true,
            isLooping = false,
            onDirectionLeft = {},
            onDirectionRight = {},
            onSeekGoTime = {},
            onSeekToPosition = {},
            onPlayPause = {},
            onDanmakuSwitchChange = {},
            onShowSettings = {},
            onShowRelatedVideos = {},
            onGoToVideoInfo = {},
            onToggleLoop = {},
            onGoToUpPage = {},
            onShowInteraction = {},
            onShowComments = {},
        )
    }
}

// endregion
