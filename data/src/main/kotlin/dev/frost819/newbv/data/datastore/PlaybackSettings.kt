package dev.frost819.newbv.data.datastore

import androidx.datastore.preferences.core.Preferences

/**
 * 播放设置页的完整快照，另含关联的上次倍速；默认值取自 Prefs 的同一组委托。
 *
 * 不包含独立连播开关、弹幕、字幕、登录、观看记录或导航偏好。
 */
data class PlaybackSettingsSnapshot(
    val defaultQuality: Resolution,
    val defaultVideoCodec: VideoCodec,
    val filterAbove60Fps: Boolean,
    val filterAbove30Fps: Boolean,
    val defaultAudio: Audio,
    val defaultPlaySpeed: PlaySpeed,
    val commonPlaySpeeds: List<Float>,
    val rememberPlaySpeed: Boolean,
    val lastPlaySpeed: Float,
    val actionAfterPlay: ActionAfterPlay,
    val playerCustomShortcuts: String,
    val enableSoftwareVideoDecoder: Boolean,
    val enableFfmpegAudioRenderer: Boolean,
    val showPlayerDebugInfo: Boolean,
    val autoSelectCdn: Boolean,
    val widevineProvisioning: String,
)

/** 本页恢复范围的显式白名单；不能按播放器前缀或全库清空扩大作用域。 */
internal val playbackSettingsKeys: List<Preferences.Key<*>> =
    listOf(
        PrefKeys.defaultQuality,
        PrefKeys.defaultVideoCodec,
        PrefKeys.filterAbove60Fps,
        PrefKeys.filterAbove30Fps,
        PrefKeys.defaultAudio,
        PrefKeys.defaultPlaySpeed,
        PrefKeys.commonPlaySpeeds,
        PrefKeys.rememberPlaySpeed,
        PrefKeys.lastPlaySpeed,
        PrefKeys.actionAfterPlay,
        PrefKeys.playerCustomShortcuts,
        PrefKeys.enableSoftwareVideoDecoder,
        PrefKeys.enableFfmpegAudioRenderer,
        PrefKeys.showPlayerDebugInfo,
        PrefKeys.autoSelectCdn,
        PrefKeys.widevineProvisioning,
    )
