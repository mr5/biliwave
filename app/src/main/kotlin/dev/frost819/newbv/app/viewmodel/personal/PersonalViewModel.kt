package dev.frost819.newbv.app.viewmodel.personal

import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata
import dev.frost819.newbv.biliapi.entity.FavoriteItem
import dev.frost819.newbv.biliapi.entity.season.FollowingSeason
import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonStatus
import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonType
import dev.frost819.newbv.biliapi.entity.user.HistoryItem
import dev.frost819.newbv.biliapi.entity.user.ToViewItem
import dev.frost819.newbv.biliapi.repositories.FavoriteRepository
import dev.frost819.newbv.biliapi.repositories.HistoryRepository
import dev.frost819.newbv.biliapi.repositories.SeasonRepository
import dev.frost819.newbv.biliapi.repositories.ToViewRepository
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.PersonalTopNavItem
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import dev.frost819.newbv.biliapi.entity.ApiType as BiliApiType
import dev.frost819.newbv.data.datastore.ApiType as DataApiType

/** 网络请求超时时间（毫秒）。 */
private const val LOAD_TIMEOUT_MS = 10_000L

/** PersonalViewModel 的 UI 效果（一次性事件）。 */
sealed interface PersonalUiEffect {
    data class ShowToast(
        val message: String,
    ) : PersonalUiEffect
}

/**
 * 个人页 UI 状态。
 *
 * 管理稍后再看、历史、收藏、追番四个 Tab 的数据。
 *
 * @property toViewLoading 稍后再看加载中。
 * @property toViewError 稍后再看加载失败。
 * @property historyItems 历史列表。
 * @property historyLoading 历史加载中。
 * @property historyError 历史加载失败。
 * @property historyHasMore 历史是否还有更多。
 * @property favoriteFolders 收藏夹列表。
 * @property favoriteItems 当前收藏夹视频列表。
 * @property favoriteLoading 收藏加载中。
 * @property favoriteError 收藏加载失败。
 * @property favoriteHasMore 收藏夹是否还有更多。
 * @property currentFolderId 当前选中的收藏夹 ID。
 * @property followingSeasons 追番列表。
 * @property followingLoading 追番加载中。
 * @property followingError 追番加载失败。
 * @property followingHasMore 追番是否还有更多。
 * @property followingType 追番类型筛选。
 * @property followingSection 当前独立追番/追剧栏目，用于防止切页首帧显示旧内容。
 * @property followingLoaded 当前筛选是否已成功加载，加载/错误不冒充空列表。
 * @property followingStatus 追番状态筛选。
 * @property ownerUid 列表所属账号，未登录时为 0。
 */
data class PersonalUiState(
    val toViewLoading: Boolean = false,
    val toViewError: Boolean = false,
    val historyItems: List<HistoryItem> = emptyList(),
    val historyLoading: Boolean = false,
    val historyError: Boolean = false,
    val historyHasMore: Boolean = true,
    val favoriteFolders: List<FavoriteFolderMetadata> = emptyList(),
    val favoriteItems: List<FavoriteItem> = emptyList(),
    val favoriteLoading: Boolean = false,
    val favoriteError: Boolean = false,
    val favoriteHasMore: Boolean = true,
    val currentFolderId: Long = -1L,
    val followingSeasons: List<FollowingSeason> = emptyList(),
    val followingLoading: Boolean = false,
    val followingError: Boolean = false,
    val followingHasMore: Boolean = true,
    val followingType: FollowingSeasonType = FollowingSeasonType.Bangumi,
    val followingSection: FollowingSeasonType = FollowingSeasonType.Bangumi,
    val followingLoaded: Boolean = false,
    val followingStatus: FollowingSeasonStatus = FollowingSeasonStatus.All,
    val ownerUid: Long = 0L,
)

/**
 * 个人页 ViewModel。
 *
 * 管理稍后再看、历史、收藏、追番四个 Tab 的数据加载、分页、刷新。
 * 使用 [StateFlow] 暴露状态，UI 通过 [uiState] 观察。
 *
 * @property toViewRepository 稍后再看仓库。
 * @property historyRepository 历史仓库。
 * @property favoriteRepository 收藏仓库。
 * @property seasonRepository 追番仓库。
 */
