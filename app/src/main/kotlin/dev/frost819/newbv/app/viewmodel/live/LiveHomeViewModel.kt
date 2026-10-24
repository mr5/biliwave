package dev.frost819.newbv.app.viewmodel.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.data.AccountRepositoryImpl
import dev.frost819.newbv.app.ui.component.livecard.LiveRoomCardData
import dev.frost819.newbv.app.ui.component.livecard.formatOnlineCount
import dev.frost819.newbv.biliapi.http.entity.live.FollowLiveRoom
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaEntrance
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaParent
import dev.frost819.newbv.biliapi.http.entity.live.LiveRoomItem
import dev.frost819.newbv.biliapi.repositories.LiveRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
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

/**
 * 直播主页 ViewModel。
 *
 * 管理三个区域的状态：我的关注、推荐分区、推荐信息流。
 */
@HiltViewModel
class LiveHomeViewModel
    @Inject
    constructor(
        private val liveRepository: LiveRepository,
        private val accountRepository: AccountRepositoryImpl,
    ) : ViewModel() {
        companion object {
            private const val LOAD_TIMEOUT_MS = 10_000L
        }

        private var ownerUid = accountRepository.uiState.value.let { if (it.isLogin) it.uid else 0L }
        private val _uiState = MutableStateFlow(LiveHomeUiState(followLoginRequired = ownerUid <= 0L))
        val uiState: StateFlow<LiveHomeUiState> = _uiState.asStateFlow()

        private var feedJob: Deferred<Boolean>? = null
        private var followJob: Deferred<Boolean>? = null
        private var areaJob: Deferred<Boolean>? = null
        private var recommendedAreasJob: Deferred<Boolean>? = null
        private var feedGeneration = 0
        private var followGeneration = 0
        private var areaGeneration = 0
        private var recommendedAreasGeneration = 0
        private var refreshGeneration = 0
        private var areaPage = 1

        init {
            loadFollowLive()
            loadAreaList()
            loadRecommendedAreas()
            viewModelScope.launch {
                accountRepository.uiState
                    .map { if (it.isLogin) it.uid else 0L }
                    .distinctUntilChanged()
                    .collect { uid ->
                        if (uid != ownerUid) {
                            ownerUid = uid
                            loadFollowLive()
                        }
                    }
            }
        }

        /** 加载关注直播，新的请求隔离旧账号或旧加载的晚到响应。 */
        fun loadFollowLive() {
            startFollow()
        }

        private fun startFollow(): Deferred<Boolean> {
            val generation = ++followGeneration
            followJob?.cancel()
            if (ownerUid <= 0L) {
                _uiState.update {
                    it.copy(
                        followItems = emptyList(),
                        followLoading = false,
                        followError = false,
                        followLoginRequired = true,
                    )
                }
                return viewModelScope.async { true }
            }
            _uiState.update {
                it.copy(
                    followItems = emptyList(),
                    followLoading = true,
                    followError = false,
                    followLoginRequired = false,
                )
            }
            return requestSection(
                load = {
                    liveRepository
                        .getFollowLive()
                        .rooms
                        .filter { it.liveStatus == 1 }
                        .map { it.toCardData() }
                },
                isCurrent = { generation == followGeneration },
                onSuccess = { items -> _uiState.update { it.copy(followItems = items) } },
                onFailure = { _uiState.update { it.copy(followError = true) } },
                onComplete = { _uiState.update { it.copy(followLoading = false) } },
            ).also { followJob = it }
        }

        /** 加载分区列表；普通重试保留正在加载的请求。 */
        fun loadAreaList() {
            if (!_uiState.value.areaLoading) startAreas()
        }

        private fun startAreas(): Deferred<Boolean> {
            val generation = ++areaGeneration
            areaJob?.cancel()
            _uiState.update { it.copy(areaLoading = true, areaError = false) }
            return requestSection(
                load = { liveRepository.getLiveAreaList() },
                isCurrent = { generation == areaGeneration },
                onSuccess = { areas -> _uiState.update { it.copy(areaList = areas) } },
                onFailure = { _uiState.update { it.copy(areaError = true) } },
                onComplete = { _uiState.update { it.copy(areaLoading = false) } },
            ).also { areaJob = it }
        }

        /** 重试首页真实推荐入口；入口为空或失败不以全量分区目录代替。 */
        fun loadRecommendedAreas() {
            if (_uiState.value.recommendedAreasLoading) return
            refreshGeneration++
            startRecommendedAreas(reloadFeed = true)
        }

        private fun startRecommendedAreas(reloadFeed: Boolean): Deferred<Boolean> {
            val generation = ++recommendedAreasGeneration
            recommendedAreasJob?.cancel()
            _uiState.update { it.copy(recommendedAreasLoading = true, recommendedAreasError = false) }
            return requestSection(
                load = { liveRepository.getRecommendedLiveAreas() },
                isCurrent = { generation == recommendedAreasGeneration },
                onSuccess = ::publishRecommendedAreas,
                onFailure = { _uiState.update { it.copy(recommendedAreasError = true) } },
                onComplete = {
                    _uiState.update { it.copy(recommendedAreasLoading = false) }
                    if (reloadFeed && _uiState.value.selectedParentAreaId == 0) startFeed(reset = true)
                },
            ).also { recommendedAreasJob = it }
        }

        private fun publishRecommendedAreas(entries: List<LiveAreaEntrance>) {
            val current = _uiState.value
            val selected =
                if (current.selectedParentAreaId == 0) {
                    entries.firstOrNull { it.areaId == current.selectedAreaId } ?: entries.firstOrNull()
                } else {
                    null
                }
            val nextAreaId = if (current.selectedParentAreaId == 0) selected?.areaId ?: 0 else current.selectedAreaId
            val previousParent =
                current.recommendedAreas
                    .firstOrNull { it.areaId == current.selectedAreaId }
                    ?.parentAreaId
            val mappingChanged =
                current.selectedParentAreaId == 0 &&
                    (nextAreaId != current.selectedAreaId || selected?.parentAreaId != previousParent)
            if (mappingChanged) {
                feedGeneration++
                feedJob?.cancel()
                areaPage = 1
            }
            _uiState.update {
                it.copy(
                    recommendedAreas = entries,
                    selectedAreaId = nextAreaId,
                    recommendItems = if (mappingChanged) emptyList() else it.recommendItems,
                )
            }
        }

        /** 加载当前真实分类的第一页。 */
        fun loadRecommend() {
            refreshGeneration++
            startFeed(reset = true)
        }

        private fun startFeed(
            reset: Boolean,
            selectedArea: Pair<Int, Int>? = null,
        ): Deferred<Boolean>? {
            if (reset) {
                feedGeneration++
                feedJob?.cancel()
                areaPage = 1
                _uiState.update {
                    it.copy(
                        selectedParentAreaId = selectedArea?.first ?: it.selectedParentAreaId,
                        selectedAreaId = selectedArea?.second ?: it.selectedAreaId,
                        recommendItems = emptyList(),
                        recommendLoading = false,
                        recommendError = false,
                        recommendHasMore = true,
                    )
                }
            }
            val selection = _uiState.value
            if (selection.recommendLoading || !selection.recommendHasMore) return null
            val generation = feedGeneration
            val page = areaPage
            _uiState.update { it.copy(recommendLoading = true, recommendError = false) }
            return requestSection(
                load = { loadFeedPage(selection, page, reset) },
                isCurrent = { generation == feedGeneration },
                onSuccess = { (items, hasMore) ->
                    areaPage = page + 1
                    _uiState.update {
                        it.copy(
                            recommendItems = if (reset) items else it.recommendItems + items,
                            recommendHasMore = hasMore,
                        )
                    }
                },
                onFailure = { _uiState.update { it.copy(recommendError = true) } },
                onComplete = { _uiState.update { it.copy(recommendLoading = false) } },
            ).also { feedJob = it }
        }

        private suspend fun loadFeedPage(
            selection: LiveHomeUiState,
            page: Int,
            firstPage: Boolean,
        ): Pair<List<LiveRoomCardData>, Boolean> {
            val existing = if (firstPage) emptySet() else selection.recommendItems.map { it.roomId }.toSet()
            if (selection.selectedParentAreaId == 0 && selection.selectedAreaId == 0) {
                val additions = mutableListOf<LiveRoomCardData>()
                var attempts = 0
                val limit = if (firstPage) 1 else 3
                while (additions.isEmpty() && attempts++ < limit) {
                    additions +=
                        liveRepository
                            .getLiveRecommend()
                            .list
                            .map { it.toCardData() }
                            .filter { it.roomId !in existing }
                            .distinctBy { it.roomId }
                }
                return additions to additions.isNotEmpty()
            }
            val result =
                liveRepository.getAreaLiveList(
                    parentAreaId = requestParentId(selection),
                    areaId = selection.selectedAreaId,
                    page = page,
                )
            val additions =
                result.list
                    .map { it.toCardData() }
                    .filter { it.roomId !in existing }
                    .distinctBy { it.roomId }
            // 重复页不能假装服务端已到末页；失败也不能推进页码。
            return additions to result.hasMore
        }

        private fun <T> requestSection(
            load: suspend () -> T,
            isCurrent: () -> Boolean,
            onSuccess: (T) -> Unit,
            onFailure: () -> Unit,
            onComplete: () -> Unit,
        ): Deferred<Boolean> =
            viewModelScope.async {
                try {
                    val result = withTimeout(LOAD_TIMEOUT_MS) { load() }
                    currentCoroutineContext().ensureActive()
                    if (!isCurrent()) return@async false
                    onSuccess(result)
                    true
                } catch (_: TimeoutCancellationException) {
                    if (isCurrent()) onFailure()
                    false
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    if (isCurrent()) onFailure()
                    false
                } finally {
                    if (isCurrent()) onComplete()
                }
            }

        /**
         * 保留当前分区，等待本页关注、分区与第一页直播流的真实刷新结果。
         *
         * 登录时关注与公共分区、直播流全部成功（可为空）才返回 true；未登录时跳过关注，公共区可正常刷新。
         * @throws CancellationException 调用方取消或期间切换分类。
         */
        suspend fun refreshForUser(): Boolean {
            val requestGeneration = ++refreshGeneration
            feedGeneration++
            feedJob?.cancel()
            // 先隔离分页，等待分区映射时也不能让旧分页追加进新首屏。
            _uiState.update {
                it.copy(
                    recommendItems = emptyList(),
                    recommendLoading = true,
                    recommendError = false,
                    recommendHasMore = true,
                )
            }
            val follow = startFollow()
            val areas = startAreas()
            val recommendedAreas = startRecommendedAreas(reloadFeed = false)
            var feed: Deferred<Boolean>? = null
            return try {
                val areaSuccess = areas.await()
                val recommendedAreasSuccess = recommendedAreas.await()
                currentCoroutineContext().ensureActive()
                if (requestGeneration != refreshGeneration) throw CancellationException("Live selection changed")
                // 推荐入口自带真实父ID；失败时保留已知入口或无分类推荐兜底，聚合仍返回失败。
                val feedRequest = requireNotNull(startFeed(reset = true))
                feed = feedRequest
                val followSuccess = follow.await()
                val feedSuccess = feedRequest.await()
                if (requestGeneration != refreshGeneration) throw CancellationException("Live refresh superseded")
                areaSuccess && recommendedAreasSuccess && followSuccess && feedSuccess
            } catch (error: CancellationException) {
                follow.cancel()
                areas.cancel()
                recommendedAreas.cancel()
                feed?.cancel()
                if (feed == null && requestGeneration == refreshGeneration) {
                    _uiState.update { it.copy(recommendLoading = false) }
                }
                throw error
            }
        }

        /** 原子切换真实分类；推荐只接受首页入口，返回推荐一级时默认第一个服务端入口。 */
        fun selectArea(
            parentAreaId: Int,
            areaId: Int,
        ) {
            val state = _uiState.value
            val selectedAreaId =
                if (parentAreaId == 0) {
                    (state.recommendedAreas.firstOrNull { it.areaId == areaId } ?: state.recommendedAreas.firstOrNull())
                        ?.areaId ?: 0
                } else {
                    areaId
                }
            if (state.selectedParentAreaId == parentAreaId && state.selectedAreaId == selectedAreaId) return
            refreshGeneration++
            startFeed(reset = true, selectedArea = parentAreaId to selectedAreaId)
        }

        private fun requestParentId(state: LiveHomeUiState): Int =
            state.selectedParentAreaId.takeIf { it > 0 }
                ?: state.recommendedAreas.firstOrNull { it.areaId == state.selectedAreaId }?.parentAreaId
                ?: 0

        /** 加载当前分类下一页，保留服务端分页语义和推荐去重。 */
        fun loadMoreRecommend() {
            startFeed(reset = false)
        }
    }

