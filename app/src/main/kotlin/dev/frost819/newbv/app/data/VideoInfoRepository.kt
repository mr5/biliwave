package dev.frost819.newbv.app.data

import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.video.RelatedVideo
import dev.frost819.newbv.biliapi.entity.video.VideoDetail
import dev.frost819.newbv.biliapi.entity.video.VideoPage
import dev.frost819.newbv.biliapi.repositories.VideoDetailRepository
import dev.frost819.newbv.core.log.Loggers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 视频共享状态（播放器与详情页同步）。
 *
 * 合并了交互状态（点赞/投币/收藏）与历史播放进度（cid/时间），
 * 避免多个独立 StateFlow 造成的分散读写。
 *
 * @property aid 视频 AV 号，用于校验状态归属。
 * @property liked 是否已点赞。
 * @property coined 是否已投币。
 * @property favorited 是否已收藏。
 * @property lastPlayedCid 最近播放的 CID。
 * @property lastPlayedTime 最近播放位置（秒），-1 表示已看完。
 */
data class VideoSharedState(
    val aid: Long,
    val liked: Boolean = false,
    val coined: Boolean = false,
    val favorited: Boolean = false,
    val lastPlayedCid: Long = 0L,
    val lastPlayedTime: Int = 0,
    /** 最近一次服务端统计；与互动状态和播放进度独立更新。 */
    val statistics: VideoDetail.Stat? = null,
)

/**
 * 应用级视频信息共享仓库。
 *
 * 在详情页加载视频详情后，播放器页面通过本仓库获取已缓存的视频列表和详情，
 * 避免重复请求。若播放器直接打开（如从外部入口），则由 [PlayerViewModel] 自行加载。
 *
 * 生命周期：Hilt `@Singleton`，随应用进程存活。
 */
