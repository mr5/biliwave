package dev.frost819.newbv.app.util

import dev.frost819.newbv.biliapi.entity.PlayData
import dev.frost819.newbv.data.datastore.VideoCodec

/**
 * 本应用按实际帧率过滤轨道：大于阈值才排除，两开关同时启用时使用较低的 30fps。
 *
 * 未提供有效帧率的 DASH / DURL 试看流保留，不能据此承诺帧率上限或解码能力。
 * 两项默认关闭时直接保留原播放数据和编码表。
 */
internal data class FrameRateFilter(
    val above60: Boolean = false,
    val above30: Boolean = false,
) {
    /** 是否启用了任一帧率条件。 */
    val enabled: Boolean get() = above60 || above30

    private val maximum: Double?
        get() =
            when {
                above30 -> 30.0
                above60 -> 60.0
                else -> null
            }

    /** 实际帧率不高于已选阈值时保留；缺失 / 非法值保持原有播放能力。 */
    fun accepts(rawFrameRate: String): Boolean {
        val limit = maximum ?: return true
        val rate = parseFrameRate(rawFrameRate) ?: return true
        return rate <= limit
    }

    /** 只保留符合策略的真实轨道；编码菜单不能保留只存在于已过滤轨道的编码。 */
    fun applyTo(data: PlayData): PlayData {
        if (!enabled) return data
        val videos = data.dashVideos.filter { accepts(it.frameRate) }
        val trackData = data.copy(dashVideos = videos, codec = emptyMap())
        val qualities = videos.map { it.quality }.toSet()
        val codecs =
            data.codec.filterKeys { it in qualities }.mapValues { (quality, values) ->
                val actual = collectCodecs(trackData, quality).toSet()
                // 旧分段试看流可能既无帧率也无可识别 codecId，保留原有编码表兜底。
                if (actual.isEmpty()) values else values.filter { VideoCodec.fromCodecString(it) in actual }
            }
        return data.copy(dashVideos = videos, codec = codecs)
    }
}

/** 解析十进制或分数帧率；空白、零、负数、NaN、无穷与无效分母均视为未知。 */
internal fun parseFrameRate(raw: String): Double? {
    val parts = raw.trim().split('/')
    val rate =
        when (parts.size) {
            1 -> parts[0].trim().toDoubleOrNull()
            2 -> {
                val numerator = parts[0].trim().toDoubleOrNull() ?: return null
                val denominator = parts[1].trim().toDoubleOrNull() ?: return null
                if (!numerator.isFinite() || !denominator.isFinite()) return null
                if (numerator <= 0.0 || denominator <= 0.0) return null
                numerator / denominator
            }
            else -> null
        }
    return rate?.takeIf { it.isFinite() && it > 0.0 }
}
