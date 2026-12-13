package dev.frost819.newbv.player.impl.exo

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DrmInitData
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.HttpMediaDrmCallback
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.ForwardingExtractor
import androidx.media3.extractor.ForwardingExtractorOutput
import androidx.media3.extractor.ForwardingTrackOutput
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.PsshAtomUtil
import dev.frost819.newbv.biliapi.entity.WidevineInit
import dev.frost819.newbv.player.VideoPlayerOptions
import dev.frost819.newbv.player.WidevinePlaybackException
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlin.io.encoding.Base64

private const val LICENSE_URL = "https://bvc-drm.bilivideo.com/bili_widevine"

/** 仅使用官方在线许可，授权请求与媒体 CDN 分离，不携带账号 Cookie。 */
@OptIn(UnstableApi::class)
internal fun widevineSource(
    url: String,
    init: WidevineInit,
    factory: DataSource.Factory,
    client: OkHttpClient,
    options: VideoPlayerOptions,
): MediaSource {
    val pssh = decodeWidevinePssh(init)
    // 每个认证地址独立限时，影片许可保留原有回调和请求头。
    val drmClient = client.newBuilder().callTimeout(10, TimeUnit.SECONDS).build()
    val callback =
        HttpMediaDrmCallback(LICENSE_URL, true, OkHttpDataSource.Factory(drmClient)).apply {
            setKeyRequestProperty("Origin", "https://www.bilibili.com")
            setKeyRequestProperty("Referer", "https://www.bilibili.com/")
        }
    val provisioning = WidevineProvisioning(callback, drmClient, options.widevine, options.onProvision)
    val sessions =
        DefaultDrmSessionManager
            .Builder()
            .setUuidAndExoMediaDrmProvider(C.WIDEVINE_UUID) { uuid ->
                provisioning.observe(FrameworkMediaDrm.DEFAULT_PROVIDER.acquireExoMediaDrm(uuid))
            }.setLoadErrorHandlingPolicy(WidevineRetryPolicy())
            .build(provisioning)
    return ProgressiveMediaSource
        .Factory(factory, ExtractorsFactory { arrayOf<Extractor>(WidevineExtractor(pssh)) })
        .setDrmSessionManagerProvider { sessions }
        .createMediaSource(MediaItem.fromUri(url))
}

@OptIn(UnstableApi::class)
internal fun decodeWidevinePssh(init: WidevineInit): ByteArray {
    val bytes =
        runCatching {
            require(init.encoded.length <= 64 * 1024)
            Base64.decode(init.encoded).also { require(PsshAtomUtil.parseUuid(it) == C.WIDEVINE_UUID) }
        }.getOrNull()
    return bytes ?: throw WidevinePlaybackException("Widevine 初始化信息无效")
}

/** 分轨 M4S 无 MPD，使用所选轨道的 PSSH 补全 Format，解密由系统 MediaDrm 负责。 */
@OptIn(UnstableApi::class)
private class WidevineExtractor(
    private val pssh: ByteArray,
) : ForwardingExtractor(FragmentedMp4Extractor()) {
    override fun init(output: ExtractorOutput) {
        super.init(
            object : ForwardingExtractorOutput(output) {
                override fun track(
                    id: Int,
                    type: Int,
                ): TrackOutput {
                    val track = super.track(id, type)
                    val mime =
                        when (type) {
                            C.TRACK_TYPE_VIDEO -> "video/mp4"
                            C.TRACK_TYPE_AUDIO -> "audio/mp4"
                            else -> return track
                        }
                    val drm = DrmInitData(DrmInitData.SchemeData(C.WIDEVINE_UUID, mime, pssh))
                    return object : ForwardingTrackOutput(track) {
                        override fun format(format: Format) {
                            super.format(format.buildUpon().setDrmInitData(drm).build())
                        }
                    }
                }
            },
        )
    }
}

internal fun drmErrorMessage(code: Int): String? =
    when (code) {
        PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED -> "设备不支持此影片所需的 Widevine 版权保护"
        PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED -> "Widevine 设备认证失败，请检查网络与系统时间"
        PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED -> "Widevine 授权失败，请检查网络和观看权益"
        PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED -> "影片授权已过期，请重新播放"
        in PlaybackException.ERROR_CODE_DRM_UNSPECIFIED..PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED ->
            "Widevine 无法播放此受保护影片"
        else -> null
    }
