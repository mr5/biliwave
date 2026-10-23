package dev.frost819.newbv.app.viewmodel.pgc

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.biliapi.entity.pgc.PgcItem
import dev.frost819.newbv.biliapi.entity.pgc.PgcType
import dev.frost819.newbv.biliapi.entity.pgc.index.PgcIndexData
import dev.frost819.newbv.biliapi.entity.pgc.index.PgcIndexParam
import dev.frost819.newbv.biliapi.repositories.PgcRepository
import dev.frost819.newbv.core.log.Loggers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/** 索引筛选、真实分页与加载结果；错误不会被当作成功空列表。 */
data class PgcIndexUiState(
    val type: PgcType = PgcType.Anime,
    val filters: PgcIndexFilters = PgcIndexFilters.defaults(PgcType.Anime),
    val items: List<PgcItem> = emptyList(),
    val page: PgcIndexData.PgcIndexPage = PgcIndexData.PgcIndexPage(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: Boolean = false,
)

/** 六分区索引；完整透传现有枚举筛选，条件变化时隔离旧请求与分页结果。 */
@HiltViewModel
class PgcIndexViewModel
    @Inject
    constructor(
        private val repository: PgcRepository,
    ) : ViewModel() {
        private val logger = Loggers.get("PgcIndexViewModel")
        private val mutableState = MutableStateFlow(PgcIndexUiState())

        /** 当前分区、筛选与分页状态。 */
        val uiState = mutableState.asStateFlow()
        private var requestJob: Job? = null
        private var generation = 0L
        private var initialized = false

        /** 首次进入或切换分区；从详情返回时保留筛选、列表及当前页。 */
        fun load(type: PgcType) {
            if (initialized && mutableState.value.type == type) return
            initialized = true
            reset(type, PgcIndexFilters.defaults(type))
        }

        /** 刷新当前条件的第一页，旧分页结果不得回写。 */
        fun refresh() = reset(mutableState.value.type, mutableState.value.filters)

        /** 选择当前分区真实支持的条件；隐藏或无效选项不会发请求。 */
        internal fun select(value: PgcIndexParam) {
            val state = mutableState.value
            val row = state.filters.rows(state.type).firstOrNull { value in it.options } ?: return
            if (row.current == value) return
            reset(state.type, state.filters.with(value))
        }

        /** 加载下一页或重试同一失败页；同步占用 loading，避免同帧重复请求。 */
        fun loadMore() {
            val state = mutableState.value
            if (state.loading || !state.page.hasNext) return
            val requestGeneration = generation
            val type = state.type
            val filters = state.filters
            val requestPage = state.page
            mutableState.update { it.copy(loading = true, error = false) }
            requestJob =
                viewModelScope.launch {
                    try {
                        val data =
                            withTimeout(15_000L) {
                                repository.getPgcIndex(
                                    pgcType = type,
                                    indexOrder = filters.order,
                                    indexOrderType = filters.direction,
                                    seasonVersion = filters.version,
                                    spokenLanguage = filters.language,
                                    area = filters.area,
                                    isFinish = filters.finish,
                                    copyright = filters.copyright,
                                    seasonStatus = filters.status,
                                    seasonMonth = filters.month,
                                    producer = filters.producer,
                                    year = filters.year,
                                    releaseDate = filters.releaseDate,
                                    style = filters.style,
                                    page = requestPage,
                                )
                            }
                        if (generation != requestGeneration) return@launch
                        val combined = (mutableState.value.items + data.list).distinctBy { it.seasonId }
                        // 服务端若重复页或游标不前进，留下可重试错误，不能自动请求到无限循环。
                        check(!data.nextPage.hasNext || data.nextPage.nextPage > requestPage.nextPage) {
                            "PGC index page did not advance"
                        }
                        check(
                            !data.nextPage.hasNext || combined.size > mutableState.value.items.size,
                        ) { "PGC index page returned no new items" }
                        mutableState.update {
                            it.copy(
                                items = combined,
                                page = data.nextPage,
                                loading = false,
                                loaded = true,
                                error = false,
                            )
                        }
                    } catch (error: TimeoutCancellationException) {
                        reportFailure(error, requestGeneration)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        reportFailure(error, requestGeneration)
                    }
                }
        }

        private fun reset(
            type: PgcType,
            filters: PgcIndexFilters,
        ) {
            generation++
            requestJob?.cancel()
            mutableState.value = PgcIndexUiState(type = type, filters = filters)
            loadMore()
        }

        private fun reportFailure(
            error: Exception,
            requestGeneration: Long,
        ) {
            if (generation != requestGeneration) return
            logger.error(error) { "Failed to load PGC index" }
            mutableState.update { it.copy(loading = false, error = true) }
        }
    }
