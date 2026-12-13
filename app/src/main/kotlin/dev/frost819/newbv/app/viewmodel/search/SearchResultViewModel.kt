package dev.frost819.newbv.app.viewmodel.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.ui.state.search.SearchResultItem
import dev.frost819.newbv.app.ui.state.search.SearchResultUiState
import dev.frost819.newbv.app.ui.state.search.TypedSearchResult
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.repositories.SearchFilterDuration
import dev.frost819.newbv.biliapi.repositories.SearchFilterOrderType
import dev.frost819.newbv.biliapi.repositories.SearchRepository
import dev.frost819.newbv.biliapi.repositories.SearchType
import dev.frost819.newbv.biliapi.repositories.SearchTypePage
import dev.frost819.newbv.biliapi.repositories.SearchTypeResult
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import dev.frost819.newbv.data.datastore.ApiType as DataApiType

/**
 * 搜索结果页 ViewModel。
 *
 * 管理 5 类搜索结果（视频/番剧/影视/用户/直播间）的加载、分页、筛选。
 *
 * 搜索关键词由导航路由 [dev.frost819.newbv.app.ui.navigation.SearchResultRoute] 经
 * [SavedStateHandle] 传入，在初始化时自动加载。ViewModel 在导航返回时被保留，
 * 因此从详情页返回不会重复加载。
 *
 * @param searchRepository 搜索数据仓库
 * @param savedStateHandle 导航参数（keyword）
 */
@HiltViewModel
class SearchResultViewModel
    @Inject
    constructor(
        private val searchRepository: SearchRepository,
        savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val logger = Loggers.get("SearchResultViewModel")

        /** 路由传入的搜索关键词。 */
        private val routeKeyword: String = savedStateHandle.get<String>("keyword").orEmpty()

        companion object {
            private const val LOAD_TIMEOUT_MS = 10_000L
            private const val MAX_DUPLICATE_PAGES = 3
        }

        private var queryGeneration = 0L
        private val requests = mutableMapOf<SearchType, Job>()
        private val _uiState = MutableStateFlow(SearchResultUiState())
        val uiState = _uiState.asStateFlow()

        init {
            if (routeKeyword.isNotBlank()) {
                search(routeKeyword)
            }
        }

        fun search(keyword: String) {
            resetQuery(_uiState.value.copy(keyword = keyword))
            SearchType.entries.forEach { loadMore(it) }
        }

        private fun resetQuery(state: SearchResultUiState) {
            queryGeneration++
            requests.values.forEach { it.cancel() }
            requests.clear()
            _uiState.value = state.copy(results = SearchType.entries.associateWith { TypedSearchResult(it) })
        }

        /**
         * 切换当前激活的搜索类型 Tab。
         */
        fun switchType(type: SearchType) {
            _uiState.update { it.copy(activeType = type) }
            val result = _uiState.value.results[type] ?: return
            if (result.items.isEmpty() && !result.isLoading && result.hasMore) {
                loadMore(type)
            }
        }

        /**
         * 加载更多数据。
         *
         * 若当前类型正在加载或已无更多数据，则跳过。
         */
        fun loadMore(type: SearchType) {
            val state = _uiState.value
            val keyword = state.keyword
            if (keyword.isBlank()) return

            val result = state.results[type] ?: return
            if (result.isLoading || !result.hasMore) return

            updateResult(type) { it.copy(isLoading = true, error = false) }

            val generation = queryGeneration
            requests[type] =
                viewModelScope.launch {
                    val next =
                        try {
                            withTimeout(LOAD_TIMEOUT_MS) { loadPage(state, result) }
                        } catch (_: TimeoutCancellationException) {
                            result.copy(isLoading = false, error = true)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            logger.warn { "Failed to load search result: type=$type" }
                            result.copy(isLoading = false, error = true)
                        }
                    ensureActive()
                    if (generation == queryGeneration) updateResult(type) { next }
                }
        }

        private suspend fun loadPage(
            query: SearchResultUiState,
            previous: TypedSearchResult,
        ): TypedSearchResult {
            val seen = previous.items.mapTo(mutableSetOf()) { it.stableKey() }
            val api = if (Prefs.apiType == DataApiType.App) ApiType.App else ApiType.Web
            var cursor = previous.page
            repeat(MAX_DUPLICATE_PAGES) {
                val response =
                    searchRepository.searchType(
                        keyword = query.keyword,
                        type = previous.type,
                        tid = null,
                        order = query.selectedOrder,
                        duration = query.selectedDuration,
                        page = cursor,
                        preferApiType = api,
                    )
                currentCoroutineContext().ensureActive()
                val fresh = response.items(previous.type).filter { seen.add(it.stableKey()) }
                val more = response.hasMore && response.page != cursor && response.page != SearchTypePage()
                if (fresh.isNotEmpty() || !more) {
                    return previous.copy(
                        items = previous.items + fresh,
                        page = response.page,
                        isLoading = false,
                        hasMore = more,
                        error = false,
                    )
                }
                cursor = response.page
            }
            return previous.copy(page = cursor, isLoading = false, hasMore = false, error = false)
        }

        private fun SearchTypeResult.items(type: SearchType): List<SearchResultItem> =
            when (type) {
                SearchType.Video -> videos.map { SearchResultItem.VideoItem(it) }
                SearchType.MediaBangumi, SearchType.MediaFt -> pgcs.map { SearchResultItem.PgcItem(it) }
                SearchType.BiliUser -> users.map { SearchResultItem.UserItem(it) }
                SearchType.LiveRoom -> liveRooms.map { SearchResultItem.LiveRoomItem(it) }
            }

        private fun SearchResultItem.stableKey(): Long =
            when (this) {
                is SearchResultItem.VideoItem -> video.aid
                is SearchResultItem.PgcItem -> pgc.seasonId.toLong()
                is SearchResultItem.UserItem -> user.mid
                is SearchResultItem.LiveRoomItem -> room.roomId
            }

        /**
         * 更新筛选条件并重新搜索。
         */
        fun updateFilter(
            order: SearchFilterOrderType,
            duration: SearchFilterDuration,
        ) {
            val state = _uiState.value.copy(selectedOrder = order, selectedDuration = duration, showFilter = false)
            resetQuery(state)
            loadMore(state.activeType)
        }

        /** 显示/隐藏筛选弹窗。 */
        fun toggleFilter(show: Boolean) {
            _uiState.update { it.copy(showFilter = show) }
        }

        private fun updateResult(
            type: SearchType,
            block: (TypedSearchResult) -> TypedSearchResult,
        ) {
            _uiState.update { state ->
                val current = state.results[type] ?: return@update state
                state.copy(results = state.results.toMutableMap().apply { put(type, block(current)) })
            }
        }
    }