private fun FollowLiveRoom.toCardData(): LiveRoomCardData {
    val coverUrl = coverFromUser.ifBlank { keyframe }
    return LiveRoomCardData(
        roomId = roomId,
        title = title,
        uname = uname.ifBlank { nickname },
        uid = uid,
        cover = coverUrl,
        face = face,
        areaV2Name = areaV2Name,
        areaV2ParentName = areaV2ParentName,
        onlineString = formatOnlineCount(online),
        watchedString = "",
    )
}

private fun LiveRoomItem.toCardData(): LiveRoomCardData {
    val coverUrl = cover.ifBlank { keyframe.ifBlank { userCover } }
    return LiveRoomCardData(
        roomId = roomId.toLong(),
        title = title,
        uname = uname,
        uid = uid,
        cover = coverUrl,
        face = face,
        areaV2Name = areaV2Name,
        areaV2ParentName = areaV2ParentName,
        onlineString = formatOnlineCount(online),
        watchedString = watchedShow?.textSmall ?: "",
    )
}

/** 关注、服务端分类与当前直播流；切类pending不混用旧分类房间。 */
data class LiveHomeUiState(
    val followItems: List<LiveRoomCardData> = emptyList(),
    val followLoading: Boolean = false,
    val followError: Boolean = false,
    val followLoginRequired: Boolean = false,
    val areaList: List<LiveAreaParent> = emptyList(),
    val recommendedAreas: List<LiveAreaEntrance> = emptyList(),
    val recommendedAreasLoading: Boolean = false,
    val recommendedAreasError: Boolean = false,
    val selectedParentAreaId: Int = 0,
    val selectedAreaId: Int = 0,
    val areaLoading: Boolean = false,
    val areaError: Boolean = false,
    val recommendItems: List<LiveRoomCardData> = emptyList(),
    val recommendLoading: Boolean = false,
    val recommendError: Boolean = false,
    val recommendHasMore: Boolean = true,
)
