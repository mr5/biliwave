package dev.frost819.newbv.app.viewmodel.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.data.AccountRepositoryImpl
import dev.frost819.newbv.biliapi.entity.home.RecommendPage
import dev.frost819.newbv.biliapi.entity.rank.PopularSource
import dev.frost819.newbv.biliapi.entity.rank.PopularVideoPage
import dev.frost819.newbv.biliapi.entity.ugc.UgcItem
import dev.frost819.newbv.biliapi.entity.user.DynamicUpdatedAuthor
import dev.frost819.newbv.biliapi.entity.user.DynamicVideo
import dev.frost819.newbv.biliapi.repositories.RecommendVideoRepository
import dev.frost819.newbv.biliapi.repositories.UserRepository
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.HomeTopNavItem
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import dev.frost819.newbv.biliapi.entity.ApiType as BiliApiType
import dev.frost819.newbv.data.datastore.ApiType as DataApiType

/** 网络请求超时时间（毫秒）。 */
private const val LOAD_TIMEOUT_MS = 10_000L

/**
 * 首页 Tab 状态。
 */
data class HomeUiState(
    val recommendItems: List<UgcItem> = emptyList(),
    val recommendLoading: Boolean = false,
    val recommendHasMore: Boolean = true,
    val recommendError: Boolean = false,
    val popularItems: List<UgcItem> = emptyList(),
    val popularSource: PopularSource = PopularSource.General,
    val popularLoading: Boolean = false,
    val popularHasMore: Boolean = true,
    val popularError: Boolean = false,
    val dynamicItems: List<DynamicVideo> = emptyList(),
    val dynamicLoading: Boolean = false,
    val dynamicHasMore: Boolean = true,
    val dynamicError: Boolean = false,
    val dynamicUpdatedAuthors: List<DynamicUpdatedAuthor> = emptyList(),
    val dynamicAuthorsLoading: Boolean = false,
    val dynamicAuthorsError: Boolean = false,
    val isLogin: Boolean = false,
    val currentUid: Long = 0L,
)

/**
 * 首页 ViewModel。
 *
 * 管理推荐、热门、动态三个 Tab 的数据加载、分页、刷新。
 * 使用 [StateFlow] 暴露状态，UI 通过 [uiState] 观察。
 *
 * @property recommendVideoRepository 推荐/热门数据仓库。
 * @property userRepository 动态数据仓库。
 * @property accountRepository 账户仓库（监听登录状态变化）。
 */
