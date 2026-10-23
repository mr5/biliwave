package dev.frost819.newbv.app.viewmodel.user

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.biliapi.entity.user.SpaceCategory
import dev.frost819.newbv.biliapi.entity.user.SpaceCollection
import dev.frost819.newbv.biliapi.entity.user.SpaceVideo
import dev.frost819.newbv.biliapi.entity.user.SpaceVideoOrder
import dev.frost819.newbv.biliapi.entity.user.SpaceVideoPage
import dev.frost819.newbv.biliapi.repositories.UserRepository
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import dev.frost819.newbv.biliapi.entity.ApiType as BiliApiType
import dev.frost819.newbv.data.datastore.ApiType as DataApiType

private const val LOAD_TIMEOUT_MS = 10_000L

/** 作者真实资料、投稿筛选以及合集 / 系列目录；未知统计保留 null。 */
data class UserSpaceUiState(
    val mid: Long = 0L,
    val name: String = "",
    val face: String = "",
    val videos: List<SpaceVideo> = emptyList(),
    val loading: Boolean = false,
    val error: Boolean = false,
    val hasMore: Boolean = true,
    val topPhoto: String = "",
    val sign: String = "",
    val level: Int? = null,
    val vipLabel: String? = null,
    val following: Int? = null,
    val follower: Int? = null,
    val profileLoading: Boolean = false,
    val profileError: Boolean = false,
    val order: SpaceVideoOrder = SpaceVideoOrder.PubDate,
    val selectedTid: Int = 0,
    val categories: List<SpaceCategory> = emptyList(),
    val totalVideoCount: Int? = null,
    val categoriesError: Boolean = false,
    val collections: List<SpaceCollection> = emptyList(),
    val collectionsLoading: Boolean = false,
    val collectionsError: Boolean = false,
    val collectionsHasMore: Boolean = true,
    val selectedCollection: SpaceCollection? = null,
)

/**
 * 加载作者资料、真实分类投稿与合集成员。
 * 每种请求捕获作者与来源代际，切作者 / 筛选时旧响应即使不合作取消也不能覆盖新页。
 */