@Singleton
class VideoInfoRepository
    @Inject
    constructor(
        private val videoDetailRepository: VideoDetailRepository,
    ) {
        private val logger = Loggers.get("VideoInfoRepository")

        private var listGeneration = 0L
        private val _videoList = MutableStateFlow<List<VideoListItem>>(emptyList())
        val videoList = _videoList.asStateFlow()

        private var detailGeneration = 0L
        private var statisticsGeneration = 0L
        private val _videoDetail = MutableStateFlow<VideoDetail?>(null)
        val videoDetail = _videoDetail.asStateFlow()

        private val _relatedVideos = MutableStateFlow<List<RelatedVideo>>(emptyList())
        val relatedVideos = _relatedVideos.asStateFlow()

        private val _videoSharedState = MutableStateFlow<VideoSharedState?>(null)

        /** 当前视频的共享状态（交互 + 历史）。 */
        val videoSharedState = _videoSharedState.asStateFlow()

        /**
         * 更新视频详情（同步相关视频和共享状态）。
         *
         * 供详情页 ViewModel 在加载完成后调用，确保播放器页面能获取相关视频数据。
         *
         * @param detail 视频详情
         */
        fun updateVideoDetail(detail: VideoDetail) {
            publishDetail(detail, nextDetailGeneration())
        }

        @Synchronized
        private fun nextDetailGeneration(): Long = ++detailGeneration

        @Synchronized
        private fun publishDetail(
            detail: VideoDetail,
            requestGeneration: Long,
        ) {
            if (requestGeneration != detailGeneration) return
            _videoDetail.value = detail
            _relatedVideos.value = detail.relatedVideos
            _videoSharedState.value =
                VideoSharedState(
                    aid = detail.aid,
                    liked = detail.userActions.like,
                    coined = detail.userActions.coin,
                    favorited = detail.userActions.favorite,
                    lastPlayedCid = detail.history.lastPlayedCid,
                    lastPlayedTime = detail.history.progress,
                    statistics = detail.stat,
                )
        }

        /**
         * 互动成功后重新读取一次统计；只更新数字，不覆盖刚完成的操作状态与播放历史。
         * 刷新失败保留原数字；晚到或已被新请求取代的结果不会污染当前视频。
         */
        suspend fun refreshVideoStatistics(aid: Long) {
            val request = beginStatisticsRefresh(aid) ?: return
            try {
                val statistics = withTimeout(5_000L) { videoDetailRepository.getVideoStatistics(aid) }
                currentCoroutineContext().ensureActive()
                publishStatistics(aid, statistics, request)
            } catch (error: TimeoutCancellationException) {
                logger.warn(error) { "Video statistics refresh timed out: aid=$aid" }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                logger.warn(error) { "Failed to refresh video statistics: aid=$aid" }
            }
        }

        @Synchronized
        private fun beginStatisticsRefresh(aid: Long): Pair<Long, Long>? {
            if (_videoDetail.value?.aid != aid) return null
            return detailGeneration to ++statisticsGeneration
        }

        @Synchronized
        private fun publishStatistics(
            aid: Long,
            statistics: VideoDetail.Stat,
            request: Pair<Long, Long>,
        ) {
            if (request.first != detailGeneration || request.second != statisticsGeneration) return
            _videoDetail.update { if (it?.aid == aid) it.copy(stat = statistics) else it }
            _videoSharedState.update { if (it?.aid == aid) it.copy(statistics = statistics) else it }
        }

        /**
         * 加载视频详情并更新共享状态。
         *
         * @param aid 视频 AV 号
         * @param preferApiType 接口类型
         */
        suspend fun loadVideoDetail(
            aid: Long,
            preferApiType: ApiType,
            bvid: String = "",
        ) {
            val requestGeneration = nextDetailGeneration()
            runCatching {
                val detail = videoDetailRepository.getVideoDetail(aid = aid, preferApiType = preferApiType, bvid = bvid)
                currentCoroutineContext().ensureActive()
                publishDetail(detail, requestGeneration)
                logger.info { "Loaded video detail: aid=$aid, related=${detail.relatedVideos.size}" }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                logger.error(error) { "Failed to load video detail: aid=$aid" }
            }.getOrThrow()
        }

        /**
         * 为自动推荐补齐真实 CID 或 PGC EP 目录，不在异步解析时改写当前播放状态。
         *
         * 已知普通视频 CID 沿用真实参数；未知 CID 请求其详情；PGC 必须按 EP 查真实季信息。
         */
        internal suspend fun resolveRelatedPlayback(
            related: RelatedVideo,
            preferApiType: ApiType,
        ): RelatedPlaybackResolution {
            if (related.jumpToSeason || (related.epid ?: 0) > 0) {
                val epid = requireNotNull(related.epid?.takeIf { it > 0 }) { "推荐番剧缺少 EP ID" }
                return resolvePgcRelatedPlayback(epid, preferApiType)
            }
            require(related.aid > 0L) { "推荐视频缺少 AV ID" }
            if (related.cid > 0L) {
                val target = VideoListItem(related.aid, related.cid, title = related.title, cover = related.cover)
                return RelatedPlaybackResolution(target, listOf(target))
            }
            val detail = videoDetailRepository.getVideoDetail(related.aid, preferApiType)
            check(detail.aid == related.aid) { "推荐详情不属于目标视频" }
            if (detail.redirectToEp) {
                val epid = requireNotNull(detail.epid?.takeIf { it > 0 }) { "推荐详情跳转番剧但缺少 EP ID" }
                return resolvePgcRelatedPlayback(epid, preferApiType)
            }
            val cid = detail.pages.firstOrNull { it.cid > 0L }?.cid ?: detail.cid
            check(cid > 0L) { "推荐视频没有可用 CID" }
            val target =
                VideoListItem(
                    aid = detail.aid,
                    cid = cid,
                    title = detail.title,
                    cover = detail.cover,
                    ugcPages = detail.pages.takeIf { it.size > 1 },
                )
            return RelatedPlaybackResolution(target, listOf(target))
        }

        private suspend fun resolvePgcRelatedPlayback(
            epid: Int,
            preferApiType: ApiType,
        ): RelatedPlaybackResolution {
            val detail = videoDetailRepository.getPgcVideoDetail(epid = epid, preferApiType = preferApiType)
            val queue =
                (detail.episodes + detail.sections.flatMap { it.episodes })
                    .filter { it.aid > 0L && it.cid > 0L }
                    .map { episode ->
                        VideoListItem(
                            aid = episode.aid,
                            cid = episode.cid,
                            epid = episode.epid?.takeIf { it > 0 } ?: episode.id,
                            pgcSubType = detail.subType,
                            seasonId = detail.seasonId,
                            title = episode.longTitle.ifBlank { episode.title },
                            cover = episode.cover.ifBlank { detail.cover },
                        )
                    }.distinctBy { it.epid }
            val target = requireNotNull(queue.firstOrNull { it.epid == epid }) { "推荐 EP 不在返回的季目录中" }
            return RelatedPlaybackResolution(target, queue)
        }

        /**
         * 获取视频同时观看人数文案。
         *
         * 按 [preferApiType] 选择 Web/App 接口。
         * 任何失败（网络错误、接口错误、UP 主关闭展示开关）均返回 null，
         * 调用方应保持现有文案不变，绝不影响播放。
         *
         * @param aid 视频 AV 号
         * @param cid 分 P CID
         * @param preferApiType 接口类型
         * @return 可展示的人数文本；不展示或失败时为 null
         */
        suspend fun getOnlineWatchingText(
            aid: Long,
            cid: Long,
            preferApiType: ApiType,
        ): String? =
            runCatching {
                videoDetailRepository.getOnlineTotalText(
                    aid = aid,
                    cid = cid,
                    preferApiType = preferApiType,
                )
            }.onFailure { e ->
                logger.error(e) { "Failed to get online total: aid=$aid, cid=$cid" }
            }.getOrNull()

        /**
         * 更新视频列表。
         *
         * @param items 新的视频列表
         */
        @Synchronized
        fun updateVideoList(items: List<VideoListItem>) {
            listGeneration++
            _videoList.value = items
        }

        /** 切换到课程目录时清除 UGC 专属详情、互动与相关推荐，不混用两种 EP ID。 */
        @Synchronized
        fun updateCourseVideoList(items: List<VideoListItem>) {
            detailGeneration++
            _videoDetail.value = null
            _videoSharedState.value = null
            _relatedVideos.value = emptyList()
            updateVideoList(items)
        }

        /** 优先复用已加载的分 P，每批最多并发四个不同视频，列表变更后丢弃旧批次。 */
        suspend fun updateUgcPages(preferApiType: ApiType) {
            val (generation, snapshot) = synchronized(this) { listGeneration to _videoList.value }
            val entries = snapshot.filter { it.isUgc() }
            val known = mutableMapOf<Long, List<VideoPage>>()
            _videoDetail.value?.let { if (it.pages.isNotEmpty()) known[it.aid] = it.pages }
            for (item in entries) {
                if (!item.ugcPages.isNullOrEmpty()) known[item.aid] = item.ugcPages
            }
            val missing = entries.map { it.aid }.distinct().filterNot { it in known }
            for (batch in missing.chunked(4)) {
                if (synchronized(this) { generation != listGeneration }) return
                val pages =
                    coroutineScope {
                        batch
                            .map { aid -> async { aid to loadPages(aid, preferApiType) } }
                            .awaitAll()
                    }
                known.putAll(pages)
            }
            currentCoroutineContext().ensureActive()
            val updated =
                snapshot.map { item ->
                    val pages = known[item.aid]
                    if (item.isUgc() && item.ugcPages.isNullOrEmpty() && pages != null && pages.size > 1) {
                        item.copy(ugcPages = pages)
                    } else {
                        item
                    }
                }
            synchronized(this) {
                if (generation == listGeneration) updateVideoList(updated)
            }
        }

        private fun VideoListItem.isUgc(): Boolean =
            aid > 0L && courseSeasonId == 0L && courseEpisodeId == 0L && (epid ?: 0) == 0

        private suspend fun loadPages(
            aid: Long,
            api: ApiType,
        ): List<VideoPage> =
            try {
                videoDetailRepository.getUgcPages(aid, api)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }

        /**
         * 更新播放历史（仅历史字段，不影响交互状态）。
         *
         * @param aid 进度所属视频；与当前详情不匹配的晚到更新会忽略。
         * @param progress 播放进度（秒），-1 表示已看完
         * @param lastPlayedCid 最近播放的 CID
         */
        fun updateHistory(
            aid: Long,
            progress: Int,
            lastPlayedCid: Long,
        ) {
            if (aid <= 0L) return
            _videoSharedState.update { old ->
                // 详情已切换时，旧播放器的 pause/detach 只能上报自身，不能污染新视频的续播入口。
                if (old != null && old.aid != aid) return@update old
                old?.copy(lastPlayedCid = lastPlayedCid, lastPlayedTime = progress)
                    ?: VideoSharedState(aid = aid, lastPlayedCid = lastPlayedCid, lastPlayedTime = progress)
            }
        }

        /**
         * 更新视频交互状态（仅交互字段，不影响历史进度），并通知详情页与播放器。
         *
         * @param aid 视频 AV 号
         * @param liked 是否点赞
         * @param coined 是否投币
         * @param favorited 是否收藏
         */
        fun updateVideoActionState(
            aid: Long,
            liked: Boolean? = null,
            coined: Boolean? = null,
            favorited: Boolean? = null,
        ) {
            _videoSharedState.update { old ->
                val current = old?.takeIf { it.aid == aid }
                VideoSharedState(
                    aid = aid,
                    liked = liked ?: current?.liked ?: false,
                    coined = coined ?: current?.coined ?: false,
                    favorited = favorited ?: current?.favorited ?: false,
                    lastPlayedCid = current?.lastPlayedCid ?: 0L,
                    lastPlayedTime = current?.lastPlayedTime ?: 0,
                    statistics = current?.statistics,
                )
            }
        }

        /** 重置所有状态。 */
        @Synchronized
        fun reset() {
            detailGeneration++
            updateVideoList(emptyList())
            _videoDetail.update { null }
            _relatedVideos.update { emptyList() }
            _videoSharedState.update { null }
        }
    }
