package dev.frost819.newbv.app.ui.screen.pgc

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.LocalTabRefreshRegistry
import dev.frost819.newbv.app.ui.component.PgcCarousel
import dev.frost819.newbv.app.ui.component.RegisterRootBackToTop
import dev.frost819.newbv.app.ui.component.RegisterTabRefresh
import dev.frost819.newbv.app.ui.component.TopNav
import dev.frost819.newbv.app.ui.component.TopNavItem
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.rememberShortcutTabSelection
import dev.frost819.newbv.app.ui.component.videocard.SeasonCard
import dev.frost819.newbv.app.ui.component.videocard.SeasonCardData
import dev.frost819.newbv.app.ui.navigation.PgcFeatureRoute
import dev.frost819.newbv.app.ui.navigation.PgcIndexRoute
import dev.frost819.newbv.app.ui.navigation.PgcRankRoute
import dev.frost819.newbv.app.ui.navigation.PgcTimelineRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromCarousel
import dev.frost819.newbv.app.viewmodel.pgc.PgcViewModel
import dev.frost819.newbv.biliapi.entity.pgc.PgcType
import dev.frost819.newbv.data.datastore.LeftNaviItem
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import androidx.compose.material3.Scaffold as Material3Scaffold

/**
 * PGC 影视顶部导航项。
 *
 * 对应 6 个 PGC 分区。
 *
 * @property pgcType 对应的 PGC 分区类型。
 */
enum class PgcTabItem(
    val pgcType: PgcType,
    override val displayName: String,
) : TopNavItem {
    Anime(PgcType.Anime, "番剧"),
    GuoChuang(PgcType.GuoChuang, "国创"),
    Movie(PgcType.Movie, "电影"),
    Documentary(PgcType.Documentary, "纪录片"),
    Tv(PgcType.Tv, "电视剧"),
    Variety(PgcType.Variety, "综艺"),
}

/**
 * PGC 影视内容（TopNav + 轮播图 + 4 列网格）。
 *
 * 顶部 Tab 切换分区，内容区上方为轮播图，下方为番剧/影视卡片网格 + 无限滚动。
 * 双击当前 Tab 或菜单键请求当前真实分区刷新，单击仍只切换分区。
 *
 * @param navFocusRequester 顶部 Tab 的焦点请求器。
 * @param navController 导航控制器。
 * @param focusSaver 焦点恢复器（由 MainScreen 共享传入）。
 * @param viewModel PGC ViewModel。
 */
@Composable
fun PgcContent(
    navFocusRequester: FocusRequester,
    navController: NavController,
    focusSaver: FocusSaver,
    viewModel: PgcViewModel = hiltViewModel(),
    requestedType: PgcType? = null,
    requestSerial: Long = 0L,
) {
    var selectedTab by rememberShortcutTabSelection(
        PgcTabItem.Anime,
        requestedType?.let { type -> PgcTabItem.entries.first { it.pgcType == type } },
        requestSerial,
    ) { tab, _ -> viewModel.switchType(tab.pgcType) }
    var focusOnContent by remember { mutableStateOf(false) }
    val ownerUid by Prefs.uidFlow.collectAsStateWithLifecycle()
    val refreshRegistry = LocalTabRefreshRegistry.current
    val refreshScope = rememberCoroutineScope()
    val refreshType = selectedTab.pgcType
    val contentKey = refreshType to ownerUid
    RegisterTabRefresh(owner = LeftNaviItem.PGC, contentKey = contentKey) {
        viewModel.refreshForUser(refreshType)
    }
    val refreshTab: (PgcTabItem) -> Unit = { tab ->
        if (refreshRegistry != null) {
            refreshRegistry.request(LeftNaviItem.PGC, contentKey = tab.pgcType to ownerUid)
        } else {
            refreshScope.launch { viewModel.refreshForUser(tab.pgcType) }
        }
    }

    Material3Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopNav(
                modifier = Modifier.focusRequester(navFocusRequester),
                items = PgcTabItem.entries.toList(),
                selectedIndex = PgcTabItem.entries.indexOf(selectedTab),
                isLargePadding = !focusOnContent,
                onSelectedChanged = { nav ->
                    val tab = nav as PgcTabItem
                    if (tab != selectedTab) {
                        selectedTab = tab
                        viewModel.switchType(tab.pgcType)
                    }
                },
                onDoubleClick = { nav -> refreshTab(nav as PgcTabItem) },
                refreshingItem =
                    selectedTab.takeIf {
                        refreshRegistry?.isRefreshing(LeftNaviItem.PGC, contentKey) == true
                    },
            )
        },
    ) { innerPadding ->
        Box(
            modifier =
                Modifier
                    .padding(innerPadding)
                    .onFocusChanged { focusOnContent = it.hasFocus }
                    .onPreviewKeyEvent { event ->
                        if (event.key == Key.Menu && event.type == KeyEventType.KeyUp) {
                            refreshTab(selectedTab)
                            navFocusRequester.requestFocus()
                            return@onPreviewKeyEvent true
                        }
                        false
                    },
        ) {
            PgcGrid(
                viewModel = viewModel,
                navController = navController,
                focusSaver = focusSaver,
            )
        }
    }
}

