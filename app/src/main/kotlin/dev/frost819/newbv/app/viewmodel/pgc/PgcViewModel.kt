package dev.frost819.newbv.app.viewmodel.pgc

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.biliapi.entity.CarouselData
import dev.frost819.newbv.biliapi.entity.pgc.PgcFeedData
import dev.frost819.newbv.biliapi.entity.pgc.PgcItem
import dev.frost819.newbv.biliapi.entity.pgc.PgcType
import dev.frost819.newbv.biliapi.repositories.PgcRepository
import dev.frost819.newbv.core.log.Loggers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

private const val LOAD_TIMEOUT_MS = 10_000L

/**
 * PGC 影视分区状态；排行榜只使用 Feed 实际返回的分组，不构造本地榜单。
 *
 * @property type 当前六分区之一。
 * @property carouselItems 轮播图数据。
 * @property items 当前分区的番剧 / 影视列表。
 * @property ranks 接口实际返回的排行榜分组。
 * @property loading 是否正在加载 Feed。
 * @property carouselLoading 是否正在加载轮播图。
 * @property hasMore 是否还有更多 Feed 数据。
 * @property error Feed 加载是否失败。
 */
data class PgcUiState(
    val type: PgcType = PgcType.Anime,
    val carouselItems: List<CarouselData.CarouselItem> = emptyList(),
    val items: List<PgcItem> = emptyList(),
    val ranks: List<PgcFeedData.FeedRank> = emptyList(),
    val loading: Boolean = false,
    val carouselLoading: Boolean = false,
    val hasMore: Boolean = true,
    val error: Boolean = false,
)

