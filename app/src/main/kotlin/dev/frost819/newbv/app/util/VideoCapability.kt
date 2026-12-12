package dev.frost819.newbv.app.util

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.VideoCodec
import kotlin.math.floor

/**
 * 视频解码能力描述。
 *
 * 用于查询本机解码器能否处理某条 DASH 视频流。
 *
 * @property codec 视频编码。
 * @property width 视频宽度（像素）。
 * @property height 视频高度（像素）。
 * @property frameRate 帧率（fps），未知为 null。
 * @property codecs RFC 6381 编码串（如 `avc1.640034`），用于 profile/level 判定。
 */
data class VideoDecodeProfile(
    val codec: VideoCodec,
    val width: Int,
    val height: Int,
    val frameRate: Float?,
    val codecs: String?,
)

/**
 * 设备视频解码能力查询接口。
 *
 * 抽象为接口以便单测注入确定性实现（真实实现依赖 Android MediaCodec）。
 */
interface VideoCapabilityProvider {
    /**
     * 本机能否解码该视频格式。
     *
     * 判定需与播放器实际使用的解码器选择策略一致（硬解优先，用户在设置中
     * 开启软解时按软解选择器判定），避免出现「选流判可解、播放却失败」。
     *
     * @param profile 待判定的视频格式。
     * @return 可解码返回 true。
     */
    fun isDecodable(profile: VideoDecodeProfile): Boolean
}

/**
 * 基于 Media3 [MediaCodecVideoRenderer.supportsFormat] 的实现。
 *
 * 复用播放器（ExoPlayer）自身的格式支持判定，涵盖 mime、profile/level、
 * 尺寸×帧率（宏块率）等；另检查播放器首选解码器对原始方向尺寸的原生支持，
 * 避免 Media3 交换宽高后的推测支持放行实际无法正确输出的竖屏流。
 * 查询异常沿用未知时放行的策略，但已经明确得到的不支持结果不会被后续异常覆盖。
 *
 * @param context 应用上下文（查询系统解码器能力）。
 * @param useSoftwareDecoder 是否按软件解码选择器判定；默认读取用户偏好。测试可注入固定值。
 */
