package dev.frost819.newbv.app.viewmodel.pgc

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.season.Timeline
import dev.frost819.newbv.biliapi.entity.season.TimelineFilter
import dev.frost819.newbv.biliapi.http.entity.AuthFailureException
import dev.frost819.newbv.biliapi.repositories.AuthRepository
import dev.frost819.newbv.biliapi.repositories.SeasonRepository
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.time.LocalDate
import javax.inject.Inject
import dev.frost819.newbv.data.datastore.ApiType as PrefApiType

/** 当前 API 实际支持的时间表筛选；我的追番必须具有 App 会话凭证。 */
internal fun availableTimelineFilters(
    apiType: ApiType,
    hasAppToken: Boolean,
): List<TimelineFilter> =
    when (apiType) {
        ApiType.Web -> TimelineFilter.webFilters
        ApiType.App -> TimelineFilter.appFilters.filter { it != TimelineFilter.Following || hasAppToken }
    }

/** 时间表状态；成功空态、接口错误与鉴权失效分别呈现。 */
data class PgcTimelineUiState(
    val apiType: ApiType = ApiType.Web,
    val filter: TimelineFilter = TimelineFilter.Anime,
    val availableFilters: List<TimelineFilter> = TimelineFilter.webFilters,
    val days: List<Timeline> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: Boolean = false,
    val loginRequired: Boolean = false,
)

/** 复用既有时间表仓库，按用户 API 偏好与真实登录会话加载，并隔离账号 / 筛选切换。 */
@HiltViewModel
class PgcTimelineViewModel
    @Inject
    constructor(
        private val repository: SeasonRepository,
        private val authRepository: AuthRepository,
    ) : ViewModel() {
        private val logger = Loggers.get("PgcTimelineViewModel")
        private val mutableState = MutableStateFlow(PgcTimelineUiState())

        /** 可观察的时间表、筛选和错误状态，不包含登录凭证。 */
        val uiState = mutableState.asStateFlow()
        private var requestJob: Job? = null
        private var generation = 0L
        private var initialized = false
        private var ownerUid = 0L
        private var requestedDate: LocalDate? = null

        /** 本地自然日来源；测试可固定 / 推进日期，不引入 Hilt 时钟依赖或等待真实午夜。 */
        internal var dateProvider: () -> LocalDate = { LocalDate.now() }

        /** 页面进入 / 恢复时同步分区、账号与本地自然日；同日返回保留列表，跨日重载排期。 */
        fun load(requestedFilter: TimelineFilter = mutableState.value.filter) =
            configure(if (initialized) mutableState.value.filter else requestedFilter, force = false)

        /** 按当前真实条件重试，失败不伪造为空态或自动切换 API。 */
        fun refresh() = configure(mutableState.value.filter, force = true)

        /** 仅接受当前 API 与会话实际支持的筛选。 */
        fun select(filter: TimelineFilter) {
            if (filter !in mutableState.value.availableFilters || filter == mutableState.value.filter) return
            configure(filter, force = true)
        }

        private fun configure(
            requestedFilter: TimelineFilter,
            force: Boolean,
        ) {
            val apiType = if (Prefs.apiType == PrefApiType.App) ApiType.App else ApiType.Web
            val filters = availableTimelineFilters(apiType, !authRepository.accessToken.isNullOrBlank())
            val selected = requestedFilter.takeIf { it in filters } ?: filters.first()
            val currentOwner = authRepository.mid ?: 0L
            val currentDate = dateProvider()
            val previous = mutableState.value
            val canReuse = initialized && !force && !previous.loginRequired
            val sameSession =
                ownerUid == currentOwner && previous.apiType == apiType && previous.availableFilters == filters
            val sameSelection = previous.filter == selected
            val sameDay = requestedDate == currentDate
            if (canReuse && sameSession && sameSelection && sameDay) return
            ownerUid = currentOwner
            requestedDate = currentDate
            initialized = true
            generation++
            val requestGeneration = generation
            requestJob?.cancel()
            mutableState.value = PgcTimelineUiState(apiType, selected, filters, loading = true)
            requestJob =
                viewModelScope.launch {
                    try {
                        val result = withTimeout(15_000L) { repository.getTimeline(selected, apiType) }
                        if (generation != requestGeneration) return@launch
                        mutableState.update { it.copy(days = result, loading = false, loaded = true) }
                    } catch (error: AuthFailureException) {
                        if (generation != requestGeneration) return@launch
                        mutableState.update { it.copy(loading = false, loginRequired = true) }
                    } catch (error: TimeoutCancellationException) {
                        reportFailure(error, requestGeneration)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        reportFailure(error, requestGeneration)
                    }
                }
        }

        private fun reportFailure(
            error: Exception,
            requestGeneration: Long,
        ) {
            if (generation != requestGeneration) return
            logger.error(error) { "Failed to load PGC timeline" }
            mutableState.update { it.copy(loading = false, error = true) }
        }
    }
