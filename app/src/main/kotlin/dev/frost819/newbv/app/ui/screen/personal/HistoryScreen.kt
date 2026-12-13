package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.RegisterRootBackToTop
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCard
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.PgcFeatureRoute
import dev.frost819.newbv.app.ui.navigation.SearchResultRoute
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.util.ToastUtils
import dev.frost819.newbv.app.util.formatHourMinSec
import dev.frost819.newbv.app.viewmodel.common.CollectWatchLaterEffects
import dev.frost819.newbv.app.viewmodel.common.WatchLaterViewModel
import dev.frost819.newbv.app.viewmodel.personal.PersonalViewModel
import dev.frost819.newbv.biliapi.entity.user.HistoryItem
import dev.frost819.newbv.biliapi.entity.user.HistoryItemType
import dev.frost819.newbv.data.datastore.LeftNaviItem
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * 历史记录页面。
 *
 * 个人侧栏右侧的 3 列网格，距离底部 20 条时触发加载更多。
 * 卡片底部显示播放进度条（progress/duration）。
 *
 * @param viewModel 个人页 ViewModel。
 * @param navController 导航控制器。
 * @param focusSaver 焦点恢复器（由 MainScreen 共享传入）。
 */
@Composable
fun HistoryScreen(
    modifier: Modifier = Modifier,
    viewModel: PersonalViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    RegisterRootBackToTop(
        owner = LeftNaviItem.Personal,
        contentKey = "history",
        canScrollBack = { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 },
    ) { gridState.scrollToItem(0) }
    val watchLaterViewModel: WatchLaterViewModel = hiltViewModel()

    CollectWatchLaterEffects(watchLaterViewModel)
    val context = LocalContext.current
    val entries = remember(state.historyItems) { state.historyItems.distinctBy { it.historyKey() } }
    val keys = remember(entries) { entries.map { it.historyKey() } }
    RestorePersonalGrid(gridState, focusSaver, keys, state.ownerUid)

    if (state.historyItems.isEmpty() && !state.historyLoading && !state.historyError) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            androidx.tv.material3.Text(
                text = "没有观看记录",
                color = androidx.tv.material3.MaterialTheme.colorScheme.onSurface,
            )
        }
        return
    }

    LaunchedEffect(gridState, entries.size) {
        snapshotFlow {
            gridState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index
        }.distinctUntilChanged()
            .filter { index ->
                index != null && index >= entries.size - 20
            }.collect {
                viewModel.loadHistory()
            }
    }

    TvLazyVerticalGrid(
        modifier = modifier,
        state = gridState,
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(start = 30.dp, top = 16.dp, end = 40.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(33.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        itemsIndexed(
            items = entries,
            key = { index, _ -> keys[index] },
        ) { index, item ->
            val cardData =
                remember(item) {
                    val durationMs = item.duration * 1000L
                    val progressRatio =
                        if (item.progress == -1) {
                            1f
                        } else if (item.duration > 0) {
                            item.progress.toFloat() / item.duration.toFloat()
                        } else {
                            null
                        }
                    val timeString =
                        if (item.progress == -1) {
                            "已看完 / ${durationMs.formatHourMinSec()}"
                        } else if (item.progress > 0 && item.duration > 0) {
                            "${(item.progress * 1000L).formatHourMinSec()} / ${durationMs.formatHourMinSec()}"
                        } else {
                            durationMs.formatHourMinSec()
                        }
                    VideoCardData(
                        avid = item.oid,
                        bvid = item.bvid,
                        cid = item.cid,
                        epid = item.epid?.takeIf { item.type == HistoryItemType.Pgc && it > 0 },
                        title = item.title,
                        cover = item.cover,
                        playString = "",
                        danmakuString = "",
                        timeString = timeString,
                        upName = item.author,
                        upMid = item.mid,
                        upAvatar = item.authorAvatar,
                        progress = progressRatio,
                    )
                }
            val open: (Boolean) -> Unit = { detail ->
                when (val target = item.historyTarget()) {
                    HistoryTarget.Video -> navController.navigateFromVideoCard(cardData, forceDetail = detail)
                    is HistoryTarget.Feature -> navController.navigate(target.route)
                    HistoryTarget.MissingEpisode -> {
                        if (item.title.isBlank()) {
                            ToastUtils.show(context, "这条番剧记录缺少剧集信息，无法打开")
                        } else {
                            ToastUtils.show(context, "这条记录缺少剧集信息，已按标题搜索")
                            navController.navigate(SearchResultRoute(item.title))
                        }
                    }
                }
            }
            SmallVideoCard(
                modifier = Modifier.focusSaverItem(focusSaver, keys[index]),
                data = cardData,
                onClick = { open(false) },
                onGoToDetailPage = { open(true) },
                onGoToUpPage =
                    item.mid?.let { mid ->
                        { navController.navigate(UserSpaceRoute(mid = mid, name = item.author)) }
                    },
                onAddWatchLater =
                    if (item.type == HistoryItemType.Archive) {
                        { watchLaterViewModel.addToView(aid = item.oid) }
                    } else {
                        null
                    },
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            ListFooterTip(
                isLoading = state.historyLoading,
                isError = state.historyError,
                hasMore = state.historyHasMore,
                itemsIsEmpty = state.historyItems.isEmpty(),
            )
        }
    }
}

internal sealed interface HistoryTarget {
    data object Video : HistoryTarget

    data class Feature(
        val route: PgcFeatureRoute,
    ) : HistoryTarget

    data object MissingEpisode : HistoryTarget
}

internal fun HistoryItem.historyTarget(): HistoryTarget {
    if (type != HistoryItemType.Pgc) return HistoryTarget.Video
    epid?.takeIf { it > 0 }?.let { return HistoryTarget.Feature(PgcFeatureRoute(epid = it.toLong())) }
    seasonId?.takeIf { it > 0 }?.let { return HistoryTarget.Feature(PgcFeatureRoute(seasonId = it.toLong())) }
    return HistoryTarget.MissingEpisode
}
