package dev.frost819.newbv.app.ui.action.player

import dev.frost819.newbv.danmaku.entity.DanmakuType
import dev.frost819.newbv.data.datastore.Audio
import dev.frost819.newbv.data.datastore.SubtitleStyle
import dev.frost819.newbv.data.datastore.VideoCodec

/**
 * 弹幕设置动作。
 *
 * 使用 sealed interface 实现类型安全的状态更新，避免在 ViewModel 中写大量 when 分支。
 */
sealed interface DanmakuSettingAction {
    /** Change the master switch without destroying type filters. */
    data class SetEnabled(
        val enabled: Boolean,
    ) : DanmakuSettingAction

    /** Retry only the current server mask; does not reload or seek video. */
    data object RetryMask : DanmakuSettingAction

    data class SetScale(
        val scale: Float,
    ) : DanmakuSettingAction

    data class SetOpacity(
        val opacity: Float,
    ) : DanmakuSettingAction

    data class SetArea(
        val area: Float,
    ) : DanmakuSettingAction

    data class SetSpeedFactor(
        val factor: Float,
    ) : DanmakuSettingAction

    data class SetMaskEnabled(
        val enabled: Boolean,
    ) : DanmakuSettingAction

    /** 切换真实渲染字重，同时刷新引擎的文字测量与缓存。 */
    data class SetBold(
        val enabled: Boolean,
    ) : DanmakuSettingAction

    /** 切换拥挤轨道的重叠策略，同时触发引擎重新排布。 */
    data class SetAllowOverlap(
        val enabled: Boolean,
    ) : DanmakuSettingAction

    data class SetEnabledTypes(
        val types: List<DanmakuType>,
    ) : DanmakuSettingAction
}

/**
 * 字幕设置动作。
 */
sealed interface SubtitleSettingAction {
    /** 切换真实字幕渲染样式，并保留其余字重、字号、间距和背景偏好。 */
    data class SetStyle(
        val style: SubtitleStyle,
    ) : SubtitleSettingAction

    /** 切换字幕真实字重，同时作用于播放文字和设置预览。 */
    data class SetBold(
        val enabled: Boolean,
    ) : SubtitleSettingAction

    data class SetFontSize(
        val sp: Int,
    ) : SubtitleSettingAction

    data class SetOpacity(
        val opacity: Float,
    ) : SubtitleSettingAction

    data class SetBottomPadding(
        val dp: Int,
    ) : SubtitleSettingAction
}

/**
 * 媒体格式设置动作。
 */
sealed interface MediaProfileSettingAction {
    data class SetQuality(
        val qualityId: Int,
    ) : MediaProfileSettingAction

    data class SetVideoCodec(
        val codec: VideoCodec,
    ) : MediaProfileSettingAction

    data class SetAudio(
        val audio: Audio,
    ) : MediaProfileSettingAction
}