/** 六个 PGC 分区的推荐、轮播图与 Feed 排行；刷新 / 切区隔离在途请求及分页游标。 */
@HiltViewModel
class PgcViewModel
    @Inject
    constructor(
        private val pgcRepository: PgcRepository,
    ) : ViewModel() {
        private val logger = Loggers.get("PgcViewModel")
        private val mutableState = MutableStateFlow(PgcUiState())

        /** 当前分区的可观察状态。 */
        val uiState: StateFlow<PgcUiState> = mutableState.asStateFlow()
        private var currentType = PgcType.Anime
        private var cursor = 0
        private var generation = 0L
        private var feedJob: Deferred<Boolean>? = null
        private var carouselJob: Deferred<Boolean>? = null
        private var carouselRequestId = 0L

        init {
            refresh()
        }

        /** 切换分区；同分区已有数据时保留分页和焦点对应内容。 */
        fun switchType(type: PgcType) {
            if (type == currentType) return
            currentType = type
            refresh()
        }

        /** 单独重载轮播图；失败不清除 Feed，也不会覆盖新分区。 */
        fun loadCarousel() {
            startCarousel()
        }

        private fun startCarousel(): Deferred<Boolean> {
            val requestId = ++carouselRequestId
            carouselJob?.cancel()
            val requestType = currentType
            val requestGeneration = generation
            mutableState.update { it.copy(carouselLoading = true) }
            return viewModelScope
                .async {
                    try {
                        val carousel = withTimeout(LOAD_TIMEOUT_MS) { pgcRepository.getCarousel(requestType) }
                        currentCoroutineContext().ensureActive()
                        if (!isCurrentCarousel(requestGeneration, requestId)) return@async false
                        mutableState.update { it.copy(carouselItems = carousel.items, carouselLoading = false) }
                        true
                    } catch (error: TimeoutCancellationException) {
                        carouselFailure(error, requestGeneration, requestId)
                        false
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        carouselFailure(error, requestGeneration, requestId)
                        false
                    } finally {
                        if (isCurrentCarousel(requestGeneration, requestId)) {
                            mutableState.update { it.copy(carouselLoading = false) }
                        }
                    }
                }.also { carouselJob = it }
        }

        /** 加载下一页或重试失败游标；同步置 loading，防止同帧重复加载。 */
        fun loadMore() {
            startFeed()
        }

        private fun startFeed(): Deferred<Boolean>? {
            val state = mutableState.value
            if (state.loading || !state.hasMore) return null
            val requestType = currentType
            val requestCursor = cursor
            val requestGeneration = generation
            mutableState.update { it.copy(loading = true, error = false) }
            return viewModelScope
                .async {
                    try {
                        val data = withTimeout(LOAD_TIMEOUT_MS) { loadFeed(requestType, requestCursor) }
                        currentCoroutineContext().ensureActive()
                        if (generation != requestGeneration) return@async false
                        check(!data.hasNext || data.cursor != requestCursor) { "PGC feed cursor did not advance" }
                        cursor = data.cursor
                        mutableState.update {
                            it.copy(
                                items = (it.items + data.items).distinctBy { item -> item.seasonId },
                                ranks = mergeRanks(it.ranks, data.ranks),
                                hasMore = data.hasNext,
                                loading = false,
                                error = false,
                            )
                        }
                        true
                    } catch (error: TimeoutCancellationException) {
                        feedFailure(error, requestGeneration)
                        false
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        feedFailure(error, requestGeneration)
                        false
                    } finally {
                        if (generation == requestGeneration) mutableState.update { it.copy(loading = false) }
                    }
                }.also { feedJob = it }
        }

        /** 刷新当前分区；先换代再取消，旧请求即便忽略取消也不能污染新结果。 */
        fun refresh() {
            beginRefresh(currentType)
        }

        private fun beginRefresh(type: PgcType): Pair<Deferred<Boolean>, Deferred<Boolean>> {
            currentType = type
            generation++
            feedJob?.cancel()
            carouselJob?.cancel()
            cursor = 0
            mutableState.value = PgcUiState(type = currentType)
            return startCarousel() to requireNotNull(startFeed())
        }

        /**
         * 等待指定分区本次轮播图和第一页 Feed；两者成功（包括空内容）才返回 true。
         *
         * @param type 当前实际分区，保留其分类与服务端排行榜内容。
         * @throws CancellationException 调用方取消或刷新被更新的分区请求取代。
         */
        suspend fun refreshForUser(type: PgcType = currentType): Boolean {
            val (carousel, feed) = beginRefresh(type)
            val requestGeneration = generation
            return try {
                val carouselSuccess = carousel.await()
                val feedSuccess = feed.await()
                if (requestGeneration != generation) throw CancellationException("PGC refresh superseded")
                carouselSuccess && feedSuccess
            } catch (error: CancellationException) {
                carousel.cancel()
                feed.cancel()
                throw error
            }
        }

        // 首屏没有影片或榜单时只补一页，避免连续空页造成请求循环。
        private suspend fun loadFeed(
            type: PgcType,
            start: Int,
        ): PgcFeedData {
            val first = pgcRepository.getFeed(type, start)
            if (start != 0 || first.items.isNotEmpty() || first.ranks.isNotEmpty()) return first
            if (!first.hasNext || first.cursor == start) return first
            currentCoroutineContext().ensureActive()
            val next = pgcRepository.getFeed(type, first.cursor)
            check(!next.hasNext || next.cursor != first.cursor) { "PGC feed cursor did not advance" }
            return next
        }

        private fun mergeRanks(
            previous: List<PgcFeedData.FeedRank>,
            incoming: List<PgcFeedData.FeedRank>,
        ): List<PgcFeedData.FeedRank> {
            val merged = linkedMapOf<String, PgcFeedData.FeedRank>()
            (previous + incoming).forEach { rank ->
                val key = if (rank.rankId > 0) "id:${rank.rankId}" else "legacy:${rank.title}:${rank.cover}"
                merged[key] = rank
            }
            return merged.values.toList()
        }

        private fun carouselFailure(
            error: Exception,
            requestGeneration: Long,
            requestId: Long,
        ) {
            if (!isCurrentCarousel(requestGeneration, requestId)) return
            logger.error(error) { "Failed to load PGC carousel: $currentType" }
            mutableState.update { it.copy(carouselLoading = false) }
        }

        private fun isCurrentCarousel(
            requestGeneration: Long,
            requestId: Long,
        ): Boolean = generation == requestGeneration && carouselRequestId == requestId

        private fun feedFailure(
            error: Exception,
            requestGeneration: Long,
        ) {
            if (generation != requestGeneration) return
            logger.error(error) { "Failed to load PGC feed: $currentType" }
            mutableState.update { it.copy(error = true, loading = false) }
        }
    }
