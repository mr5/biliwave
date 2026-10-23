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
import dev.frost819.newbv.app.entity.player.shortcut.PlayerCustomShortcutsCodec
import dev.frost819.newbv.app.ui.component.settings.CommonPlaySpeedsDialog
import dev.frost819.newbv.app.ui.component.settings.OptionDialog
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.app.ui.component.settings.SettingSectionTitle
import dev.frost819.newbv.app.ui.component.settings.SettingSwitchListItem
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import dev.frost819.newbv.app.ui.component.settings.displayName
import dev.frost819.newbv.data.datastore.ActionAfterPlay
import dev.frost819.newbv.data.datastore.Audio
import dev.frost819.newbv.data.datastore.PlaySpeed
import dev.frost819.newbv.data.datastore.PlaybackSettingsSnapshot
import dev.frost819.newbv.data.datastore.PlaybackSpeeds
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.Resolution
import dev.frost819.newbv.data.datastore.VideoCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 音视频设置页。
 *
 * 画质/编码/音轨/倍速/播放结束动作/快捷键/软解/FFmpeg 音频。
 */
@Composable
fun AudioVideoSetting(modifier: Modifier = Modifier) {
    AudioVideoSettingsContent(modifier = modifier, resetSettings = { Prefs.resetPlaybackSettingsToDefaults() })
}

/** 本页显示一次提交的完整快照；可替换事务边界以验证等待、失败和重试的真实界面。 */
@Composable
internal fun AudioVideoSettingsContent(
    modifier: Modifier = Modifier,
    resetSettings: suspend () -> Result<PlaybackSettingsSnapshot>,
) {
    var showResolutionDialog by remember { mutableStateOf(false) }
    var showAudioCodecDialog by remember { mutableStateOf(false) }
    var showVideoCodecDialog by remember { mutableStateOf(false) }
    var showPlaySpeedDialog by remember { mutableStateOf(false) }
    var showCommonSpeedsDialog by remember { mutableStateOf(false) }
    var showActionAfterPlayDialog by remember { mutableStateOf(false) }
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
    val selectedActionAfterPlay = playback.actionAfterPlay
    val playerCustomShortcuts =
        remember(playback.playerCustomShortcuts) {
            PlayerCustomShortcutsCodec.parse(playback.playerCustomShortcuts)
        }
    val enableFfmpegAudioRenderer = playback.enableFfmpegAudioRenderer
    val enableSoftwareVideoDecoder = playback.enableSoftwareVideoDecoder
    val showPlayerDebugInfo = playback.showPlayerDebugInfo
    val autoSelectCdn = playback.autoSelectCdn
    val filterAbove60Fps = playback.filterAbove60Fps
    val filterAbove30Fps = playback.filterAbove30Fps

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
        SettingSwitchListItem(
            title = "过滤大于60帧的视频流",
            supportText = "按已知 DASH 帧率过滤；未知帧率 / 试看流保留。下次加载或重试生效",
            checked = filterAbove60Fps,
            onCheckedChange = {
                Prefs.filterAbove60Fps = it
                playback = Prefs.playbackSettingsSnapshot()
            },
        )
        SettingSwitchListItem(
            title = "过滤大于30帧的视频流",
            supportText = "旧设备卡顿时可尝试；双开按30帧。未知 / 试看保留，下次加载或重试生效",
            checked = filterAbove30Fps,
            onCheckedChange = {
                Prefs.filterAbove30Fps = it
                playback = Prefs.playbackSettingsSnapshot()
            },
        )
        SettingListItem(
            title = "默认音频编码",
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
            title = "记录上次倍速设置",
            supportText = "新播放器使用上次选择的倍速；关闭后使用默认播放速度",
            checked = rememberPlaySpeed,
            onCheckedChange = {
                Prefs.rememberPlaySpeed = it
                playback = Prefs.playbackSettingsSnapshot()
            },
        )
        SettingSectionTitle("连播与遥控器")
        SettingListItem(
            title = "播放结束动作",
            supportText = "当前：${selectedActionAfterPlay.displayName}",
            onClick = { showActionAfterPlayDialog = true },
        )
        SettingListItem(
            title = "自定义播放快捷键",
            supportText = "当前：${playerCustomShortcuts.size} 个绑定",
            onClick = { showPlayerCustomShortcutsDialog = true },
        )
        SettingSectionTitle("高级设置")
        SettingSwitchListItem(
            title = "软解视频",
            supportText = "使用软件解码器（兼容性更好但性能较低）",
            checked = enableSoftwareVideoDecoder,
            onCheckedChange = {
                Prefs.enableSoftwareVideoDecoder = it
                playback = Prefs.playbackSettingsSnapshot()
            },
        )
        SettingSwitchListItem(
            title = "FFmpeg 音频渲染",
            supportText = "使用 FFmpeg 进行音频解码渲染",
            checked = enableFfmpegAudioRenderer,
            onCheckedChange = {
                Prefs.enableFfmpegAudioRenderer = it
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

    if (showActionAfterPlayDialog) {
        OptionDialog(
            options = ActionAfterPlay.entries.toTypedArray(),
            selectedOption = selectedActionAfterPlay,
            onDismiss = { showActionAfterPlayDialog = false },
            onSelect = {
                Prefs.actionAfterPlay = it
                playback = Prefs.playbackSettingsSnapshot()
            },
            getDisplayName = { it.displayName },
        )
    }

    if (showPlayerCustomShortcutsDialog) {
        PlayerCustomShortcutsDialog(
            onDismiss = { showPlayerCustomShortcutsDialog = false },
            onShortcutsChanged = { playback = Prefs.playbackSettingsSnapshot() },
        )
    }
}