@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        private val recommendVideoRepository: RecommendVideoRepository,
        private val userRepository: UserRepository,
        private val accountRepository: AccountRepositoryImpl,
    ) : ViewModel() {
        private val logger = Loggers.get("HomeViewModel")

        /** 将 data 层 ApiType 映射为 bili-api 层 ApiType。 */
        private fun prefApiType(): BiliApiType =
            when (Prefs.apiType) {
                DataApiType.Web -> BiliApiType.Web
                DataApiType.App -> BiliApiType.App
            }

        private val _uiState = MutableStateFlow(HomeUiState())
        val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

        private var recommendNextPage = RecommendPage()
        private var popularNextPage = PopularVideoPage()
        private var dynamicCurrentPage = 0
        private var dynamicHistoryOffset: String? = null
        private var dynamicUpdateBaseline: String? = null
        private var recommendGeneration = 0L
        private var popularGeneration = 0L
        private var dynamicGeneration = 0L
        private var dynamicAuthorsGeneration = 0L
        private var dynamicAuthorsJob: Job? = null
        private var recommendJob: Deferred<Boolean>? = null
        private var popularJob: Deferred<Boolean>? = null
        private var dynamicJob: Deferred<Boolean>? = null

        init {
            _uiState.update { it.copy(isLogin = Prefs.isLogin) }
            loadRecommend()
            loadPopular()
            if (Prefs.isLogin) loadDynamic()

            viewModelScope.launch {
                accountRepository.uiState
                    .map { it.uid to it.isLogin }
                    .distinctUntilChanged()
                    .collect { (uid, isLogin) ->
                        if (isLogin != _uiState.value.isLogin) {
                            updateLoginState(isLogin)
                        } else if (isLogin && uid != 0L && uid != _uiState.value.currentUid) {
                            onUserSwitched(uid)
                        }
                    }
            }
        }

        /** 加载推荐，空首屏最多补齐三页；部分失败继续展示已经获取的内容。 */
        fun loadRecommend() {
            requestRecommend(reset = false)
        }

        private fun requestRecommend(reset: Boolean): Deferred<Boolean>? {
            if (reset) {
                recommendGeneration++
                recommendJob?.cancel()
                recommendNextPage = RecommendPage()
                _uiState.update {
                    it.copy(
                        recommendItems = emptyList(),
                        recommendHasMore = true,
                        recommendError = false,
                        recommendLoading = false,
                    )
                }
            }
            val current = _uiState.value
            if (current.recommendLoading) return null
            val requestGeneration = recommendGeneration
            val isFirstLoad = current.recommendItems.isEmpty()
            _uiState.update { it.copy(recommendLoading = true, recommendError = false) }
            return viewModelScope
                .async {
                    var failed = false
                    try {
                        val maxLoadCount = if (isFirstLoad) 3 else 1
                        var loadCount = 0
                        while (loadCount < maxLoadCount) {
                            val data =
                                withTimeout(LOAD_TIMEOUT_MS) {
                                    recommendVideoRepository.getRecommendVideos(recommendNextPage, prefApiType())
                                }
                            currentCoroutineContext().ensureActive()
                            if (requestGeneration != recommendGeneration) return@async false
                            recommendNextPage = data.nextPage
                            if (data.items.isEmpty()) {
                                _uiState.update { it.copy(recommendHasMore = false) }
                                break
                            }
                            _uiState.update { it.copy(recommendItems = it.recommendItems + data.items) }
                            loadCount++
                            if (!isFirstLoad || _uiState.value.recommendItems.size >= 24) break
                        }
                        true
                    } catch (error: TimeoutCancellationException) {
                        logger.error(error) { "Load recommend videos timeout" }
                        failed = true
                        false
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        logger.error(error) { "Failed to load recommend videos" }
                        failed = true
                        false
                    } finally {
                        if (requestGeneration == recommendGeneration) {
                            val hasItems = _uiState.value.recommendItems.isNotEmpty()
                            // 列表展示仍允许部分内容；返回值独立保留本次补页失败，不能伪报成功。
                            val showError = failed && (!hasItems || !isFirstLoad)
                            _uiState.update { it.copy(recommendLoading = false, recommendError = showError) }
                        }
                    }
                }.also { recommendJob = it }
        }

        /** 清空推荐数据并重新加载，取消旧分页，保留原非等待入口。 */
        fun refreshRecommend() {
            requestRecommend(reset = true)
        }

        /** 加载更多热门视频；失败保留已有内容和失败页游标。 */
        fun loadPopular() {
            requestPopular(reset = false)
        }

        /** 真实切换热门来源；同来源焦点恢复不重复请求，旧请求不能污染新来源。 */
        fun selectPopularSource(source: PopularSource) {
            if (source.id == _uiState.value.popularSource.id) return
            requestPopular(reset = true, selectedSource = source)
        }

        private fun requestPopular(
            reset: Boolean,
            selectedSource: PopularSource = _uiState.value.popularSource,
        ): Deferred<Boolean>? {
            if (reset) {
                popularGeneration++
                popularJob?.cancel()
                popularNextPage = PopularVideoPage()
                _uiState.update {
                    it.copy(
                        popularSource = selectedSource,
                        popularItems = emptyList(),
                        popularHasMore = true,
                        popularError = false,
                        popularLoading = false,
                    )
                }
            }
            val current = _uiState.value
            if (current.popularLoading || !current.popularHasMore) return null
            val requestGeneration = popularGeneration
            val source = current.popularSource
            val page = popularNextPage
            _uiState.update { it.copy(popularLoading = true, popularError = false) }
            return viewModelScope
                .async {
                    try {
                        val data =
                            withTimeout(LOAD_TIMEOUT_MS) {
                                recommendVideoRepository.getPopularVideos(page, prefApiType(), source)
                            }
                        currentCoroutineContext().ensureActive()
                        if (requestGeneration != popularGeneration) return@async false
                        if (source is PopularSource.Ranking && data.list.isNotEmpty()) {
                            val previous =
                                _uiState.value.popularItems
                                    .map { it.aid }
                                    .toSet()
                            check(data.list.any { it.aid !in previous }) { "Ranking page did not advance" }
                        }
                        popularNextPage = data.nextPage
                        _uiState.update {
                            it.copy(popularItems = it.popularItems + data.list, popularHasMore = !data.noMore)
                        }
                        true
                    } catch (error: TimeoutCancellationException) {
                        popularFailure(error, requestGeneration)
                        false
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        popularFailure(error, requestGeneration)
                        false
                    } finally {
                        if (requestGeneration == popularGeneration) _uiState.update { it.copy(popularLoading = false) }
                    }
                }.also { popularJob = it }
        }

        private fun popularFailure(
            error: Exception,
            requestGeneration: Long,
        ) {
            if (requestGeneration != popularGeneration) return
            logger.error(error) { "Failed to load popular videos" }
            _uiState.update { it.copy(popularError = true) }
        }

        /** 清空热门数据并请求第一页，取消旧分页。 */
        fun refreshPopular() {
            requestPopular(reset = true)
        }

        /** 加载动态下一页，未登录时不请求。 */
        fun loadDynamic() {
            requestDynamic(reset = false)
        }

        private fun requestDynamic(reset: Boolean): Deferred<Boolean>? {
            if (reset) {
                dynamicGeneration++
                dynamicJob?.cancel()
                dynamicCurrentPage = 0
                dynamicHistoryOffset = null
                dynamicUpdateBaseline = null
                _uiState.update {
                    it.copy(
                        dynamicItems = emptyList(),
                        dynamicHasMore = true,
                        dynamicError = false,
                        dynamicLoading = false,
                    )
                }
            }
            val current = _uiState.value
            if (!current.isLogin || current.dynamicLoading || !current.dynamicHasMore) return null
            val requestGeneration = dynamicGeneration
            val page = dynamicCurrentPage + 1
            val offset = dynamicHistoryOffset.orEmpty()
            val baseline = dynamicUpdateBaseline.orEmpty()
            val authorsGeneration =
                if (page == 1) {
                    dynamicAuthorsJob?.cancel()
                    ++dynamicAuthorsGeneration
                } else {
                    dynamicAuthorsGeneration
                }
            _uiState.update {
                it.copy(
                    dynamicLoading = true,
                    dynamicError = false,
                    dynamicAuthorsLoading = if (page == 1) true else it.dynamicAuthorsLoading,
                    dynamicAuthorsError = if (page == 1) false else it.dynamicAuthorsError,
                )
            }
            return viewModelScope
                .async {
                    try {
                        val data =
                            withTimeout(LOAD_TIMEOUT_MS) {
                                userRepository.getDynamicVideos(page, offset, baseline, prefApiType())
                            }
                        currentCoroutineContext().ensureActive()
                        if (requestGeneration != dynamicGeneration) return@async false
                        dynamicCurrentPage = page
                        dynamicHistoryOffset = data.historyOffset
                        dynamicUpdateBaseline = data.updateBaseline
                        _uiState.update {
                            it.copy(
                                dynamicItems = it.dynamicItems + data.videos,
                                dynamicHasMore = data.hasMore,
                                dynamicUpdatedAuthors =
                                    if (page == 1 &&
                                        authorsGeneration == dynamicAuthorsGeneration &&
                                        !data.authorsError
                                    ) {
                                        updatedDynamicAuthors(data.updatedAuthors)
                                    } else {
                                        it.dynamicUpdatedAuthors
                                    },
                                dynamicAuthorsError =
                                    if (page == 1 &&
                                        authorsGeneration == dynamicAuthorsGeneration
                                    ) {
                                        data.authorsError
                                    } else {
                                        it.dynamicAuthorsError
                                    },
                            )
                        }
                        !data.authorsError
                    } catch (error: TimeoutCancellationException) {
                        dynamicFailure(error, requestGeneration)
                        if (page == 1 && authorsGeneration == dynamicAuthorsGeneration) {
                            _uiState.update { it.copy(dynamicAuthorsError = true) }
                        }
                        false
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        dynamicFailure(error, requestGeneration)
                        if (page == 1 && authorsGeneration == dynamicAuthorsGeneration) {
                            _uiState.update { it.copy(dynamicAuthorsError = true) }
                        }
                        false
                    } finally {
                        if (requestGeneration == dynamicGeneration) {
                            _uiState.update {
                                it.copy(
                                    dynamicLoading = false,
                                    dynamicAuthorsLoading =
                                        if (page == 1 &&
                                            authorsGeneration == dynamicAuthorsGeneration
                                        ) {
                                            false
                                        } else {
                                            it.dynamicAuthorsLoading
                                        },
                                )
                            }
                        }
                    }
                }.also { dynamicJob = it }
        }

        private fun dynamicFailure(
            error: Exception,
            requestGeneration: Long,
        ) {
            if (requestGeneration != dynamicGeneration) return
            logger.error(error) { "Failed to load dynamic videos" }
            _uiState.update { it.copy(dynamicError = true) }
        }

        /** 清空动态并请求第一页；未登录时仍保留空状态。 */
        fun refreshDynamic() {
            requestDynamic(reset = true)
        }

        /** 独立重试更新作者列表；不替换视频、分页游标或视频滚动状态。 */
        fun retryDynamicAuthors() {
            if (!_uiState.value.isLogin || _uiState.value.dynamicAuthorsLoading) return
            dynamicAuthorsJob?.cancel()
            val generation = ++dynamicAuthorsGeneration
            val feedGeneration = dynamicGeneration
            _uiState.update { it.copy(dynamicAuthorsLoading = true) }
            dynamicAuthorsJob =
                viewModelScope.launch {
                    try {
                        val data =
                            withTimeout(LOAD_TIMEOUT_MS) {
                                userRepository.getDynamicVideos(1, "", "", prefApiType())
                            }
                        currentCoroutineContext().ensureActive()
                        if (generation != dynamicAuthorsGeneration || feedGeneration != dynamicGeneration) return@launch
                        _uiState.update {
                            it.copy(
                                dynamicUpdatedAuthors =
                                    if (data.authorsError) {
                                        it.dynamicUpdatedAuthors
                                    } else {
                                        updatedDynamicAuthors(
                                            data.updatedAuthors,
                                        )
                                    },
                                dynamicAuthorsError = data.authorsError,
                            )
                        }
                    } catch (_: TimeoutCancellationException) {
                        if (generation == dynamicAuthorsGeneration && feedGeneration == dynamicGeneration) {
                            _uiState.update { it.copy(dynamicAuthorsError = true) }
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        if (generation == dynamicAuthorsGeneration && feedGeneration == dynamicGeneration) {
                            _uiState.update { it.copy(dynamicAuthorsError = true) }
                        }
                    } finally {
                        if (generation == dynamicAuthorsGeneration && feedGeneration == dynamicGeneration) {
                            _uiState.update { it.copy(dynamicAuthorsLoading = false) }
                        }
                    }
                }
        }

        private fun updatedDynamicAuthors(authors: List<DynamicUpdatedAuthor>): List<DynamicUpdatedAuthor> =
            authors.filter { it.hasUpdate && it.mid > 0 && it.name.isNotBlank() }.distinctBy { it.mid }

        /**
         * 刷新当前 Tab 并等待本次所有首屏请求；任一补页失败返回 false，空内容成功。
         *
         * @param tab 当前实际首页 Tab；未登录的动态无法请求，返回 false。
         * @throws CancellationException 调用方取消或本次请求被更新的刷新取代。
         */
        suspend fun refreshForUser(tab: HomeTopNavItem): Boolean {
            val request =
                when (tab) {
                    HomeTopNavItem.Recommend -> requestRecommend(reset = true)
                    HomeTopNavItem.Popular -> requestPopular(reset = true)
                    HomeTopNavItem.Dynamics -> requestDynamic(reset = true)
                } ?: return false
            val requestGeneration = generationFor(tab)
            return try {
                val success = request.await()
                if (requestGeneration != generationFor(tab)) throw CancellationException("Home refresh superseded")
                success
            } catch (error: CancellationException) {
                request.cancel()
                throw error
            }
        }

        private fun generationFor(tab: HomeTopNavItem): Long =
            when (tab) {
                HomeTopNavItem.Recommend -> recommendGeneration
                HomeTopNavItem.Popular -> popularGeneration
                HomeTopNavItem.Dynamics -> dynamicGeneration
            }

        /**
         * 刷新指定 Tab 的数据。
         *
         * @param tab 目标 Tab。
         */
        fun refresh(tab: dev.frost819.newbv.data.datastore.HomeTopNavItem) {
            when (tab) {
                dev.frost819.newbv.data.datastore.HomeTopNavItem.Recommend -> refreshRecommend()
                dev.frost819.newbv.data.datastore.HomeTopNavItem.Popular -> refreshPopular()
                dev.frost819.newbv.data.datastore.HomeTopNavItem.Dynamics -> refreshDynamic()
            }
        }

        /**
         * 加载指定 Tab 的更多数据。
         *
         * @param tab 目标 Tab。
         */
        fun loadMore(tab: dev.frost819.newbv.data.datastore.HomeTopNavItem) {
            when (tab) {
                dev.frost819.newbv.data.datastore.HomeTopNavItem.Recommend -> loadRecommend()
                dev.frost819.newbv.data.datastore.HomeTopNavItem.Popular -> loadPopular()
                dev.frost819.newbv.data.datastore.HomeTopNavItem.Dynamics -> loadDynamic()
            }
        }

        /**
         * 更新登录状态（登录/登出时调用）。
         */
        fun updateLoginState(isLogin: Boolean) {
            _uiState.update { it.copy(isLogin = isLogin) }
            if (isLogin) {
                if (_uiState.value.dynamicItems.isEmpty()) loadDynamic()
            } else {
                dynamicGeneration++
                dynamicAuthorsGeneration++
                dynamicAuthorsJob?.cancel()
                dynamicJob?.cancel()
                dynamicCurrentPage = 0
                dynamicHistoryOffset = null
                dynamicUpdateBaseline = null
                _uiState.update {
                    it.copy(
                        dynamicItems = emptyList(),
                        dynamicUpdatedAuthors = emptyList(),
                        dynamicAuthorsLoading = false,
                        dynamicAuthorsError = false,
                        dynamicHasMore = true,
                        dynamicError = false,
                        dynamicLoading = false,
                        currentUid = 0L,
                    )
                }
            }
        }

        /**
         * 切换用户后刷新所有数据。
         *
         * 清空推荐/热门/动态列表并重新加载，确保展示新用户的个性化内容。
         *
         * @param uid 新用户 UID。
         */
        private fun onUserSwitched(uid: Long) {
            _uiState.update {
                it.copy(
                    currentUid = uid,
                    dynamicUpdatedAuthors = emptyList(),
                    dynamicAuthorsLoading = false,
                    dynamicAuthorsError = false,
                )
            }
            refreshRecommend()
            refreshPopular()
            refreshDynamic()
        }
    }
