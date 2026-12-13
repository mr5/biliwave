package dev.frost819.newbv.app.viewmodel.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.ui.state.search.SearchInputUiState
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.repositories.SearchRepository
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.repository.SearchHistoryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import javax.inject.Inject
import dev.frost819.newbv.data.datastore.ApiType as DataApiType

/**
 * 搜索输入页 ViewModel。
 *
 * 管理搜索关键词输入、热搜词加载、搜索建议、搜索历史增删。
 *
 * @param searchRepository 搜索数据仓库
 * @param searchHistoryRepository 搜索历史持久化仓库
 */
@HiltViewModel
class SearchInputViewModel
    @Inject
    constructor(
        private val searchRepository: SearchRepository,
        private val searchHistoryRepository: SearchHistoryRepository,
    ) : ViewModel() {
        private val logger = Loggers.get("SearchInputViewModel")

        companion object {
            private const val LOAD_TIMEOUT_MS = 10_000L
        }

        private val _uiState = MutableStateFlow(SearchInputUiState())
        val uiState = _uiState.asStateFlow()
        private var submission: Job? = null
        private var suggestionJob: Job? = null
        private var historiesJob: Job? = null
        private var hotwordsJob: Deferred<Boolean>? = null
        private var hotwordsGeneration = 0L

        init {
            loadHotwords()
            loadHistories()
        }

        /**
         * 更新搜索关键词。
         *
         * keyword 非空时自动触发搜索建议加载。
         *
         * @return 本次编辑的修订号，供输入框识别尚未追上本地编辑的状态回显。
         */
        fun updateKeyword(keyword: String): Long {
            suggestionJob?.cancel()
            val updated =
                _uiState.updateAndGet {
                    it.copy(
                        keyword = keyword,
                        keywordRevision = it.keywordRevision + 1,
                        suggests = emptyList(),
                        isLoadingSuggests = keyword.isNotBlank(),
                    )
                }
            if (updated.isLoadingSuggests) loadSuggests(updated)
            return updated.keywordRevision
        }

        /** 同一轮确认只发出一次导航，历史写入独立完成。 */
        fun commitSearch(
            keyword: String,
            onCompleted: () -> Unit = {},
        ) {
            if (keyword.isBlank() || submission?.isActive == true) return
            submission =
                viewModelScope.launch {
                    onCompleted()
                    changeHistories { searchHistoryRepository.addHistory(keyword) }
                    yield()
                }
        }

        fun deleteHistory(keyword: String) = changeHistories { searchHistoryRepository.deleteHistory(keyword) }

        fun clearAllHistories() = changeHistories { searchHistoryRepository.clearAll() }

        private fun changeHistories(change: suspend () -> Unit) {
            viewModelScope.launch {
                try {
                    change()
                    loadHistories()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    logger.warn { "Failed to update search history" }
                }
            }
        }

        /** 刷新热搜词。 */
        fun refreshHotwords() {
            hotwordsGeneration++
            hotwordsJob?.cancel()
            _uiState.update { it.copy(isLoadingHotwords = false, hotwordsError = false) }
            loadHotwords()
        }

        /** 本次实际热词请求完成后才返回；空响应成功，异常失败，取消继续抛出。 */
        suspend fun refreshForUser(): Boolean {
            refreshHotwords()
            val request = hotwordsJob ?: return false
            return try {
                request.await()
            } catch (error: CancellationException) {
                request.cancel()
                throw error
            }
        }

        private fun loadHotwords() {
            if (_uiState.value.isLoadingHotwords) return
            val generation = hotwordsGeneration
            _uiState.update { it.copy(isLoadingHotwords = true, hotwordsError = false) }
            hotwordsJob =
                viewModelScope.async {
                    try {
                        val hotwords =
                            withTimeout(LOAD_TIMEOUT_MS) {
                                searchRepository.getSearchHotwords(
                                    limit = 50,
                                    preferApiType = if (Prefs.apiType == DataApiType.App) ApiType.App else ApiType.Web,
                                )
                            }
                        currentCoroutineContext().ensureActive()
                        if (generation != hotwordsGeneration) return@async false
                        _uiState.update { it.copy(hotwords = hotwords, hotwordsError = false) }
                        logger.info { "Loaded hotwords: ${hotwords.size}" }
                        true
                    } catch (error: TimeoutCancellationException) {
                        reportHotwordsFailure(error, generation)
                        false
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        reportHotwordsFailure(error, generation)
                        false
                    } finally {
                        if (generation == hotwordsGeneration) _uiState.update { it.copy(isLoadingHotwords = false) }
                    }
                }
        }

        private fun reportHotwordsFailure(
            error: Exception,
            generation: Long,
        ) {
            if (generation != hotwordsGeneration) return
            logger.warn { "Failed to load hotwords: $error" }
            _uiState.update { it.copy(hotwordsError = true) }
        }

        private fun loadSuggests(request: SearchInputUiState) {
            suggestionJob =
                viewModelScope.launch {
                    val suggestions =
                        try {
                            withTimeout(LOAD_TIMEOUT_MS) {
                                searchRepository.getSearchSuggest(
                                    keyword = request.keyword,
                                    preferApiType = if (Prefs.apiType == DataApiType.App) ApiType.App else ApiType.Web,
                                )
                            }
                        } catch (_: TimeoutCancellationException) {
                            emptyList()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            emptyList()
                        }
                    ensureActive()
                    _uiState.update {
                        if (it.keywordRevision != request.keywordRevision) return@update it
                        it.copy(suggests = suggestions, isLoadingSuggests = false)
                    }
                }
        }

        private fun loadHistories() {
            historiesJob?.cancel()
            historiesJob =
                viewModelScope.launch {
                    try {
                        val histories = searchHistoryRepository.getHistories(20)
                        ensureActive()
                        _uiState.update { it.copy(histories = histories) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        logger.warn { "Failed to load search history" }
                    }
                }
        }
    }