/**
 * PGC 番剧网格（含轮播图）。
 *
 * 第一行为全宽轮播图，后续为 4 列番剧卡片网格 + 无限滚动。
 * 距离底部 10 条时触发加载更多。
 */
@Composable
private fun PgcGrid(
    viewModel: PgcViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    RegisterRootBackToTop(
        owner = LeftNaviItem.PGC,
        contentKey = state.type,
        canScrollBack = { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 },
    ) { gridState.scrollToItem(0) }

    LaunchedEffect(gridState, state.items.size, state.loading, state.error, state.hasMore) {
        snapshotFlow {
            gridState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index ?: -1
        }.distinctUntilChanged()
            .collect { last ->
                val canLoad = !state.loading && !state.error && state.hasMore
                val nearEnd = state.items.isNotEmpty() && last >= state.items.size - 6
                if (canLoad && nearEnd) {
                    viewModel.loadMore()
                }
            }
    }

    TvLazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(4),
        contentPadding = PaddingValues(24.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PgcBrowseAction("全部索引", focusSaver, "pgc_index_${state.type.name}", {
                    navController.navigate(PgcIndexRoute(state.type.name))
                })
                if (state.type == PgcType.Anime || state.type == PgcType.GuoChuang) {
                    PgcBrowseAction("时间表", focusSaver, "pgc_timeline_${state.type.name}", {
                        navController.navigate(PgcTimelineRoute(state.type.name))
                    })
                }
                if (state.ranks.isNotEmpty()) {
                    PgcBrowseAction("排行榜", focusSaver, "pgc_ranks_${state.type.name}", {
                        navController.navigate(PgcRankRoute(state.type.name))
                    })
                }
            }
        }
        // 轮播图：全宽，始终占位避免异步加载后内容下移
        item(span = { GridItemSpan(maxLineSpan) }) {
            if (state.carouselItems.isNotEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    PgcCarousel(
                        modifier = Modifier.focusSaverItem(focusSaver, "pgc_carousel"),
                        data = state.carouselItems,
                        onClick = { item -> navController.navigateFromCarousel(item) },
                    )
                }
            } else {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(240.dp),
                )
            }
        }

        itemsIndexed(
            items = state.items,
            key = { index, _ -> index },
        ) { index, item ->
            val cardData =
                remember(item) {
                    SeasonCardData(
                        seasonId = item.seasonId,
                        title = item.title,
                        subTitle = item.subTitle,
                        cover = item.cover,
                        rating = item.rating,
                    )
                }
            SeasonCard(
                data = cardData,
                onClick = {
                    navController.navigate(PgcFeatureRoute(seasonId = item.seasonId.toLong()))
                },
                onGoToDetailPage = {
                    navController.navigate(PgcFeatureRoute(seasonId = item.seasonId.toLong()))
                },
                modifier = Modifier.focusSaverItem(focusSaver, "pgc_item_$index"),
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                ListFooterTip(
                    isLoading = state.loading,
                    isError = state.error,
                    hasMore = state.hasMore,
                    itemsIsEmpty = state.items.isEmpty(),
                )
                if (!state.loading && (state.error || (state.items.isEmpty() && state.hasMore))) {
                    PgcBrowseAction(
                        if (state.error) "重试" else "继续加载",
                        focusSaver,
                        "pgc_feed_retry",
                        viewModel::loadMore,
                    )
                }
            }
        }
    }
}
