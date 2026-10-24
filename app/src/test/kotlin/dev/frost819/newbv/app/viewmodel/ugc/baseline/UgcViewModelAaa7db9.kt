// Frozen aaa7db9; only package and DI annotations/imports changed before formatting.
// Original production SHA-256: c572bf9180607ca7cf2312dcb846c7e6147c1a032d4548ce7c4ba761b3f61c79
package dev.frost819.newbv.app.viewmodel.ugc.baseline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.frost819.newbv.biliapi.entity.ugc.UgcItem
import dev.frost819.newbv.biliapi.entity.ugc.UgcTypeV2
import dev.frost819.newbv.biliapi.entity.ugc.region.UgcFeedData
import dev.frost819.newbv.biliapi.entity.ugc.region.UgcFeedPage
import dev.frost819.newbv.biliapi.repositories.UgcRepository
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

private const val LOAD_TIMEOUT_MS = 10_000L

/**
 * UGC 分区 UI 状态。
 *
 * @property items 当前分区的视频列表。
 * @property loading 是否正在加载。
 * @property hasMore 是否还有更多数据。
 * @property error 是否加载失败。
 */
data class UgcUiState(
    val items: List<UgcItem> = emptyList(),
    val loading: Boolean = false,
    val hasMore: Boolean = true,
    val error: Boolean = false,
)

/**
 * UGC 分区 ViewModel。
 *
 * 管理分区顶部导航切换和数据加载。每个分区独立维护分页状态，
 * 切换 Tab 时保留已加载数据（不重新请求）。
 *
 * @property ugcRepository UGC 分区数据仓库。
 */
class UgcViewModel
    constructor(
        private val ugcRepository: UgcRepository,
    ) : ViewModel() {
        private val logger = Loggers.get("UgcViewModel")

        private val _uiState = MutableStateFlow(UgcUiState())
        val uiState: StateFlow<UgcUiState> = _uiState.asStateFlow()

        /** 当前选中的分区。 */
        private var currentType: UgcTypeV2 = UgcTypeV2.Douga

        /** 当前分区的下一页游标。 */
        private var nextPage: UgcFeedPage = UgcFeedPage()
        private var generation = 0L
        private var loadJob: Deferred<Boolean>? = null

        init {
            loadMore()
        }

        /**
         * 切换到指定分区。
         *
         * 如果该分区已有数据则不重新加载，否则触发首次加载。
         *
         * @param type 目标分区。
         */
        fun switchType(type: UgcTypeV2) {
            if (type == currentType && _uiState.value.items.isNotEmpty()) return
            startLoad(reset = true, type = type)
        }

        /**
         * 加载更多当前分区视频。
         *
         * 超时或失败时标记 error，不中断已有数据。
         */
        fun loadMore() {
            startLoad(reset = false)
        }

        private fun startLoad(
            reset: Boolean,
            type: UgcTypeV2 = currentType,
        ): Deferred<Boolean>? {
            if (reset) {
                generation++
                loadJob?.cancel()
                currentType = type
                nextPage = UgcFeedPage()
                _uiState.value = UgcUiState()
            }
            val current = _uiState.value
            if (current.loading || !current.hasMore) return null
            val requestType = currentType
            val requestPage = nextPage
            val requestGeneration = generation
            _uiState.update { it.copy(loading = true, error = false) }
            return viewModelScope
                .async {
                    try {
                        val data: UgcFeedData =
                            withTimeout(LOAD_TIMEOUT_MS) {
                                ugcRepository.getRegionFeedRcmd(
                                    ugcType = requestType,
                                    page = requestPage,
                                )
                            }
                        currentCoroutineContext().ensureActive()
                        if (requestGeneration != generation) return@async false
                        nextPage = data.nextPage
                        _uiState.update { it.copy(items = it.items + data.items, hasMore = data.hasNext) }
                        true
                    } catch (error: TimeoutCancellationException) {
                        markFailure(error, requestGeneration)
                        false
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        markFailure(error, requestGeneration)
                        false
                    } finally {
                        if (requestGeneration == generation) _uiState.update { it.copy(loading = false) }
                    }
                }.also { loadJob = it }
        }

        private fun markFailure(
            error: Exception,
            requestGeneration: Long,
        ) {
            if (requestGeneration != generation) return
            logger.error(error) { "Failed to load UGC region: $currentType" }
            _uiState.update { it.copy(error = true) }
        }

        /**
         * 刷新指定分区第一页并等待本次真实请求；空结果成功，失败返回 false，取消正常抛出。
         *
         * @param type 保留或明确指定的当前分区。
         */
        suspend fun refreshForUser(type: UgcTypeV2 = currentType): Boolean {
            val request = requireNotNull(startLoad(reset = true, type = type))
            val requestGeneration = generation
            return try {
                val success = request.await()
                if (requestGeneration != generation) throw CancellationException("UGC refresh superseded")
                success
            } catch (error: CancellationException) {
                request.cancel()
                throw error
            }
        }

        /**
         * 刷新当前分区数据。
         */
        fun refresh() {
            startLoad(reset = true)
        }
    }