@OptIn(UnstableApi::class)
class MediaCodecVideoCapabilityProvider(
    private val context: Context,
    private val useSoftwareDecoder: () -> Boolean = { Prefs.enableSoftwareVideoDecoder },
) : VideoCapabilityProvider {
    private val cache = mutableMapOf<String, Boolean>()

    override fun isDecodable(profile: VideoDecodeProfile): Boolean {
        val mime = profile.codec.mimeType ?: return true
        val software = useSoftwareDecoder()
        val key =
            "$mime|${profile.width}x${profile.height}|" +
                "${profile.frameRate}|${profile.codecs}|$software"
        return cache.getOrPut(key) { query(mime, profile, software) }
    }

    private fun query(
        mime: String,
        profile: VideoDecodeProfile,
        software: Boolean,
    ): Boolean {
        val format =
            Format
                .Builder()
                .setSampleMimeType(mime)
                .setWidth(profile.width)
                .setHeight(profile.height)
                .apply { profile.frameRate?.let { setFrameRate(it) } }
                .apply { profile.codecs?.let { setCodecs(it) } }
                .build()
        val selector = if (software) softwareSelector else MediaCodecSelector.DEFAULT
        return combineVideoCapabilityChecks(
            media3 = {
                val support = MediaCodecVideoRenderer.supportsFormat(context, selector, format)
                (support and RendererCapabilities.FORMAT_SUPPORT_MASK) == C.FORMAT_HANDLED
            },
            native = {
                val capabilities = preferredDecoder(selector, format)?.capabilities?.videoCapabilities
                if (capabilities == null) {
                    true
                } else {
                    supportsNativeVideoSize(
                        profile = profile,
                        widthAlignment = capabilities.widthAlignment,
                        heightAlignment = capabilities.heightAlignment,
                        isSizeSupported = capabilities::isSizeSupported,
                        areSizeAndRateSupported = capabilities::areSizeAndRateSupported,
                    )
                }
            },
        )
    }

    private fun preferredDecoder(
        selector: MediaCodecSelector,
        format: Format,
    ): MediaCodecInfo? {
        // 与 MediaCodecVideoRenderer.getDecoderInfos 使用相同候选和排序，不能拿另一软解
        // 的大尺寸上限替首选硬解放行；DV 无显示支持时也沿用 Media3 的替代 MIME 路径。
        val alternative =
            if (format.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION && !displaySupportsDolbyVision()) {
                MediaCodecUtil.getAlternativeDecoderInfos(selector, format, false, false)
            } else {
                emptyList()
            }
        val decoders = alternative.ifEmpty { MediaCodecUtil.getDecoderInfosSoftMatch(selector, format, false, false) }
        return MediaCodecUtil.getDecoderInfosSortedByFormatSupport(decoders, format).firstOrNull()
    }

    private fun displaySupportsDolbyVision(): Boolean {
        // Android 7 以前无 HDR 查询接口，Android 7 可直接查询类型，Android 8 起保留 isHdr 检查。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val display =
            (context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)
                ?.getDisplay(Display.DEFAULT_DISPLAY) ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !display.isHdr) return false
        return display.hdrCapabilities.supportedHdrTypes.contains(Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION)
    }

    /**
     * 软件解码选择器，与 [dev.frost819.newbv.player.impl.exo.ExoMediaPlayer] 保持一致：
     * 仅选 `OMX.google.*` / `c2.android.*`，无软解时回退全部解码器。
     */
    private val softwareSelector =
        MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            val all =
                MediaCodecUtil.getDecoderInfos(
                    mimeType,
                    requiresSecureDecoder,
                    requiresTunnelingDecoder,
                )
            all
                .filter { it.name.startsWith("OMX.google.") || it.name.startsWith("c2.android.") }
                .ifEmpty { all }
        }

    /** [VideoCodec] 对应的视频 MIME 类型，未知为 null。 */
    private val VideoCodec.mimeType: String?
        get() =
            when (this) {
                VideoCodec.AVC -> "video/avc"
                VideoCodec.HEVC -> "video/hevc"
                VideoCodec.AV1 -> "video/av01"
                VideoCodec.DVH1 -> "video/dolby-vision"
            }
}

/** 合并独立能力查询：已知不支持优先于另一查询的未知或异常。 */
internal fun combineVideoCapabilityChecks(
    media3: () -> Boolean,
    native: () -> Boolean,
): Boolean {
    if (runCatching(media3).getOrNull() == false) return false
    return runCatching(native).getOrNull() != false
}

/**
 * 校验按编解码器对齐要求补齐后的原方向尺寸，绝不交换宽高。
 *
 * 未知尺寸保持原有选流策略；未知帧率仅检查尺寸。尺寸明确不支持时不再查询帧率，
 * 避免厂商在超范围帧率查询时抛异常而掩盖这个已知结果。
 */
internal fun supportsNativeVideoSize(
    profile: VideoDecodeProfile,
    widthAlignment: Int,
    heightAlignment: Int,
    isSizeSupported: (Int, Int) -> Boolean,
    areSizeAndRateSupported: (Int, Int, Double) -> Boolean,
): Boolean {
    if (profile.width <= 0 || profile.height <= 0) return true

    fun aligned(
        size: Int,
        alignment: Int,
    ): Long {
        val unit = alignment.coerceAtLeast(1).toLong()
        return ((size.toLong() + unit - 1) / unit) * unit
    }
    val width = aligned(profile.width, widthAlignment)
    val height = aligned(profile.height, heightAlignment)
    if (width > Int.MAX_VALUE || height > Int.MAX_VALUE) return false
    val widthPx = width.toInt()
    val heightPx = height.toInt()
    if (runCatching { isSizeSupported(widthPx, heightPx) }.getOrNull() == false) return false
    val frameRate = profile.frameRate?.takeIf { it.isFinite() && it >= 1f } ?: return true
    return runCatching { areSizeAndRateSupported(widthPx, heightPx, floor(frameRate.toDouble())) }.getOrNull() != false
}