@HiltViewModel
class PersonalViewModel
    @Inject
    constructor(
        private val toViewRepository: ToViewRepository,
        private val historyRepository: HistoryRepository,
        private val favoriteRepository: FavoriteRepository,
        private val seasonRepository: SeasonRepository,
    ) : ViewModel() {
        private val logger = Loggers.get("PersonalViewModel")

        private val _effect = MutableSharedFlow<PersonalUiEffect>()
        val effect = _effect.asSharedFlow()

        private fun prefApiType(): BiliApiType =
            when (Prefs.apiType) {
                DataApiType.Web -> BiliApiType.Web
                DataApiType.App -> BiliApiType.App
            }

        private val _uiState = MutableStateFlow(PersonalUiState())
        val uiState: StateFlow<PersonalUiState> = _uiState.asStateFlow()

        val toViewItems = mutableStateListOf<ToViewItem>()

        private var toViewLoadJob: Deferred<Boolean>? = null
        private var toViewGeneration = 0L
        private var historyLoadJob: Deferred<Boolean>? = null
        private var historyGeneration = 0L
        private var historyCursor: Long = 0L
        private var favoritePageNumber: Int = 1
        private var favoriteLoadJob: Deferred<Boolean>? = null
        private var favoriteGeneration: Long = 0L
        private var followingPageNumber: Int = 1
        private var followingLoadJob: Deferred<Boolean>? = null
        private var followingGeneration: Long = 0L

        init {
            onAccountChanged(if (Prefs.isLogin) Prefs.uid else 0L)
        }

        fun onAccountChanged(ownerUid: Long) {
            if (ownerUid == _uiState.value.ownerUid) return
            toViewGeneration++
            historyGeneration++
            favoriteGeneration++
            followingGeneration++
            // 所有分页和删除操作都属于旧账号。
            viewModelScope.coroutineContext.cancelChildren()
            historyCursor = 0L
            favoritePageNumber = 1
            followingPageNumber = 1
            toViewItems.clear()
            _uiState.value = PersonalUiState(ownerUid = ownerUid)
            if (ownerUid > 0L) {
                loadToView()
                loadHistory()
                loadFavoriteFolders()
                loadFollowingSeasons()
            }
        }

        // region ToView

        /**
         * 加载稍后再看列表。
         *
         * 稍后再看接口不支持分页，一次性加载全部。
         */
        fun loadToView() {
            if (_uiState.value.toViewLoading) return
            val generation = toViewGeneration
            _uiState.update { it.copy(toViewLoading = true, toViewError = false) }
            toViewLoadJob =
                viewModelScope.async {
                    try {
                        val data =
                            withTimeout(LOAD_TIMEOUT_MS) {
                                toViewRepository.getToView(cursor = 0, preferApiType = prefApiType())
                            }
                        currentCoroutineContext().ensureActive()
                        if (generation != toViewGeneration) return@async false
                        toViewItems.clear()
                        toViewItems.addAll(data.data)
                        true
                    } catch (error: TimeoutCancellationException) {
                        reportToViewFailure(error, generation)
                        false
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        reportToViewFailure(error, generation)
                        false
                    } finally {
                        if (generation == toViewGeneration) _uiState.update { it.copy(toViewLoading = false) }
                    }
                }
        }

        private fun reportToViewFailure(
            error: Exception,
            generation: Long,
        ) {
            if (generation != toViewGeneration) return
            logger.error(error) { "Failed to load toview" }
            _uiState.update { it.copy(toViewError = true) }
        }

        /**
         * 删除稍后再看项（原地移除，保持焦点不丢失）。
         *
         * @param aid 视频 AV 号。
         */
        fun delToView(
            aid: Long,
            viewed: Boolean = false,
        ) {
            viewModelScope.launch {
                runCatching {
                    toViewRepository.delToView(
                        aid = aid,
                        viewed = viewed,
                        preferApiType = prefApiType(),
                    )
                    currentCoroutineContext().ensureActive()
                    toViewItems.removeAll { it.oid == aid }
                    _effect.emit(PersonalUiEffect.ShowToast("已移除稍后再看"))
                }.onFailure { error ->
                    if (error is CancellationException && error !is TimeoutCancellationException) {
                        throw error
                    }
                    currentCoroutineContext().ensureActive()
                    logger.error(error) { "Failed to delete toview $aid" }
                    _effect.emit(PersonalUiEffect.ShowToast("移除失败: ${error.message ?: "未知错误"}"))
                }
            }
        }

        /**
         * 刷新稍后再看列表。
         */
        fun refreshToView() {
            toViewGeneration++
            toViewLoadJob?.cancel()
            toViewItems.clear()
            _uiState.update { it.copy(toViewLoading = false, toViewError = false) }
            loadToView()
        }

        // endregion

        // region History

        /**
         * 加载更多历史记录。
         *
         * 使用 cursor 分页，首次加载 cursor=0。
         * 超过 [LOAD_TIMEOUT_MS] 未返回时标记为加载失败。
         */
        fun loadHistory() {
            val current = _uiState.value
            if (current.historyLoading || !current.historyHasMore) return
            val generation = historyGeneration
            val cursor = historyCursor
            _uiState.update { it.copy(historyLoading = true, historyError = false) }
            historyLoadJob =
                viewModelScope.async {
                    try {
                        val data =
                            withTimeout(LOAD_TIMEOUT_MS) {
                                historyRepository.getHistories(cursor = cursor, preferApiType = prefApiType())
                            }
                        currentCoroutineContext().ensureActive()
                        if (generation != historyGeneration) return@async false
                        historyCursor = data.cursor
                        _uiState.update {
                            it.copy(historyItems = it.historyItems + data.data, historyHasMore = data.cursor != 0L)
                        }
                        true
                    } catch (error: TimeoutCancellationException) {
                        reportHistoryFailure(error, generation)
                        false
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        reportHistoryFailure(error, generation)
                        false
                    } finally {
                        if (generation == historyGeneration) _uiState.update { it.copy(historyLoading = false) }
                    }
                }
        }

        private fun reportHistoryFailure(
            error: Exception,
            generation: Long,
        ) {
            if (generation != historyGeneration) return
            logger.error(error) { "Failed to load history" }
            _uiState.update { it.copy(historyError = true) }
        }

        /**
         * 刷新历史记录。
         */
        fun refreshHistory() {
            historyGeneration++
            historyLoadJob?.cancel()
            historyCursor = 0L
            _uiState.update {
                it.copy(historyItems = emptyList(), historyLoading = false, historyHasMore = true, historyError = false)
            }
            loadHistory()
        }

        // endregion

        // region Favorite

        /**
         * 加载收藏夹列表。
         *
         * 加载完成后自动加载第一个收藏夹的视频列表。
         */
        fun loadFavoriteFolders() {
            if (_uiState.value.favoriteLoading) return
            val generation = ++favoriteGeneration
            _uiState.update { it.copy(favoriteLoading = true, favoriteError = false) }
            favoriteLoadJob =
                viewModelScope.async {
                    try {
                        withTimeout(LOAD_TIMEOUT_MS) {
                            val folders =
                                favoriteRepository.getAllFavoriteFolderMetadataList(
                                    mid = _uiState.value.ownerUid,
                                    preferApiType = prefApiType(),
                                )
                            currentCoroutineContext().ensureActive()
                            if (generation != favoriteGeneration) return@withTimeout false
                            favoritePageNumber = 1
                            val firstFolder = folders.firstOrNull()
                            _uiState.update {
                                it.copy(
                                    favoriteFolders = folders,
                                    favoriteItems = emptyList(),
                                    favoriteHasMore = firstFolder != null,
                                    currentFolderId = firstFolder?.id ?: -1L,
                                )
                            }
                            // 同一协程直接加载首夹，避免 Main.immediate 下嵌套 launch 被 loading 自锁。
                            if (firstFolder != null) loadFavoritePage(firstFolder.id, 1, generation) else true
                        }
                    } catch (error: TimeoutCancellationException) {
                        reportFavoriteFailure(error, generation)
                        false
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        reportFavoriteFailure(error, generation)
                        false
                    } finally {
                        finishFavoriteLoad(generation)
                    }
                }
        }

        /**
         * 加载收藏夹视频列表；切换收藏夹时取消旧请求，旧响应不能覆盖新收藏夹。
         *
         * @param folderId 收藏夹 ID。
         * @param forceRefresh 是否强制刷新（切换收藏夹时为 true）。
         */
        fun loadFavoriteItems(
            folderId: Long,
            forceRefresh: Boolean = false,
        ) {
            val current = _uiState.value
            val reset = forceRefresh || folderId != current.currentFolderId
            if (!reset && (current.favoriteLoading || !current.favoriteHasMore)) return
            if (reset) {
                favoriteGeneration++
                favoriteLoadJob?.cancel()
                favoritePageNumber = 1
            }
            val generation = favoriteGeneration
            val page = favoritePageNumber
            _uiState.update {
                it.copy(
                    favoriteItems = if (reset) emptyList() else it.favoriteItems,
                    favoriteHasMore = reset || it.favoriteHasMore,
                    favoriteLoading = true,
                    favoriteError = false,
                    currentFolderId = folderId,
                )
            }
            favoriteLoadJob =
                viewModelScope.async {
                    try {
                        withTimeout(LOAD_TIMEOUT_MS) {
                            loadFavoritePage(folderId, page, generation)
                        }
                    } catch (error: TimeoutCancellationException) {
                        reportFavoriteFailure(error, generation)
                        false
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        reportFavoriteFailure(error, generation)
                        false
                    } finally {
                        finishFavoriteLoad(generation)
                    }
                }
        }

        private suspend fun loadFavoritePage(
            folderId: Long,
            page: Int,
            generation: Long,
        ): Boolean {
            val data =
                favoriteRepository.getFavoriteFolderData(
                    mediaId = folderId,
                    pageNumber = page,
                    preferApiType = prefApiType(),
                )
            currentCoroutineContext().ensureActive()
            if (generation != favoriteGeneration || _uiState.value.currentFolderId != folderId) return false
            val videoItems =
                data.medias.filter {
                    it.type == dev.frost819.newbv.biliapi.entity.FavoriteItemType.Video
                }
            _uiState.update {
                it.copy(
                    favoriteItems = it.favoriteItems + videoItems,
                    favoriteHasMore = data.hasMore,
                )
            }
            favoritePageNumber = page + 1
            return true
        }

        private fun reportFavoriteFailure(
            error: Exception,
            generation: Long,
        ) {
            if (generation != favoriteGeneration) return
            logger.error(error) { "Failed to load favorites" }
            _uiState.update { it.copy(favoriteError = true) }
        }

        private fun finishFavoriteLoad(generation: Long) {
            if (generation == favoriteGeneration) {
                _uiState.update { it.copy(favoriteLoading = false) }
            }
        }

        /** 刷新收藏夹列表，并取消此前收藏夹的在途请求。 */
        fun refreshFavorite() {
            favoriteGeneration++
            favoriteLoadJob?.cancel()
            favoritePageNumber = 1
            _uiState.update {
                it.copy(
                    favoriteFolders = emptyList(),
                    favoriteItems = emptyList(),
                    favoriteLoading = false,
                    favoriteHasMore = true,
                    favoriteError = false,
                    currentFolderId = -1L,
                )
            }
            loadFavoriteFolders()
        }

        // endregion

        // region FollowingSeason

        /**
         * 加载更多追番列表。
         *
         * 使用页码分页，每页 30 条。
         */
        fun loadFollowingSeasons() {
            val current = _uiState.value
            if (current.followingLoading || !current.followingHasMore) return
            val generation = followingGeneration
            val page = followingPageNumber
            _uiState.update { it.copy(followingLoading = true, followingError = false) }
            followingLoadJob =
                viewModelScope.async {
                    try {
                        val data =
                            withTimeout(LOAD_TIMEOUT_MS) {
                                seasonRepository.getFollowingSeasons(
                                    type = current.followingType,
                                    status = current.followingStatus,
                                    pageNumber = page,
                                    preferApiType = prefApiType(),
                                )
                            }
                        currentCoroutineContext().ensureActive()
                        if (generation != followingGeneration) return@async false
                        _uiState.update {
                            val seasons = (it.followingSeasons + data.list).distinctBy { item -> item.seasonId }
                            check(page == 1 || data.list.isEmpty() || seasons.size > it.followingSeasons.size) {
                                "追番/追剧分页未返回新内容"
                            }
                            it.copy(
                                followingSeasons = seasons,
                                followingHasMore = data.list.isNotEmpty() && seasons.size < data.total,
                                followingLoaded = true,
                            )
                        }
                        followingPageNumber = page + 1
                        true
                    } catch (error: TimeoutCancellationException) {
                        reportFollowingFailure(error, generation)
                        false
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        reportFollowingFailure(error, generation)
                        false
                    } finally {
                        if (generation == followingGeneration) {
                            _uiState.update { it.copy(followingLoading = false) }
                        }
                    }
                }
        }

        private fun reportFollowingFailure(
            error: Exception,
            generation: Long,
        ) {
            if (generation != followingGeneration) return
            logger.error(error) { "Failed to load following seasons" }
            _uiState.update { it.copy(followingError = true) }
        }

        /**
         * 从独立追番/追剧栏目进入实际类型；跨栏目时清除旧结果及在途请求。
         *
         * [force] 用于重新进入栏目，仍保留当前观看状态筛选；同页返回保留用户已应用的类型筛选。
         */
        fun selectFollowingSection(
            type: FollowingSeasonType,
            force: Boolean = false,
        ) {
            val current = _uiState.value
            if (!force &&
                current.followingSection == type &&
                (current.followingLoaded || current.followingLoading)
            ) {
                return
            }
            restartFollowing(type, current.followingStatus, section = type)
        }

        /** 设置实际类型与观看状态筛选；两个独立栏目均保留全部筛选能力。 */
        fun setFollowingFilter(
            type: FollowingSeasonType,
            status: FollowingSeasonStatus,
        ) {
            restartFollowing(type, status, _uiState.value.followingSection)
        }

        /** 刷新当前栏目，保留已应用的类型与观看状态。 */
        fun refreshFollowingSeasons() {
            val current = _uiState.value
            restartFollowing(current.followingType, current.followingStatus, current.followingSection)
        }

        private fun restartFollowing(
            type: FollowingSeasonType,
            status: FollowingSeasonStatus,
            section: FollowingSeasonType,
        ) {
            // 独立栏目共用分页仓库，但旧响应不能写回新类型或新筛选结果。
            followingGeneration++
            followingLoadJob?.cancel()
            followingPageNumber = 1
            _uiState.update {
                it.copy(
                    followingSection = section,
                    followingType = type,
                    followingStatus = status,
                    followingSeasons = emptyList(),
                    followingLoading = false,
                    followingLoaded = false,
                    followingHasMore = true,
                    followingError = false,
                )
            }
            loadFollowingSeasons()
        }

        private fun refreshFollowingSection(type: FollowingSeasonType) {
            if (_uiState.value.followingSection == type) {
                refreshFollowingSeasons()
            } else {
                selectFollowingSection(type, force = true)
            }
        }

        // endregion

        /**
         * 等待当前实际栏目的本次真实刷新；空列表可成功，错误返回 false，取消继续抛出。
         *
         * 收藏保留当前夹；追番/追剧保留当前类型、观看状态及栏目。课程必须由独立课程 VM 刷新。
         * @param tab 当前实际个人栏目。
         */
        suspend fun refreshForUser(tab: PersonalTopNavItem): Boolean {
            if (!Prefs.isLogin) return false
            val request =
                when (tab) {
                    PersonalTopNavItem.ToView -> {
                        refreshToView()
                        toViewLoadJob
                    }
                    PersonalTopNavItem.History -> {
                        refreshHistory()
                        historyLoadJob
                    }
                    PersonalTopNavItem.Favorite -> {
                        val folder = _uiState.value.currentFolderId
                        if (folder > 0L) loadFavoriteItems(folder, forceRefresh = true) else refreshFavorite()
                        favoriteLoadJob
                    }
                    PersonalTopNavItem.FollowingSeason -> {
                        refreshFollowingSection(FollowingSeasonType.Bangumi)
                        followingLoadJob
                    }
                    PersonalTopNavItem.FollowingCinema -> {
                        refreshFollowingSection(FollowingSeasonType.Cinema)
                        followingLoadJob
                    }
                    PersonalTopNavItem.Courses -> null
                } ?: return false
            return try {
                request.await()
            } catch (error: CancellationException) {
                request.cancel()
                throw error
            }
        }

        /**
         * 刷新指定 Tab 的数据。
         *
         * @param tab 目标 Tab。
         */
        fun refresh(tab: dev.frost819.newbv.data.datastore.PersonalTopNavItem) {
            when (tab) {
                dev.frost819.newbv.data.datastore.PersonalTopNavItem.ToView -> refreshToView()
                dev.frost819.newbv.data.datastore.PersonalTopNavItem.History -> refreshHistory()
                dev.frost819.newbv.data.datastore.PersonalTopNavItem.Favorite -> refreshFavorite()
                dev.frost819.newbv.data.datastore.PersonalTopNavItem.FollowingSeason ->
                    refreshFollowingSection(FollowingSeasonType.Bangumi)
                dev.frost819.newbv.data.datastore.PersonalTopNavItem.FollowingCinema ->
                    refreshFollowingSection(FollowingSeasonType.Cinema)
                // 课程由独立 MyCoursesViewModel 管理，避免与 UGC/PGC 列表共用状态。
                dev.frost819.newbv.data.datastore.PersonalTopNavItem.Courses -> Unit
            }
        }
    }
