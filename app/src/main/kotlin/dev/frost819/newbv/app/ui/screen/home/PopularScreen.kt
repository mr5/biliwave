package dev.frost819.newbv.app.ui.screen.home

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.LocalTabRefreshRegistry
import dev.frost819.newbv.app.ui.component.RegisterRootBackToTop
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.design.BiliButton
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCard
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.util.formatHourMinSec
import dev.frost819.newbv.app.util.toWanString
import dev.frost819.newbv.app.viewmodel.common.CollectWatchLaterEffects
import dev.frost819.newbv.app.viewmodel.common.WatchLaterViewModel
import dev.frost819.newbv.app.viewmodel.home.HomeViewModel
import dev.frost819.newbv.biliapi.entity.rank.PopularSource
import dev.frost819.newbv.biliapi.entity.rank.PopularSourceGroup
import dev.frost819.newbv.data.datastore.LeftNaviItem
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * 热门页：真实热门/排行榜来源侧栏和三列视频网格。
 *
 * 分类焦点变化即请求该来源首屏；同项确认或从详情返回不重载，保留当前列表焦点。
 * 保留卡片的播放、详情、UP 主页、稍后再看和长按操作。
 *
 * @param onFocusNavigation 第一分类 Up 返回真实顶部导航；不混用内容入口请求器。
 */
