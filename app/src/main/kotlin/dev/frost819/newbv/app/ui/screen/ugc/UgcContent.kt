package dev.frost819.newbv.app.ui.screen.ugc

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import dev.frost819.newbv.app.ui.component.RegisterRootBackToTop
import dev.frost819.newbv.app.ui.component.RegisterTabRefresh
import dev.frost819.newbv.app.ui.component.TopNav
import dev.frost819.newbv.app.ui.component.TopNavItem
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCard
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.util.formatHourMinSec
import dev.frost819.newbv.app.util.toWanString
import dev.frost819.newbv.app.viewmodel.ugc.UgcUiState
import dev.frost819.newbv.app.viewmodel.ugc.UgcViewModel
import dev.frost819.newbv.biliapi.entity.ugc.UgcTypeV2
import dev.frost819.newbv.data.datastore.LeftNaviItem
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import androidx.compose.material3.Scaffold as Material3Scaffold

/**
 * UGC 分区顶部导航项。
 *
 * 仅包含一级分区（有 channelId 的 [UgcTypeV2]）。
 *
 * @property ugcTypeV2 对应的 UGC 分区类型。
 */
enum class UgcTabItem(
    val ugcTypeV2: UgcTypeV2,
    override val displayName: String,
) : TopNavItem {
    Douga(UgcTypeV2.Douga, "动画"),
    Game(UgcTypeV2.Game, "游戏"),
    Kichiku(UgcTypeV2.Kichiku, "鬼畜"),
    Music(UgcTypeV2.Music, "音乐"),
    Dance(UgcTypeV2.Dance, "舞蹈"),
    Cinephile(UgcTypeV2.Cinephile, "影视"),
    Ent(UgcTypeV2.Ent, "娱乐"),
    Knowledge(UgcTypeV2.Knowledge, "知识"),
    Tech(UgcTypeV2.Tech, "科技数码"),
    Information(UgcTypeV2.Information, "资讯"),
    Food(UgcTypeV2.Food, "美食"),
    Car(UgcTypeV2.Car, "汽车"),
    Fashion(UgcTypeV2.Fashion, "时尚美妆"),
    Sports(UgcTypeV2.Sports, "体育运动"),
    Animal(UgcTypeV2.Animal, "动物"),
}

/**
 * UGC 分区内容（TopNav + 4 列网格）。
 *
 * 顶部 Tab 切换分区，内容区为视频网格 + 无限滚动。
 * 双击当前 Tab 或菜单键请求当前真实分区刷新，单击仍只切换分区。
 *
 * @param navFocusRequester 顶部 Tab 的焦点请求器。
 * @param navController 导航控制器。
 * @param focusSaver 焦点恢复器（由 MainScreen 共享传入）。
 * @param viewModel UGC ViewModel。
 */
@Composable
fun UgcContent(
    navFocusRequester: FocusRequester,
    navController: NavController,
    focusSaver: FocusSaver,
    viewModel: UgcViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedTab = UgcTabItem.entries.first { it.ugcTypeV2 == state.type }
    val tabs = remember { UgcTabItem.entries.toList() }
    var focusOnContent by remember { mutableStateOf(false) }
    val ownerUid by Prefs.uidFlow.collectAsStateWithLifecycle()
    val refreshRegistry = LocalTabRefreshRegistry.current
    val refreshScope = rememberCoroutineScope()
    val refreshType = selectedTab.ugcTypeV2
    val contentKey = refreshType to ownerUid
    RegisterTabRefresh(owner = LeftNaviItem.UGC, contentKey = contentKey) {
        viewModel.refreshForUser(refreshType)
    }
    val refreshTab: (UgcTabItem) -> Unit = { tab ->
        if (refreshRegistry != null) {
            refreshRegistry.request(LeftNaviItem.UGC, contentKey = tab.ugcTypeV2 to ownerUid)
        } else {
            refreshScope.launch { viewModel.refreshForUser(tab.ugcTypeV2) }
        }
    }

    Material3Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopNav(
                modifier = Modifier.focusRequester(navFocusRequester),
                items = tabs,
                selectedIndex = UgcTabItem.entries.indexOf(selectedTab),
                isLargePadding = !focusOnContent,
                animateTransitions = false,
                onSelectedChanged = { nav ->
                    val tab = nav as UgcTabItem
                    if (tab != selectedTab) {
                        viewModel.switchType(tab.ugcTypeV2)
                    }
                },
                onDoubleClick = { nav -> refreshTab(nav as UgcTabItem) },
                refreshingItem =
                    selectedTab.takeIf {
                        refreshRegistry?.isRefreshing(LeftNaviItem.UGC, contentKey) == true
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
            UgcGrid(
                state = state,
                contentKey = contentKey,
                viewModel = viewModel,
                navController = navController,
                focusSaver = focusSaver,
            )
        }
    }
}

/**
 * UGC 视频网格。
 *
 * 4 列网格 + 无限滚动，距离底部 20 条时触发加载更多。
 */
@Composable
private fun UgcGrid(
    state: UgcUiState,
    contentKey: Any,
    viewModel: UgcViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
) {
    val gridState = rememberLazyGridState()
    val latestState by rememberUpdatedState(state)
    var previousType by remember { mutableStateOf(state.type) }
    RegisterRootBackToTop(
        owner = LeftNaviItem.UGC,
        contentKey = contentKey,
        canScrollBack = { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 },
        scrollToTop = { gridState.scrollToItem(0) },
    )
    LaunchedEffect(state.type) {
        if (previousType != state.type) {
            // 分类切换从顶部开始；不重建 grid 或播放滚动动画，详情返回仍保留当前位置。
            gridState.scrollToItem(0)
            previousType = state.type
        }
    }

    LaunchedEffect(gridState, state.type) {
        snapshotFlow {
            val current = latestState
            val lastVisible =
                gridState.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index
            val canLoadMore = !current.loading && !current.error && current.hasMore
            if (
                current.items.isNotEmpty() &&
                canLoadMore &&
                lastVisible != null &&
                lastVisible >= current.items.size - 20
            ) {
                current.items.size
            } else {
                null
            }
        }.distinctUntilChanged()
            .filterNotNull()
            .collect { viewModel.loadMore() }
    }

    TvLazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(4),
        contentPadding = PaddingValues(24.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(
            items = state.items,
            key = { index, item -> "${state.type.name}_${item.aid}_$index" },
        ) { index, item ->
            val cardData =
                remember(item) {
                    VideoCardData(
                        avid = item.aid,
                        title = item.title,
                        cover = item.cover,
                        playString = item.play.takeIf { it != -1 }.toWanString(),
                        danmakuString = item.danmaku.takeIf { it != -1 }.toWanString(),
                        timeString = (item.duration * 1000L).formatHourMinSec(),
                        upName = item.author,
                        upMid = item.authorMid,
                        pubTime = item.pubTime,
                    )
                }
            SmallVideoCard(
                modifier = Modifier.focusSaverItem(focusSaver, "ugc_${state.type.name}_$index"),
                data = cardData,
                onClick = {
                    navController.navigateFromVideoCard(cardData)
                },
                onGoToDetailPage = {
                    navController.navigateFromVideoCard(cardData, forceDetail = true)
                },
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            ListFooterTip(
                isLoading = state.loading,
                isError = state.error,
                hasMore = state.hasMore,
                itemsIsEmpty = state.items.isEmpty(),
            )
        }
    }
}
