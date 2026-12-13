package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.LocalTabRefreshRegistry
import dev.frost819.newbv.app.ui.component.RegisterRootBackToTop
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.design.BiliChoiceChip
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCard
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.util.formatHourMinSec
import dev.frost819.newbv.app.viewmodel.common.CollectWatchLaterEffects
import dev.frost819.newbv.app.viewmodel.common.WatchLaterViewModel
import dev.frost819.newbv.app.viewmodel.personal.PersonalViewModel
import dev.frost819.newbv.biliapi.http.util.toSmartDate
import dev.frost819.newbv.data.datastore.LeftNaviItem
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * 收藏页面。
 *
 * 顶部收藏夹 Tab 栏 + 下方 3 列视频网格，适配个人页账户侧栏。
 * 切换收藏夹时自动加载该夹视频列表，无限滚动加载更多。
 *
 * @param viewModel 个人页 ViewModel。
 * @param navController 导航控制器。
 * @param focusSaver 焦点恢复器（由 MainScreen 共享传入）。
 */
@Composable
fun FavoriteScreen(
    modifier: Modifier = Modifier,
    viewModel: PersonalViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val refreshRegistry = LocalTabRefreshRegistry.current
    val gridState = rememberLazyGridState()
    RegisterRootBackToTop(
        owner = LeftNaviItem.Personal,
        contentKey = state.currentFolderId,
        canScrollBack = { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 },
    ) { gridState.scrollToItem(0) }
    val watchLaterViewModel: WatchLaterViewModel = hiltViewModel()

    CollectWatchLaterEffects(watchLaterViewModel)
    val videos = remember(state.favoriteItems) { state.favoriteItems.distinctBy { it.id } }
    val keys = remember(videos, state.currentFolderId) { videos.map { "favorite_${state.currentFolderId}_${it.id}" } }
    RestorePersonalGrid(gridState, focusSaver, keys, state.ownerUid to state.currentFolderId)

    if (state.favoriteFolders.isEmpty() && !state.favoriteLoading && !state.favoriteError) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            androidx.tv.material3.Text(
                text = "没有收藏夹",
                color = androidx.tv.material3.MaterialTheme.colorScheme.onSurface,
            )
        }
        return
    }

    LaunchedEffect(gridState, videos.size) {
        snapshotFlow {
            gridState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index
        }.distinctUntilChanged()
            .filter { index ->
                index != null && index >= videos.size - 20
            }.collect {
                if (state.currentFolderId != -1L) {
                    viewModel.loadFavoriteItems(state.currentFolderId)
                }
            }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (state.favoriteFolders.isNotEmpty()) {
            androidx.compose.foundation.lazy.LazyRow(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 30.dp, top = 8.dp, end = 40.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.favoriteFolders.size) { index ->
                    val folder = state.favoriteFolders[index]
                    BiliChoiceChip(
                        selected = state.currentFolderId == folder.id,
                        onClick = {
                            refreshRegistry?.cancel()
                            viewModel.loadFavoriteItems(folder.id, forceRefresh = true)
                        },
                    ) {
                        androidx.tv.material3.Text(
                            text = "${folder.title} (${folder.mediaCount})",
                            style = androidx.tv.material3.MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }

        TvLazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(start = 30.dp, top = 16.dp, end = 40.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(33.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            itemsIndexed(
                items = videos,
                key = { index, _ -> keys[index] },
            ) { index, item ->
                val cardData =
                    remember(item) {
                        VideoCardData(
                            avid = item.id,
                            title = item.title,
                            cover = item.cover,
                            playString = "",
                            danmakuString = "",
                            timeString = (item.duration * 1000L).formatHourMinSec(),
                            upName = item.upper.name,
                            upMid = item.upper.mid,
                            upAvatar = item.upper.face,
                            pubTime = item.pubtime.toSmartDate(),
                        )
                    }
                SmallVideoCard(
                    modifier = Modifier.focusSaverItem(focusSaver, keys[index]),
                    data = cardData,
                    onClick = {
                        navController.navigateFromVideoCard(cardData)
                    },
                    onGoToDetailPage = {
                        navController.navigateFromVideoCard(cardData, forceDetail = true)
                    },
                    onGoToUpPage = {
                        navController.navigate(UserSpaceRoute(mid = item.upper.mid, name = item.upper.name))
                    },
                    onAddWatchLater = { watchLaterViewModel.addToView(aid = item.id) },
                )
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                ListFooterTip(
                    isLoading = state.favoriteLoading,
                    isError = state.favoriteError,
                    hasMore = state.favoriteHasMore,
                    itemsIsEmpty = state.favoriteItems.isEmpty(),
                )
            }
        }
    }
}
