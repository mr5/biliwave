package dev.frost819.newbv.app.ui.screen.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.LoginRequiredPrompt
import dev.frost819.newbv.app.ui.component.RegisterRootBackToTop
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.design.BiliButton
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.openLogin
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCard
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.util.formatHourMinSec
import dev.frost819.newbv.app.util.toWanString
import dev.frost819.newbv.app.viewmodel.common.CollectWatchLaterEffects
import dev.frost819.newbv.app.viewmodel.common.WatchLaterViewModel
import dev.frost819.newbv.app.viewmodel.home.HomeUiState
import dev.frost819.newbv.app.viewmodel.home.HomeViewModel
import dev.frost819.newbv.biliapi.entity.user.DynamicUpdatedAuthor
import dev.frost819.newbv.data.datastore.LeftNaviItem
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * 动态视频列表页。
 *
 * 需要登录，未登录时显示"请先登录"提示。
 * 4 列网格 + 无限滚动。
 */
@Composable
fun DynamicsScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    if (!state.isLogin) {
        LoginRequiredPrompt(
            focusSaver = focusSaver,
            focusKey = "dynamics_login",
            onLogin = navController::openLogin,
            modifier = modifier,
        )
        return
    }

    val watchLaterViewModel: WatchLaterViewModel = hiltViewModel()
    CollectWatchLaterEffects(watchLaterViewModel)
    DynamicsContent(
        state = state,
        focusSaver = focusSaver,
        modifier = modifier,
        onLoadMore = viewModel::loadDynamic,
        onRetryAuthors = viewModel::retryDynamicAuthors,
        onAuthorClick = { navController.navigate(UserSpaceRoute(it.mid, it.name, it.face)) },
        onVideoClick = { navController.navigateFromVideoCard(it) },
        onVideoDetail = { navController.navigateFromVideoCard(it, forceDetail = true) },
        onVideoAuthor = { mid, name -> navController.navigate(UserSpaceRoute(mid = mid, name = name)) },
        onWatchLater = { watchLaterViewModel.addToView(aid = it) },
    )
}

/** 动态页纯 UI；作者错误独立重试，视频卡片保留原有操作。 */
@Composable
internal fun DynamicsContent(
    state: HomeUiState,
    focusSaver: FocusSaver,
    onLoadMore: () -> Unit,
    onRetryAuthors: () -> Unit,
    onAuthorClick: (DynamicUpdatedAuthor) -> Unit,
    onVideoClick: (VideoCardData) -> Unit,
    onVideoDetail: (VideoCardData) -> Unit,
    onVideoAuthor: (Long, String) -> Unit,
    onWatchLater: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    RegisterRootBackToTop(
        owner = LeftNaviItem.Home,
        contentKey = "dynamics",
        canScrollBack = { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 },
    ) { gridState.scrollToItem(0) }
    val latestState by rememberUpdatedState(state)
    val latestLoadMore by rememberUpdatedState(onLoadMore)
    val authors = state.dynamicUpdatedAuthors.filter { it.hasUpdate && it.mid > 0 && it.name.isNotBlank() }
    val hasHeader = authors.isNotEmpty() || state.dynamicAuthorsError
    val restoreKey = remember(focusSaver) { focusSaver.savedKeyValue() }
    LaunchedEffect(restoreKey) {
        if (restoreKey.startsWith("DynamicAuthor_")) gridState.scrollToItem(0)
    }

    LaunchedEffect(gridState) {
        snapshotFlow {
            val current = latestState
            val headerCount =
                if (current.dynamicUpdatedAuthors.any { it.hasUpdate && it.mid > 0 && it.name.isNotBlank() } ||
                    current.dynamicAuthorsError
                ) {
                    1
                } else {
                    0
                }
            val lastVideoIndex =
                gridState.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index
                    ?.minus(headerCount)
            Triple(lastVideoIndex, current.dynamicItems.size, current.dynamicLoading)
        }.distinctUntilChanged()
            .filter { (index, count, loading) ->
                index != null &&
                    index >= 0 &&
                    index >= count - 20 &&
                    !loading &&
                    latestState.dynamicHasMore &&
                    !latestState.dynamicError
            }.collect {
                latestLoadMore()
            }
    }

    TvLazyVerticalGrid(
        modifier = modifier,
        state = gridState,
        columns = GridCells.Fixed(4),
        contentPadding = PaddingValues(horizontal = 40.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(33.dp),
        verticalArrangement = Arrangement.spacedBy(25.dp),
    ) {
        if (hasHeader) {
            item(key = "dynamic_authors_header", span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    if (authors.isNotEmpty()) {
                        DynamicUpdatedAuthorsRow(authors, focusSaver, onAuthorClick)
                    }
                    if (state.dynamicAuthorsError) {
                        BiliButton(
                            modifier =
                            Modifier,
                            onClick = onRetryAuthors,
                            enabled = !state.dynamicAuthorsLoading,
                        ) {
                            Text(if (state.dynamicAuthorsLoading) "作者加载中…" else "作者加载失败，重试")
                        }
                    }
                }
            }
        }
        itemsIndexed(
            items = state.dynamicItems,
            key = { index, item -> "${item.aid}_$index" },
        ) { index, item ->
            val cardData =
                remember(item) {
                    VideoCardData(
                        avid = item.aid,
                        bvid = item.bvid ?: "",
                        cid = item.cid,
                        epid = item.epid,
                        title = item.title,
                        cover = item.cover,
                        playString = item.play.takeIf { it != -1 }.toWanString(),
                        danmakuString = item.danmaku.takeIf { it != -1 }.toWanString(),
                        timeString = (item.duration * 1000L).formatHourMinSec(),
                        upName = item.author,
                        upMid = item.authorMid,
                        upAvatar = item.authorAvatar,
                        pubTime = item.pubTime,
                    )
                }
            SmallVideoCard(
                modifier = Modifier.focusSaverItem(focusSaver, "dynamics_${item.aid}_$index"),
                data = cardData,
                onClick = {
                    onVideoClick(cardData)
                },
                onGoToDetailPage = {
                    onVideoDetail(cardData)
                },
                onGoToUpPage = {
                    onVideoAuthor(item.authorMid, item.author)
                },
                onAddWatchLater = { onWatchLater(item.aid) },
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            ListFooterTip(
                isLoading = state.dynamicLoading,
                isError = state.dynamicError,
                hasMore = state.dynamicHasMore,
                itemsIsEmpty = state.dynamicItems.isEmpty(),
            )
        }
    }
}
