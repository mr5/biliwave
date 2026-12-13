package dev.frost819.newbv.biliapi.http.entity.video

import dev.frost819.newbv.biliapi.entity.DashAudio
import dev.frost819.newbv.biliapi.entity.DashVideo
import dev.frost819.newbv.biliapi.entity.PlayData
import dev.frost819.newbv.biliapi.entity.WidevineInit
import dev.frost819.newbv.biliapi.http.entity.RiskControlException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 仅解析播放所需字段。影片可受保护，但服务端单独下发的 MP4 试看不一定加密。 */
@Serializable
class OgvPlayView(
    val arc: Arc = Arc(),
    @SerialName("v_voucher") private val challenge: String? = null,
    @SerialName("video_info") val video: Video? = null,
) {
    @Serializable
    class Arc(
        @SerialName("is_drm") val isProtected: Boolean = false,
    )

    @Serializable
    class Video(
        val quality: Int = 0,
        @SerialName("video_codecid") val codecId: Int = 7,
        @SerialName("is_preview") val preview: Int = 0,
        @SerialName("drm_type") val drmType: String = "",
        @SerialName("drm_tech_type") val drmTechType: Int = 0,
        val dash: Streams? = null,
        val durl: List<Segment> = emptyList(),
    )

    @Serializable
    class Streams(
        val video: List<Track> = emptyList(),
        val audio: List<Track> = emptyList(),
        val dolby: Dolby? = null,
        val flac: Flac? = null,
    )

    @Serializable
    class Dolby(
        val audio: List<Track> = emptyList(),
    )

    @Serializable
    class Flac(
        val audio: Track? = null,
    )

    @Serializable
    class Segment(
        val url: String,
        @SerialName("backup_url") val backups: List<String> = emptyList(),
    )

    @Serializable
    class Track(
        val id: Int,
        @SerialName("base_url") val url: String,
        @SerialName("backup_url") val backups: List<String> = emptyList(),
        val bandwidth: Int = 0,
        @SerialName("codecid") val codecId: Int = 0,
        val codecs: String = "",
        val width: Int = 0,
        val height: Int = 0,
        @SerialName("frame_rate") val frameRate: String = "",
        @SerialName("widevine_pssh") val pssh: String = "",
    ) {
        fun audio() = DashAudio(url, bandwidth, id, backups, WidevineInit.from(pssh))

        fun video() =
            DashVideo(id, url, bandwidth, codecId, width, height, frameRate, backups, codecs, WidevineInit.from(pssh))
    }

    fun playData(): PlayData {
        if (challenge != null) throw RiskControlException("影视播放需要在哔哩哔哩完成验证")
        val info = video ?: error("未取得影视播放信息，请检查登录状态和观看权益")
        val preview = info.preview == 1
        check(info.drmType.isBlank() || info.drmType.equals("widevine", ignoreCase = true)) { "暂不支持此版权保护格式" }
        check(info.drmTechType == 0 || info.drmTechType == 2) { "暂不支持此版权保护格式" }
        val streams = info.dash
        if (streams == null || streams.video.isEmpty()) {
            val segment =
                info.durl.singleOrNull()?.takeIf { it.url.isNotBlank() }
                    ?: error("没有可播放的影视资源，请检查登录状态和观看权益")
            check((preview || !arc.isProtected) && info.drmTechType == 0 && info.drmType.isBlank()) { "缺少受保护影片的播放信息" }
            return PlayData(
                dashVideos = listOf(DashVideo(info.quality, segment.url, 0, info.codecId, 0, 0, "", segment.backups)),
                dashAudios = emptyList(),
                needPay = preview,
            )
        }
        val encrypted = info.drmTechType == 2 || info.drmType.isNotEmpty() || (arc.isProtected && !preview)
        val videos = streams.video.filter { it.url.isNotBlank() && (!encrypted || it.pssh.isNotBlank()) }
        check(videos.isNotEmpty()) { "影视视频轨缺少播放地址或 Widevine 初始化信息" }
        return PlayData(
            dashVideos = videos.map { it.video() },
            dashAudios = streams.audio.filter { it.url.isNotBlank() }.map { it.audio() },
            dolby =
                streams.dolby
                    ?.audio
                    ?.firstOrNull { it.url.isNotBlank() }
                    ?.audio(),
            flac =
                streams.flac
                    ?.audio
                    ?.takeIf { it.url.isNotBlank() }
                    ?.audio(),
            needPay = preview,
        )
    }
}