@HiltViewModel
class UserSpaceViewModel
    @Inject
    constructor(
        private val userRepository: UserRepository,
    ) : ViewModel() {
        private val logger = Loggers.get("UserSpaceViewModel")
        private val _uiState = MutableStateFlow(UserSpaceUiState())

        /** 当前作者页面可观察状态。 */
        val uiState: StateFlow<UserSpaceUiState> = _uiState.asStateFlow()

        private var identityGeneration = 0L
        private var videoGeneration = 0L
        private var profileGeneration = 0L
        private var categoryGeneration = 0L
        private var videoPage = SpaceVideoPage()
        private var collectionPage = 1
        private var collectionsLoaded = false
        private var videoJob: Job? = null
        private var profileJob: Job? = null
        private var categoryJob: Job? = null
        private var collectionJob: Job? = null

        private fun prefApiType(): BiliApiType =
            when (Prefs.apiType) {
                DataApiType.Web -> BiliApiType.Web
                DataApiType.App -> BiliApiType.App
            }

        /** 初始化作者；路由昵称 / 头像只作为真实资料返回前的种子，同作者返回不重复加载。 */
        fun init(
            mid: Long,
            name: String = "",
            face: String? = null,
        ) {
            if (mid <= 0L || _uiState.value.mid == mid) return
            identityGeneration++
            videoGeneration++
            videoJob?.cancel()
            profileJob?.cancel()
            categoryJob?.cancel()
            collectionJob?.cancel()
            videoPage = SpaceVideoPage()
            collectionPage = 1
            collectionsLoaded = false
            _uiState.value = UserSpaceUiState(mid = mid, name = name, face = face.orEmpty())
            retryProfile()
            if (prefApiType() == BiliApiType.App) loadCategories()
            loadVideos(mid)
        }

        /** 刷新当前真实来源并重置其第一页，取消在途页而不被旧 loading 阻挡。 */
        fun refresh(mid: Long) {
            if (mid != _uiState.value.mid || mid <= 0) return
            restartVideos()
            retryProfile()
            if (prefApiType() == BiliApiType.App) loadCategories()
        }

        /** 按真实接口排序全部 / 分类投稿；合集的成员顺序不冒充点击量排序。 */
        fun selectOrder(order: SpaceVideoOrder) {
            if (_uiState.value.order == order || _uiState.value.selectedCollection != null) return
            _uiState.update { it.copy(order = order) }
            restartVideos()
        }

        /** 选择服务端返回的实际 tid，0 表示全部投稿。 */
        fun selectCategory(tid: Int) {
            val state = _uiState.value
            if (tid != 0 && state.categories.none { it.tid == tid }) return
            if (state.selectedTid == tid && state.selectedCollection == null) return
            _uiState.update { it.copy(selectedTid = tid, selectedCollection = null) }
            restartVideos()
        }

        /** 退出合集 / 系列成员页，恢复原分类和排序的真实投稿来源。 */
        fun showAllVideos() {
            if (_uiState.value.selectedCollection == null) return
            _uiState.update { it.copy(selectedCollection = null) }
            restartVideos()
        }

        /** 从本作者真实目录进入合集 / 系列，正 ID 与命名空间均须匹配。 */
        fun selectCollection(collection: SpaceCollection) {
            val state = _uiState.value
            if (collection.mid != state.mid ||
                collection.id <= 0 ||
                state.collections.none { it.key == collection.key }
            ) {
                return
            }
            if (state.selectedCollection?.key == collection.key) return
            _uiState.update { it.copy(selectedCollection = collection) }
            restartVideos()
        }

        private fun restartVideos() {
            videoGeneration++
            videoJob?.cancel()
            videoPage = SpaceVideoPage()
            _uiState.update { it.copy(videos = emptyList(), loading = false, hasMore = true, error = false) }
            loadVideos(_uiState.value.mid)
        }

        /** 加载当前来源下一页；成功应用前不推进游标，重复页失败可在同游标重试。 */
        fun loadVideos(mid: Long) {
            val state = _uiState.value
            if (mid <= 0 || mid != state.mid || state.loading || !state.hasMore) return
            val generation = videoGeneration
            val requestPage = videoPage
            val api = prefApiType()
            _uiState.update { it.copy(loading = true, error = false) }
            videoJob =
                viewModelScope.launch {
                    val result =
                        timedRequest {
                            val data =
                                state.selectedCollection?.let {
                                    userRepository.getSpaceCollectionVideos(
                                        it,
                                        requestPage,
                                    )
                                }
                                    ?: userRepository.getSpaceVideos(
                                        mid,
                                        state.order,
                                        requestPage,
                                        api,
                                        tid = state.selectedTid,
                                    )
                            val existing = state.videos.map(::videoIdentity).toSet()
                            val additions =
                                data.videos
                                    .filter { it.aid > 0 || it.bvid.isNotBlank() }
                                    .distinctBy(::videoIdentity)
                                    .filter { videoIdentity(it) !in existing }
                            check(!data.page.hasNext || additions.isNotEmpty()) { "Author video page did not advance" }
                            data.copy(videos = additions)
                        }
                    if (generation != videoGeneration || _uiState.value.mid != mid) return@launch
                    result
                        .onSuccess { data ->
                            videoPage = data.page
                            _uiState.update {
                                it.copy(
                                    videos = it.videos + data.videos,
                                    loading = false,
                                    hasMore = data.page.hasNext,
                                    error = false,
                                    totalVideoCount =
                                        if (state.selectedTid == 0 && state.selectedCollection == null) {
                                            data.totalCount
                                        } else {
                                            it.totalVideoCount
                                        },
                                    categories = if (data.categories.isNotEmpty()) data.categories else it.categories,
                                    categoriesError = if (data.categories.isNotEmpty()) false else it.categoriesError,
                                )
                            }
                        }.onFailure { error ->
                            logger.error(error) { "Failed to load author videos" }
                            _uiState.update { it.copy(loading = false, error = true) }
                        }
                }
        }

        /** 独立重试资料和公开统计；部分失败仍保成功字段，错误不显示成零。 */
        fun retryProfile() {
            val mid = _uiState.value.mid
            if (mid <= 0) return
            profileJob?.cancel()
            val generation = ++profileGeneration
            _uiState.update { it.copy(profileLoading = true, profileError = false) }
            profileJob =
                viewModelScope.launch {
                    supervisorScope {
                        val info =
                            async { timedRequest { userRepository.getUserInfo(mid).also { check(it.mid == mid) } } }
                        val stats =
                            async {
                                timedRequest {
                                    userRepository
                                        .getUserSpaceStats(
                                            mid,
                                        ).also { check(it.mid == mid) }
                                }
                            }
                        val profileResult = info.await()
                        val statsResult = stats.await()
                        if (generation != profileGeneration || _uiState.value.mid != mid) return@supervisorScope
                        profileResult.onSuccess { profile ->
                            _uiState.update {
                                it.copy(
                                    name = profile.name.ifBlank { it.name },
                                    face = profile.face.ifBlank { it.face },
                                    topPhoto = profile.topPhoto,
                                    sign = profile.sign,
                                    level = profile.level.takeIf { level -> level >= 0 },
                                    vipLabel = profile.vipLabel,
                                )
                            }
                        }
                        statsResult.onSuccess { data ->
                            _uiState.update {
                                it.copy(
                                    following = data.following.takeIf { n -> n >= 0 },
                                    follower =
                                        data.follower.takeIf { n ->
                                            n >=
                                                0
                                        },
                                )
                            }
                        }
                        _uiState.update {
                            it.copy(
                                profileLoading = false,
                                profileError =
                                    profileResult.isFailure ||
                                        statsResult.isFailure ||
                                        profileResult.getOrNull()?.bannerLoadFailed == true,
                            )
                        }
                    }
                }
            if (_uiState.value.categoriesError) loadCategories()
        }

        private fun loadCategories() {
            categoryJob?.cancel()
            val mid = _uiState.value.mid
            val generation = ++categoryGeneration
            categoryJob =
                viewModelScope.launch {
                    val result = timedRequest { userRepository.getSpaceCategories(mid) }
                    if (generation != categoryGeneration || _uiState.value.mid != mid) return@launch
                    result
                        .onSuccess { data ->
                            _uiState.update {
                                it.copy(
                                    categories = data.categories,
                                    totalVideoCount = data.totalCount,
                                    categoriesError = false,
                                )
                            }
                        }.onFailure {
                            _uiState.update { it.copy(categoriesError = true) }
                        }
                }
        }

        /** 首次打开真实合集目录或重试失败页，同作者返回已加载目录不重复请求。 */
        fun loadCollections() {
            if (!collectionsLoaded || _uiState.value.collectionsError) loadMoreCollections()
        }

        /** 加载合集目录下一页，失败保留已有目录与原页码。 */
        fun loadMoreCollections() {
            val state = _uiState.value
            if (state.mid <= 0 || state.collectionsLoading || !state.collectionsHasMore) return
            val generation = identityGeneration
            val page = collectionPage
            _uiState.update { it.copy(collectionsLoading = true, collectionsError = false) }
            collectionJob =
                viewModelScope.launch {
                    val result =
                        timedRequest {
                            val data = userRepository.getSpaceCollections(state.mid, page)
                            val oldKeys = state.collections.map { it.key }.toSet()
                            val additions =
                                data.items.filter { it.mid == state.mid }.distinctBy { it.key }.filter {
                                    it.key !in
                                        oldKeys
                                }
                            check(!data.hasMore || additions.isNotEmpty()) { "Author collection page did not advance" }
                            data.copy(items = additions)
                        }
                    if (generation != identityGeneration || _uiState.value.mid != state.mid) return@launch
                    result
                        .onSuccess { data ->
                            collectionPage = data.nextPage
                            collectionsLoaded = true
                            _uiState.update {
                                it.copy(
                                    collections = it.collections + data.items,
                                    collectionsLoading = false,
                                    collectionsError = false,
                                    collectionsHasMore = data.hasMore,
                                )
                            }
                        }.onFailure {
                            _uiState.update { it.copy(collectionsLoading = false, collectionsError = true) }
                        }
                }
        }

        private fun videoIdentity(video: SpaceVideo): String = if (video.aid > 0) "av${video.aid}" else video.bvid

        private suspend fun <T> timedRequest(block: suspend () -> T): Result<T> =
            try {
                Result.success(withTimeout(LOAD_TIMEOUT_MS) { block() })
            } catch (error: TimeoutCancellationException) {
                Result.failure(error)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
    }
