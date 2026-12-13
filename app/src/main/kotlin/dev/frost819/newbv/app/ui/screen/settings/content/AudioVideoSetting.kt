package dev.frost819.newbv.app.ui.screen.settings.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import dev.frost819.newbv.BuildConfig
import dev.frost819.newbv.app.entity.player.shortcut.PlayerCustomShortcutsCodec
import dev.frost819.newbv.app.ui.component.settings.CommonPlaySpeedsDialog
import dev.frost819.newbv.app.ui.component.settings.OptionDialog
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.app.ui.component.settings.SettingSectionTitle
import dev.frost819.newbv.app.ui.component.settings.SettingSwitchListItem
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import dev.frost819.newbv.app.ui.component.settings.displayName
import dev.frost819.newbv.data.datastore.Audio
import dev.frost819.newbv.data.datastore.PlaySpeed
import dev.frost819.newbv.data.datastore.PlaybackSettingsSnapshot
import dev.frost819.newbv.data.datastore.PlaybackSpeeds
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.Resolution
import dev.frost819.newbv.data.datastore.VideoCodec
import dev.frost819.newbv.player.WidevineConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 音视频设置页。
 *
 * 画质、编码、音质、倍速、快捷键和播放器高级设置。
 */
@Composable
fun AudioVideoSetting(modifier: Modifier = Modifier) {
    AudioVideoSettingsContent(modifier = modifier, resetSettings = { Prefs.resetPlaybackSettingsToDefaults() })
}