@Composable
fun PopularScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
    onFocusNavigation: (() -> Boolean)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val watchLaterViewModel: WatchLaterViewModel = hiltViewModel()
    val refreshRegistry = LocalTabRefreshRegistry.current
    val cards =
        remember(state.popularItems) {
            state.popularItems.map { item ->
                VideoCardData(
                    avid = item.aid,
                    bvid = item.bvid,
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
        }
    CollectWatchLaterEffects(watchLaterViewModel)
    PopularContent(
        modifier = modifier,
        source = state.popularSource,
        items = cards,
        isLoading = state.popularLoading,
        isError = state.popularError,
        hasMore = state.popularHasMore,
        focusSaver = focusSaver,
        onSelectSource = { source ->
            if (source.id != viewModel.uiState.value.popularSource.id) {
                refreshRegistry?.cancel()
                viewModel.selectPopularSource(source)
            }
        },
        onLoadMore = viewModel::loadPopular,
        onRefresh = viewModel::refreshPopular,
        onFocusNavigation = onFocusNavigation,
        onPlay = { navController.navigateFromVideoCard(it) },
        onDetail = { navController.navigateFromVideoCard(it, forceDetail = true) },
        onUp = { card ->
            card.upMid?.let { mid -> navController.navigate(UserSpaceRoute(mid = mid, name = card.upName)) }
        },
        onWatchLater = { watchLaterViewModel.addToView(aid = it.avid) },
    )
}

/** 无业务依赖的真实热门布局，便于验证分组、切源和遥控器网格边界。 */
@Composable
internal fun PopularContent(
    source: PopularSource,
    items: List<VideoCardData>,
    isLoading: Boolean,
    isError: Boolean,
    hasMore: Boolean,
    focusSaver: FocusSaver,
    onSelectSource: (PopularSource) -> Unit,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    onPlay: (VideoCardData) -> Unit,
    onDetail: (VideoCardData) -> Unit,
    onUp: (VideoCardData) -> Unit,
    onWatchLater: (VideoCardData) -> Unit,
    modifier: Modifier = Modifier,
    onFocusNavigation: (() -> Boolean)? = null,
) {
    val sidebarRequester = remember { FocusRequester() }
    val gridRequester = remember { FocusRequester() }
    val gridStates = rememberSaveableStateHolder()
    val focusManager = LocalFocusManager.current
    val categories =
        remember {
            PopularSource.all.map {
                PopularCategoryItem(
                    it.id,
                    it.label,
                    if (it.group == PopularSourceGroup.Popular) "热门" else "排行榜",
                )
            }
        }
    Row(
        modifier =
            modifier
                .fillMaxSize()
                .focusProperties {
                    onEnter = {
                        if (requestedFocusDirection == FocusDirection.Down) {
                            runCatching { gridRequester.requestFocus() }
                        }
                    }
                }.focusGroup(),
    ) {
        PopularCategorySidebar(
            items = categories,
            selectedId = source.id,
            onSelect = { onSelectSource(PopularSource.fromId(it)) },
            onEnterContent = { runCatching { gridRequester.requestFocus() }.getOrDefault(false) },
            onFocusNavigation = onFocusNavigation,
            entryFocusRequester = sidebarRequester,
            focusSaver = focusSaver,
        )
        Box(
            Modifier
                .weight(1f)
                .fillMaxSize()
                .focusProperties {
                    // 先在网格内部搜索 Left；首列无内部目标才返回当前分类。
                    onExit = { if (requestedFocusDirection == FocusDirection.Left) cancelFocusChange() }
                }.onKeyEvent { event ->
                    if (event.key == Key.DirectionLeft && event.type == KeyEventType.KeyDown) {
                        focusManager.moveFocus(FocusDirection.Left) ||
                            runCatching { sidebarRequester.requestFocus() }.getOrDefault(false)
                    } else {
                        false
                    }
                }.focusGroup(),
        ) {
            gridStates.SaveableStateProvider(source.id) {
                PopularVideoGrid(
                    sourceId = source.id,
                    items = items,
                    isLoading = isLoading,
                    isError = isError,
                    hasMore = hasMore,
                    focusSaver = focusSaver,
                    gridRequester = gridRequester,
                    onLoadMore = onLoadMore,
                    onRefresh = onRefresh,
                    onPlay = onPlay,
                    onDetail = onDetail,
                    onUp = onUp,
                    onWatchLater = onWatchLater,
                )
            }
        }
    }
}

@Composable
private fun PopularVideoGrid(
    sourceId: String,
    items: List<VideoCardData>,
    isLoading: Boolean,
    isError: Boolean,
    hasMore: Boolean,
    focusSaver: FocusSaver,
    gridRequester: FocusRequester,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    onPlay: (VideoCardData) -> Unit,
    onDetail: (VideoCardData) -> Unit,
    onUp: (VideoCardData) -> Unit,
    onWatchLater: (VideoCardData) -> Unit,
) {
    val gridState = rememberLazyGridState()
    RegisterRootBackToTop(
        owner = LeftNaviItem.Home,
        contentKey = sourceId,
        canScrollBack = { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 },
    ) { gridState.scrollToItem(0) }
    val visibleCardRequester = remember { FocusRequester() }
    LaunchedEffect(gridState, items.size, isLoading, isError, hasMore) {
        snapshotFlow {
            gridState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index
        }.distinctUntilChanged()
            .filter { last ->
                val canLoad = items.isNotEmpty() && !isLoading && !isError && hasMore
                val nearEnd = last != null && last >= items.size - 9
                canLoad && nearEnd
            }.collect { onLoadMore() }
    }
    TvLazyVerticalGrid(
        modifier =
            Modifier
                .fillMaxSize()
                .testTag("popular_grid_$sourceId")
                .focusRequester(gridRequester)
                .focusRestorer(fallback = visibleCardRequester)
                .focusGroup(),
        state = gridState,
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(start = 20.dp, end = 40.dp, top = 16.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(33.dp),
        verticalArrangement = Arrangement.spacedBy(25.dp),
    ) {
        itemsIndexed(items, key = { index, card -> "${sourceId}_${card.avid}_$index" }) { index, card ->
            val isEntry =
                remember(gridState, index, items.size) {
                    derivedStateOf { index == gridState.firstVisibleItemIndex.coerceAtMost(items.lastIndex) }
                }
            SmallVideoCard(
                modifier =
                    Modifier
                        .then(if (isEntry.value) Modifier.focusRequester(visibleCardRequester) else Modifier)
                        .focusSaverItem(focusSaver, "popular_${sourceId}_${card.avid}_$index"),
                data = card,
                onClick = { onPlay(card) },
                onGoToDetailPage = { onDetail(card) },
                onGoToUpPage = card.upMid?.let { { onUp(card) } },
                onAddWatchLater = { onWatchLater(card) },
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(
                modifier = Modifier.padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ListFooterTip(isLoading, isError, hasMore, items.isEmpty())
                when {
                    isError && !isLoading ->
                        BiliButton(
                            modifier =
                                (if (items.isEmpty()) Modifier.focusRequester(visibleCardRequester) else Modifier),
                            onClick = onLoadMore,
                        ) { Text("重试") }
                    items.isEmpty() && !isLoading -> {
                        if (!hasMore) Text("暂无内容")
                        // 服务端页可能仅含过滤卡；还有游标时保留真实继续加载入口。
                        BiliButton(
                            modifier =
                                Modifier
                                    .focusRequester(visibleCardRequester),
                            onClick = if (hasMore) onLoadMore else onRefresh,
                        ) { Text(if (hasMore) "继续加载" else "刷新") }
                    }
                }
            }
        }
    }
}
