package dev.frost819.newbv.biliapi.repositories

import dev.frost819.newbv.biliapi.http.BiliLiveHttpApi
import dev.frost819.newbv.biliapi.http.entity.live.AreaLiveListResult
import dev.frost819.newbv.biliapi.http.entity.live.FollowLiveResponse
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaEntrance
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaParent
import dev.frost819.newbv.biliapi.http.entity.live.LiveListResponse
import dev.frost819.newbv.biliapi.http.entity.live.LiveRecommendResponse
import dev.frost819.newbv.biliapi.http.entity.live.PlayCodec
import dev.frost819.newbv.biliapi.http.entity.live.RoomInfoData
import dev.frost819.newbv.biliapi.http.entity.live.RoomInitData
import dev.frost819.newbv.biliapi.http.entity.live.RoomPlayInfoV2Data
import dev.frost819.newbv.biliapi.util.BiliLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.net.URI
import java.net.URISyntaxException

/**
 * 直播数据仓库。
 *
 * 聚合 B 站直播 Web 端 API，提供首页推荐、分区列表、直播间信息、流地址获取等能力。
 * 直播功能完全使用 Web 端 API，无需 App 端接口降级。
 */
class LiveRepository {
    private val logger = BiliLogger

    /**
     * 获取直播首页模块化列表。
     */
    suspend fun getLiveList(): LiveListResponse = BiliLiveHttpApi.getLiveList().getResponseData()

    /**
     * Returns the homepage's ordered recommendation areas, including their actual parent IDs.
     *
     * An empty response remains empty; the complete area catalog is not a recommendation fallback.
     * Invalid routing entries and duplicate areas are excluded while preserving server order.
     */
    suspend fun getRecommendedLiveAreas(): List<LiveAreaEntrance> =
        getLiveList()
            .areaEntranceV2.list
            .filter { it.areaId > 0 && it.parentAreaId > 0 && it.title.isNotBlank() }
            .distinctBy { it.areaId }

    /**
     * 获取推荐直播间列表。
     */
    suspend fun getLiveRecommend(): LiveRecommendResponse = BiliLiveHttpApi.getLiveRecommend().getResponseData()

    /**
     * 获取用户关注的主播正在直播的房间列表。
     *
     * 返回当前正在直播的关注房间，含在线人数、分区、封面等信息。
     */
    suspend fun getFollowLive(): FollowLiveResponse = BiliLiveHttpApi.getFollowLive().getResponseData()

    /**
     * 获取两级分区列表。
     */
    suspend fun getLiveAreaList(): List<LiveAreaParent> = BiliLiveHttpApi.getLiveAreaList().getResponseData()

    /**
     * 获取分区直播分页列表。
     *
     * 端点: `GET /room/v1/Area/getRoomList`
     * 鉴权: 无需 WBI 签名，Cookie 可选
     *
     * @param parentAreaId 父分区 ID
     * @param areaId 子分区 ID（0 = 全部）
     * @param page 页码，从 1 开始
     * @param sortType 排序方式：`online`=热门, `sort_type_2221`=综合, `sort_type_2223`=新番
     */
    suspend fun getAreaLiveList(
        parentAreaId: Int,
        areaId: Int,
        page: Int,
        sortType: String = "online",
    ): AreaLiveListResult {
        val pageSize = 30
        val list =
            BiliLiveHttpApi
                .getAreaLiveList(parentAreaId, areaId, page, pageSize, sortType)
                .getResponseData()
        val hasMore = list.size >= pageSize
        return AreaLiveListResult(list = list, hasMore = hasMore)
    }

    /**
     * 直播间短号→长号转换。
     */
    suspend fun getRoomInit(roomId: Int): RoomInitData = BiliLiveHttpApi.getRoomInit(roomId).getResponseData()

    /**
     * 获取直播间完整信息。
     */
    suspend fun getRoomInfo(roomId: Int): RoomInfoData = BiliLiveHttpApi.getRoomInfo(roomId).getResponseData()

    /**
     * 获取直播流信息（多线路 + 可用画质）。
     *
     * 一次请求同时解析出：
     * - [LivePlayInfo.qualities]：直播间实际可用的画质列表（qn, 描述），按 qn 降序
     * - [LivePlayInfo.lines]：同一编码下的多条 CDN 线路（host + base_url + extra），供用户手动切换
     *
     * v2 接口失败或没有可用线路时降级到简单单画质接口 [BiliLiveHttpApi.getLiveStreamUrl]，仅返回单线路。
     *
     * @param roomId 真实房间号（长号）
     * @param qn 画质（0 = 自动）
     */
    suspend fun getLivePlayInfo(
        roomId: Int,
        qn: Int = 0,
    ): LivePlayInfo {
        val primary =
            try {
                resolvePlayInfo(BiliLiveHttpApi.getRoomPlayInfoV2(roomId, qn).getResponseData())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                logger.warn { "Live play info request failed, trying fallback" }
                LivePlayInfo(0, emptyList(), emptyList())
            }
        currentCoroutineContext().ensureActive()
        if (primary.lines.isNotEmpty()) return primary

        return try {
            val fallback = BiliLiveHttpApi.getLiveStreamUrl(roomId, qn).getResponseData()
            val url = fallback.durl.firstOrNull { isStreamUrl(it.url) }?.url ?: return primary
            LivePlayInfo(fallback.currentQuality, primary.qualities, listOf(LivePlayLine(order = 1, url = url)))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            logger.warn { "Live stream fallback failed" }
            primary
        }
    }

