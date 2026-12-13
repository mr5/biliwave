package dev.frost819.newbv.app.viewmodel.player

import androidx.media3.common.PlaybackException
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.DashAudio
import dev.frost819.newbv.biliapi.entity.DashVideo
import dev.frost819.newbv.player.CdnSelector
import dev.frost819.newbv.player.WidevineTracks
import kotlinx.coroutines.withTimeoutOrNull

private const val CDN_RANK_TIMEOUT_MS = 2_500L

/** 仅处理 App 影视线路耗尽后的连接错误，HTTP 拒绝、认证和许可错误不切换接口。 */
internal fun canRetryOgvOnWeb(
    api: ApiType,
    errorCode: Int,
): Boolean =
    api == ApiType.App &&
        (
            errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        )

internal suspend fun resolveTrackUrls(
    video: DashVideo,
    audio: DashAudio?,
    selector: CdnSelector,
    autoSelect: Boolean,
): PlayerViewModel.MediaUrls? {
    val videos = officialCdnCandidates(listOf(video.baseUrl) + video.backUrl)
    val audios = audio?.let { officialCdnCandidates(listOf(it.baseUrl) + it.backUrl) }.orEmpty()
    if (videos.isEmpty()) return null
    val ranked =
        if (autoSelect && (videos.size > 1 || audios.size > 1)) {
            withTimeoutOrNull(CDN_RANK_TIMEOUT_MS) { selector.rank(videos + audios) }.orEmpty()
        } else {
            emptyList()
        }
    return PlayerViewModel.MediaUrls(
        ranked.filter { it in videos }.ifEmpty { videos }.distinct(),
        ranked.filter { it in audios }.ifEmpty { audios }.distinct(),
        WidevineTracks.from(video.widevine, audio?.widevine),
    )
}

/**
 * 过滤出官方 CDN 候选地址。
 *
 * 过滤掉 mcdn/szbdyd/IP 地址的 URL，优先使用官方 CDN；若全部被过滤则回退原列表。
 */
private fun officialCdnCandidates(urls: List<String>): List<String> {
    val filtered =
        urls
            .filter { !it.contains(".mcdn.bilivideo.") }
            .filter { !it.contains(".szbdyd.com") }
            .filter {
                !Regex(
                    "^(https?://)?(\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}(:\\d{1,5})?)(/.*)?(\\?.*)?$",
                ).matches(it)
            }
    return filtered.ifEmpty { urls }
}
