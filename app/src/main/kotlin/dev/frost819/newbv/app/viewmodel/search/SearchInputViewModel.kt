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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
            val updated =
                _uiState.updateAndGet {
                    it.copy(keyword = keyword, keywordRevision = it.keywordRevision + 1)
                }
            if (keyword.isNotEmpty()) {
                loadSuggests(keyword)
            } else {
                _uiState.update { it.copy(suggests = emptyList()) }
            }
            return updated.keywordRevision
        }

        /**
         * 提交搜索：记录历史。
         *
         * @param keyword 搜索关键词
         */
        fun commitSearch(
            keyword: String,
            onCompleted: () -> Unit = {},
        ) {
            if (keyword.isBlank()) return
            viewModelScope.launch {
                // 页面会在提交后跳转，确保数据库写入不会因源页面销毁而被取消。
                withContext(NonCancellable) {
                    searchHistoryRepository.addHistory(keyword)
                }
                loadHistories()
                onCompleted()
            }
        }

        /** 删除指定搜索历史。 */
        fun deleteHistory(keyword: String) {
            viewModelScope.launch {
                searchHistoryRepository.deleteHistory(keyword)
                loadHistories()
            }
        }

        /** 清空全部搜索历史。 */
        fun clearAllHistories() {
            viewModelScope.launch {
                searchHistoryRepository.clearAll()
                loadHistories()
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

        private fun loadSuggests(keyword: String) {
            _uiState.update { it.copy(isLoadingSuggests = true) }

            viewModelScope.launch {
                runCatching {
                    withTimeout(LOAD_TIMEOUT_MS) {
                        searchRepository.getSearchSuggest(
                            keyword = keyword,
                            preferApiType = if (Prefs.apiType == DataApiType.App) ApiType.App else ApiType.Web,
                        )
                    }
                }.onSuccess { suggests ->
                    _uiState.update { it.copy(suggests = suggests, isLoadingSuggests = false) }
                }.onFailure { e ->
                    if (e is CancellationException && e !is TimeoutCancellationException) {
                        throw e
                    }
                    logger.warn { "Failed to load suggests: $e" }
                    _uiState.update { it.copy(suggests = emptyList(), isLoadingSuggests = false) }
                }
            }
        }

        private fun loadHistories() {
            viewModelScope.launch {
                runCatching {
                    searchHistoryRepository.getHistories(20)
                }.onSuccess { histories ->
                    _uiState.update { it.copy(histories = histories) }
                }.onFailure { e ->
                    logger.warn { "Failed to load histories: $e" }
                }
            }
        }
    }
