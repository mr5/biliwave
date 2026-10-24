package dev.frost819.newbv.app.ui.component.player.menu

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import dev.frost819.newbv.app.entity.player.VideoAspectRatio
import dev.frost819.newbv.app.ui.state.player.PlayerUiState
import dev.frost819.newbv.app.viewmodel.player.VideoPlayerMenuNavItem
import dev.frost819.newbv.app.viewmodel.player.VideoPlayerPictureMenuItem
import dev.frost819.newbv.biliapi.entity.video.Subtitle
import dev.frost819.newbv.data.datastore.Audio
import dev.frost819.newbv.data.datastore.DanmakuType
import dev.frost819.newbv.data.datastore.SubtitleStyle
import dev.frost819.newbv.data.datastore.VideoCodec

/**
 * 播放器入口上方的设置浮层。
 *
 * [selectedMenu] 与 [selectedPicture] 支持圆形按钮直达分类；[showAllSettings]
 * 保留菜单键的完整设置入口。子层返回由浮层处理，根层关闭调用 [onDismiss]。
 * 所有旧设置回调保留，新增弹幕能力直接映射实际引擎配置。
 */
@Composable
@Suppress("LongParameterList")
fun MenuController(
    modifier: Modifier = Modifier,
    show: Boolean,
    uiState: PlayerUiState,
    onResolutionChange: (Int) -> Unit = {},
    onCodecChange: (VideoCodec) -> Unit = {},
    onAspectRatioChange: (VideoAspectRatio) -> Unit,
    onPlaySpeedChange: (Float) -> Unit = {},
    onAudioChange: (Audio) -> Unit,
    onDanmakuSwitchChange: (List<DanmakuType>) -> Unit,
    onDanmakuSizeChange: (Float) -> Unit,
    onDanmakuOpacityChange: (Float) -> Unit,
    onDanmakuSpeedFactorChange: (Float) -> Unit,
    onDanmakuAreaChange: (Float) -> Unit,
    onDanmakuMaskChange: (Boolean) -> Unit = {},
    onSubtitleChange: (Subtitle) -> Unit,
    onSubtitleSizeChange: (Int) -> Unit,
    onSubtitleBackgroundOpacityChange: (Float) -> Unit,
    onSubtitleBottomPadding: (Int) -> Unit,
    selectedMenu: VideoPlayerMenuNavItem = VideoPlayerMenuNavItem.PlaySpeed,
    selectedPicture: VideoPlayerPictureMenuItem? = null,
    showDebug: Boolean = false,
    showAllSettings: Boolean = false,
    onDismiss: () -> Unit = {},
    onDanmakuBoldChange: (Boolean) -> Unit = {},
    onDanmakuAllowOverlapChange: (Boolean) -> Unit = {},
    onRetry: () -> Unit = {},
    onDebugInfoChange: (Boolean) -> Unit = {},
    onPlaybackKeyEvent: (KeyEvent) -> Boolean = { false },
    onSubtitleBoldChange: (Boolean) -> Unit = {},
    onSubtitleStyleChange: (SubtitleStyle) -> Unit = {},
    onDanmakuEnabledChange: (Boolean) -> Unit = {},
    onDanmakuMaskRetry: () -> Unit = {},
    onCompatibleVideoOutputChange: (Boolean) -> Unit = {},
) {
    if (!show) return
    PlayerSettingsPopup(
        modifier = modifier,
        uiState = uiState,
        selectedMenu = selectedMenu,
        selectedPicture = selectedPicture,
        showDebug = showDebug,
        showAllSettings = showAllSettings,
        onDismiss = onDismiss,
        onPlaybackKeyEvent = onPlaybackKeyEvent,
        actions =
            PlayerMenuActions(
                resolution = onResolutionChange,
                codec = onCodecChange,
                aspectRatio = onAspectRatioChange,
                playSpeed = onPlaySpeedChange,
                audio = onAudioChange,
                danmakuTypes = onDanmakuSwitchChange,
                danmakuEnabled = onDanmakuEnabledChange,
                retryDanmakuMask = onDanmakuMaskRetry,
                danmakuSize = onDanmakuSizeChange,
                danmakuOpacity = onDanmakuOpacityChange,
                danmakuSpeed = onDanmakuSpeedFactorChange,
                danmakuArea = onDanmakuAreaChange,
                danmakuMask = onDanmakuMaskChange,
                danmakuBold = onDanmakuBoldChange,
                danmakuOverlap = onDanmakuAllowOverlapChange,
                subtitle = onSubtitleChange,
                subtitleSize = onSubtitleSizeChange,
                subtitleOpacity = onSubtitleBackgroundOpacityChange,
                subtitlePadding = onSubtitleBottomPadding,
                subtitleBold = onSubtitleBoldChange,
                subtitleStyle = onSubtitleStyleChange,
                retry = onRetry,
                debugInformation = onDebugInfoChange,
                compatibleVideoOutput = onCompatibleVideoOutputChange,
            ),
    )
}