    /**
     * 获取直播流地址（取第一条线路）。
     *
     * @param roomId 真实房间号（长号）
     * @param qn 画质（0 = 自动）
     * @return 流地址 URL，或 null 表示无可用流
     */
    suspend fun getLiveStreamUrl(
        roomId: Int,
        qn: Int = 0,
    ): String? = getLiveStreamInfo(roomId, qn).url

    /**
     * 获取直播流地址和当前画质（取第一条线路）。
     *
     * @param roomId 真实房间号（长号）
     * @param qn 画质（0 = 自动）
     * @return [LiveStreamInfo]，包含流 URL 和当前画质 qn
     */
    suspend fun getLiveStreamInfo(
        roomId: Int,
        qn: Int = 0,
    ): LiveStreamInfo {
        val playInfo = getLivePlayInfo(roomId, qn)
        return LiveStreamInfo(
            url = playInfo.lines.firstOrNull()?.url,
            currentQn = playInfo.currentQn,
        )
    }

    /**
     * 从 v2 流地址响应中解析出可用画质与多条线路。
     *
     * 策略：优先 http_stream（FLV），fallback 到 http_hls。
     * FLV 是渐进式流，不存在分片窗口滑动问题，不会触发 BehindLiveWindowException，
     * 且启动延迟更低、稳定性更好。HLS 作为兜底。
     * 两种协议内均优先 AVC 编码，并枚举所选编码下的全部 [PlayCodec.urlInfo] 生成线路。
     */
    internal fun resolvePlayInfo(data: RoomPlayInfoV2Data): LivePlayInfo {
        val playUrl = data.playUrlInfo.playUrl
        val qnDescMap = playUrl.qnDesc.associate { it.qn to it.desc }
        val candidates =
            playUrl.stream.flatMap { stream ->
                stream.format.flatMap { format ->
                    val rank = formatPriority[stream.protocolName to format.formatName] ?: Int.MAX_VALUE
                    format.codec.mapNotNull { codec ->
                        val urls = codec.streamUrls()
                        if (urls.isEmpty()) null else Source(rank, codec, urls)
                    }
                }
            }
        val selected =
            candidates.minWithOrNull(compareBy<Source> { it.rank }.thenBy { it.codec.codecName != "avc" })
                ?: return LivePlayInfo(0, emptyList(), emptyList())
        val qualities =
            candidates
                .flatMap { it.codec.acceptQn }
                .distinct()
                .sortedDescending()
                .mapNotNull { qn -> qnDescMap[qn]?.let { qn to it } }
        val lines = selected.urls.mapIndexed { index, url -> LivePlayLine(order = index + 1, url = url) }
        return LivePlayInfo(selected.codec.currentQn, qualities, lines)
    }

    private data class Source(
        val rank: Int,
        val codec: PlayCodec,
        val urls: List<String>,
    )

    private val formatPriority =
        mapOf(
            ("http_stream" to "flv") to 0,
            ("http_stream" to "fmp4") to 1,
            ("http_stream" to "ts") to 2,
            ("http_hls" to "fmp4") to 3,
            ("http_hls" to "ts") to 4,
            ("http_hls" to "flv") to 5,
        )

    private fun PlayCodec.streamUrls(): List<String> {
        if (baseUrl.isBlank()) return emptyList()
        return urlInfo
            .filterNot { it.isTimeout || it.host.isBlank() }
            .map { it.host + baseUrl + it.extra }
            .filter(::isStreamUrl)
            .distinct()
    }

    private fun isStreamUrl(value: String): Boolean =
        try {
            val uri = URI(value)
            !uri.host.isNullOrBlank() && (uri.scheme.equals("https", true) || uri.scheme.equals("http", true))
        } catch (_: URISyntaxException) {
            false
        }

    /**
     * 获取可用画质列表。
     *
     * 从 [getLivePlayInfo] 提取，失败时返回空列表。
     */
    suspend fun getAvailableQualities(roomId: Int): List<Pair<Int, String>> = getLivePlayInfo(roomId, 0).qualities
}

/**
 * 直播线路。
 *
 * @param order 线路序号（从 1 开始，与 UI 展示一致）
 * @param url 完整流地址（host + base_url + extra）
 */
data class LivePlayLine(
    val order: Int,
    val url: String,
)

/**
 * 直播流播放信息。
 *
 * @param currentQn 当前实际画质 qn
 * @param qualities 直播间可用画质列表（qn, 描述），按 qn 降序
 * @param lines 同一编码下的多条 CDN 线路，供用户手动切换
 */
data class LivePlayInfo(
    val currentQn: Int,
    val qualities: List<Pair<Int, String>>,
    val lines: List<LivePlayLine>,
)

/**
 * 直播流信息（单线路，向后兼容）。
 *
 * @param url 流地址 URL，null 表示无可用流
 * @param currentQn 当前实际画质 qn
 */
data class LiveStreamInfo(
    val url: String?,
    val currentQn: Int,
)