/** 本页显示一次提交的完整快照；可替换事务边界以验证等待、失败和重试的真实界面。 */
@Composable
internal fun AudioVideoSettingsContent(
    modifier: Modifier = Modifier,
    probe: (suspend (WidevineConfig) -> Map<String, String>)? = null,
    resetSettings: suspend () -> Result<PlaybackSettingsSnapshot>,
) {
    var showResolutionDialog by remember { mutableStateOf(false) }
    var showAudioCodecDialog by remember { mutableStateOf(false) }
    var showVideoCodecDialog by remember { mutableStateOf(false) }
    var showPlaySpeedDialog by remember { mutableStateOf(false) }
    var showCommonSpeedsDialog by remember { mutableStateOf(false) }
    var showFrameRateLimitDialog by remember { mutableStateOf(false) }
    var showPlayerCustomShortcutsDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var resetPending by remember { mutableStateOf(false) }
    var resetFailed by remember { mutableStateOf(false) }
    var restoreEpoch by remember { mutableIntStateOf(0) }
    var resetLaidOut by remember { mutableStateOf(false) }
    val resetRequester = remember { FocusRequester() }
    val parentWindow = LocalWindowInfo.current
    val scope = rememberCoroutineScope()

    var playback by remember { mutableStateOf(Prefs.playbackSettingsSnapshot()) }
    val selectedResolution = playback.defaultQuality
    val selectedVideoCodec = playback.defaultVideoCodec
    val selectedAudioCodec = playback.defaultAudio
    val selectedPlaySpeed = playback.defaultPlaySpeed
    val commonSpeeds = playback.commonPlaySpeeds
    val rememberPlaySpeed = playback.rememberPlaySpeed
    val playerCustomShortcuts =
        remember(playback.playerCustomShortcuts) {
            PlayerCustomShortcutsCodec.parse(playback.playerCustomShortcuts)
        }
    val enableSoftwareVideoDecoder = playback.enableSoftwareVideoDecoder
    val showPlayerDebugInfo = playback.showPlayerDebugInfo
    val autoSelectCdn = playback.autoSelectCdn
    val frameRateLimit =
        when {
            playback.filterAbove30Fps -> FrameRateLimit.Fps30
            playback.filterAbove60Fps -> FrameRateLimit.Fps60
            else -> FrameRateLimit.Unlimited
        }

    LaunchedEffect(restoreEpoch) {
        if (restoreEpoch == 0) return@LaunchedEffect
        snapshotFlow { parentWindow.isWindowFocused && resetLaidOut }.first { it }
        var accepted = false
        while (!accepted) {
            withFrameNanos { }
            accepted = runCatching { resetRequester.requestFocus() }.getOrDefault(false)
        }
    }
    val dismissReset = {
        if (!resetPending) {
            showResetDialog = false
            restoreEpoch++
        }
    }

    SettingsColumn(modifier.onPreviewKeyEvent { resetPending }) {
        SettingSectionTitle("播放设置")
        SettingListItem(
            title = "默认分辨率",
            supportText = "当前：${selectedResolution.displayName}",
            onClick = { showResolutionDialog = true },
        )
        SettingListItem(
            title = "默认视频编码",
            supportText = "当前：${selectedVideoCodec.displayName}",
            onClick = { showVideoCodecDialog = true },
        )
        SettingListItem(
            title = "帧率上限",
            supportText = "${frameRateLimit.displayName}；按已知帧率过滤，未知帧率 / 试看流保留。下次加载或重试生效",
            onClick = { showFrameRateLimitDialog = true },
        )
        SettingListItem(
            title = "默认音质",
            supportText = "当前：${selectedAudioCodec.displayName}",
            onClick = { showAudioCodecDialog = true },
        )
        SettingListItem(
            title = "默认播放速度",
            supportText = "当前：${selectedPlaySpeed.displayName}",
            onClick = { showPlaySpeedDialog = true },
        )
        SettingListItem(
            title = "常用倍速",
            supportText = "当前：${commonSpeeds.joinToString(", ", transform = PlaybackSpeeds::label)}",
            onClick = { showCommonSpeedsDialog = true },
        )
        SettingSwitchListItem(
            title = "沿用上次播放倍速",
            supportText = "新播放器使用上次选择的倍速；关闭后使用默认播放速度",
            checked = rememberPlaySpeed,
            onCheckedChange = {
                Prefs.rememberPlaySpeed = it
                playback = Prefs.playbackSettingsSnapshot()
            },
        )
        SettingSectionTitle("遥控器")
        SettingListItem(
            title = "自定义播放快捷键",
            supportText = "当前：${playerCustomShortcuts.size} 个绑定",
            onClick = { showPlayerCustomShortcutsDialog = true },
        )
        SettingSectionTitle("高级设置")
        SettingSwitchListItem(
            title = "软解视频",
            supportText = "点播优先使用软件解码器；无可用软件解码器时回退硬解，4K 性能可能降低",
            checked = enableSoftwareVideoDecoder,
            onCheckedChange = {
                Prefs.enableSoftwareVideoDecoder = it
                playback = Prefs.playbackSettingsSnapshot()
            },
        )
        SettingSwitchListItem(
            title = "播放器调试信息",
            supportText = "在播放画面上显示分辨率、编码、码率等信息",
            checked = showPlayerDebugInfo,
            onCheckedChange = {
                Prefs.showPlayerDebugInfo = it
                playback = Prefs.playbackSettingsSnapshot()
            },
        )
        SettingSwitchListItem(
            title = "自动选择最优 CDN",
            supportText = "起播前对候选节点测速并选择最快者，失败时自动切换；可能略微增加起播等待",
            checked = autoSelectCdn,
            onCheckedChange = {
                Prefs.autoSelectCdn = it
                playback = Prefs.playbackSettingsSnapshot()
            },
        )
        WidevineSetting(playback.widevineProvisioning) {
            Prefs.widevineProvisioning = it
            playback = Prefs.playbackSettingsSnapshot()
        }
        if (BuildConfig.DEBUG) {
            WidevineDiagnosticSetting(playback.widevineProvisioning, probe)
        }
        SettingListItem(
            modifier =
                Modifier
                    .testTag("playback_reset_defaults")
                    .focusRequester(resetRequester)
                    .onGloballyPositioned { resetLaidOut = true },
            title = "恢复播放默认设置",
            supportText = "",
            onClick = {
                resetFailed = false
                showResetDialog = true
            },
            trailingContent = {},
        )
    }

    if (showResetDialog) {
        PlaybackResetDialog(
            pending = resetPending,
            failed = resetFailed,
            onDismiss = dismissReset,
            onConfirm = {
                if (!resetPending) {
                    resetPending = true
                    resetFailed = false
                    scope.launch {
                        try {
                            val result = resetSettings()
                            val cause = result.exceptionOrNull()
                            if (cause is CancellationException) throw cause
                            result.fold(
                                onSuccess = {
                                    playback = it
                                    showResetDialog = false
                                    restoreEpoch++
                                },
                                onFailure = { resetFailed = true },
                            )
                        } finally {
                            resetPending = false
                        }
                    }
                }
            },
        )
    }

    if (showResolutionDialog) {
        OptionDialog(
            options =
                (
                    listOf(Resolution.HighestAvailable) +
                        Resolution.entries.filterNot { it == Resolution.HighestAvailable }
                ).toTypedArray(),
            selectedOption = selectedResolution,
            onDismiss = { showResolutionDialog = false },
            onSelect = {
                Prefs.defaultQuality = it
                playback = Prefs.playbackSettingsSnapshot()
            },
            getDisplayName = { it.displayName },
        )
    }

    if (showFrameRateLimitDialog) {
        OptionDialog(
            options = FrameRateLimit.entries.toTypedArray(),
            selectedOption = frameRateLimit,
            onDismiss = { showFrameRateLimitDialog = false },
            onSelect = {
                Prefs.filterAbove60Fps = it.filterAbove60Fps
                Prefs.filterAbove30Fps = it.filterAbove30Fps
                playback = Prefs.playbackSettingsSnapshot()
            },
            getDisplayName = { it.displayName },
        )
    }

    if (showVideoCodecDialog) {
        OptionDialog(
            options = VideoCodec.entries.toTypedArray(),
            selectedOption = selectedVideoCodec,
            onDismiss = { showVideoCodecDialog = false },
            onSelect = {
                Prefs.defaultVideoCodec = it
                playback = Prefs.playbackSettingsSnapshot()
            },
            getDisplayName = { it.displayName },
        )
    }

    if (showAudioCodecDialog) {
        OptionDialog(
            options = Audio.entries.toTypedArray(),
            selectedOption = selectedAudioCodec,
            onDismiss = { showAudioCodecDialog = false },
            onSelect = {
                Prefs.defaultAudio = it
                playback = Prefs.playbackSettingsSnapshot()
            },
            getDisplayName = { it.displayName },
        )
    }

    if (showPlaySpeedDialog) {
        OptionDialog(
            options = PlaySpeed.entries.sortedBy { it.speed }.toTypedArray(),
            selectedOption = selectedPlaySpeed,
            onDismiss = { showPlaySpeedDialog = false },
            onSelect = {
                Prefs.defaultPlaySpeed = it
                playback = Prefs.playbackSettingsSnapshot()
            },
            getDisplayName = { it.displayName },
        )
    }

    if (showCommonSpeedsDialog) {
        CommonPlaySpeedsDialog(
            speeds = commonSpeeds,
            onSpeedsChange = {
                Prefs.commonPlaySpeeds = it
                playback = Prefs.playbackSettingsSnapshot()
            },
            onDismiss = { showCommonSpeedsDialog = false },
        )
    }

    if (showPlayerCustomShortcutsDialog) {
        PlayerCustomShortcutsDialog(
            onDismiss = { showPlayerCustomShortcutsDialog = false },
            onShortcutsChanged = { playback = Prefs.playbackSettingsSnapshot() },
        )
    }
}

/** 映射既有过滤标记；旧配置双开时按原消费逻辑展示 30fps。 */
private enum class FrameRateLimit(
    val displayName: String,
    val filterAbove60Fps: Boolean,
    val filterAbove30Fps: Boolean,
) {
    Unlimited("不限制", false, false),
    Fps60("最高60fps", true, false),
    Fps30("最高30fps", false, true),
}
