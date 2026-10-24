package dev.frost819.newbv.app.ui.screen.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.livecard.LiveRoomCard
import dev.frost819.newbv.app.ui.component.livecard.LiveRoomCardData
import dev.frost819.newbv.app.ui.component.livecard.formatOnlineCount
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.navigation.LiveAreaRoute
import dev.frost819.newbv.app.ui.navigation.LivePlayerRoute
import dev.frost819.newbv.biliapi.http.entity.live.LiveRoomItem
import dev.frost819.newbv.biliapi.repositories.LiveRepository
import dev.frost819.newbv.core.log.Loggers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

@HiltViewModel
class LiveAreaListViewModel
    @Inject
    constructor(
        private val liveRepository: LiveRepository,
        savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        companion object {
            private const val LOAD_TIMEOUT_MS = 10_000L
        }

        // VM 只依赖原始筛选 ID；完整路由的 Android Bundle 解码保留在导航入口。
        private val parentAreaId = checkNotNull(savedStateHandle.get<Int>("parentAreaId"))
        private val areaId = savedStateHandle.get<Int>("areaId") ?: 0

        private val logger = Loggers.get("LiveAreaListScreen")

        private val _uiState = MutableStateFlow(LiveAreaListUiState())
        val uiState: StateFlow<LiveAreaListUiState> = _uiState.asStateFlow()

        private var currentPage = 1
        private var loadJob: Job? = null
        private var generation = 0

        init {
            loadFirstPage()
        }

        /** 刷新当前分区；旧请求即使晚返回也不会混入新的第一页。 */
        fun loadFirstPage() {
            loadJob?.cancel()
            generation++
            currentPage = 1
            _uiState.update {
                it.copy(items = emptyList(), hasMore = true, isLoading = false, isError = false)
            }
            loadMore()
        }

        /** 按服务端分页并去重，失败保留页码供同一页重试。 */
        fun loadMore() {
            if (_uiState.value.isLoading || !_uiState.value.hasMore) return
            val requestGeneration = generation
            val requestPage = currentPage
            _uiState.update { it.copy(isLoading = true, isError = false) }

            loadJob =
                viewModelScope.launch {
                    runCatching {
                        withTimeout(LOAD_TIMEOUT_MS) {
                            val result =
                                liveRepository.getAreaLiveList(
                                    parentAreaId = parentAreaId,
                                    areaId = areaId,
                                    page = requestPage,
                                )
                            val newItems = result.list.map { it.toCardData() }
                            newItems to result.hasMore
                        }
                    }.onSuccess { (newItems, hasMore) ->
                        if (requestGeneration != generation) return@launch
                        currentPage = requestPage + 1
                        _uiState.update {
                            it.copy(
                                items = (it.items + newItems).distinctBy { item -> item.roomId },
                                hasMore = hasMore,
                                isLoading = false,
                                isError = false,
                            )
                        }
                    }.onFailure { error ->
                        if (error is CancellationException && error !is TimeoutCancellationException) {
                            throw error
                        }
                        if (requestGeneration == generation) {
                            logger.warn(error) { "Failed to load area live list" }
                            _uiState.update { it.copy(isLoading = false, isError = true) }
                        }
                    }
                }
        }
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

data class LiveAreaListUiState(
    val items: List<LiveRoomCardData> = emptyList(),
    val isLoading: Boolean = false,
    val isError: Boolean = false,
    val hasMore: Boolean = true,
)

fun NavGraphBuilder.liveAreaScreen(navController: NavController) {
    composable<LiveAreaRoute> { backStackEntry ->
        val route = backStackEntry.toRoute<LiveAreaRoute>()
        val viewModel: LiveAreaListViewModel = hiltViewModel()
        LiveAreaListScreen(
            title = route.title,
            viewModel = viewModel,
            navController = navController,
        )
    }
}

@Composable
private fun LiveAreaListScreen(
    title: String,
    viewModel: LiveAreaListViewModel,
    navController: NavController,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    val focusSaver = rememberFocusSaver()

    focusSaver.RestoreFocus()

    LaunchedEffect(gridState) {
        snapshotFlow {
            val layout = gridState.layoutInfo
            val index = layout.visibleItemsInfo.lastOrNull()?.index
            val canLoad = state.hasMore && !state.isLoading && !state.isError
            if (index != null && index >= layout.totalItemsCount - 5 && canLoad) {
                index to state.items.size
            } else {
                null
            }
        }.distinctUntilChanged().collect { request ->
            if (request != null) viewModel.loadMore()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            modifier = Modifier.padding(40.dp, 20.dp),
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )

        TvLazyVerticalGrid(
            modifier =
                Modifier.weight(1f).onPreviewKeyEvent {
                    if (it.key == Key.Menu && it.type == KeyEventType.KeyUp) {
                        viewModel.loadFirstPage()
                        true
                    } else {
                        false
                    }
                },
            state = gridState,
            columns = GridCells.Fixed(4),
            contentPadding = PaddingValues(horizontal = 40.dp, vertical = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(
                items = state.items,
                key = { _, item -> item.roomId },
            ) { _, item ->
                LiveRoomCard(
                    modifier = Modifier.focusSaverItem(focusSaver, "live_area_list_${item.roomId}"),
                    data = item,
                    onClick = {
                        navController.navigate(
                            LivePlayerRoute(
                                roomId = item.roomId,
                                title = item.title,
                                cover = item.cover,
                            ),
                        )
                    },
                )
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                ListFooterTip(
                    isLoading = state.isLoading,
                    isError = state.isError,
                    hasMore = state.hasMore,
                    itemsIsEmpty = state.items.isEmpty(),
                )
            }
        }
    }
}
