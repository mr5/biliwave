package dev.frost819.newbv.app.ui.screen.live

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.LocalTabRefreshRegistry
import dev.frost819.newbv.app.ui.component.RegisterRootBackToTop
import dev.frost819.newbv.app.ui.component.RegisterTabRefresh
import dev.frost819.newbv.app.ui.component.design.BiliButton
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.livecard.LiveRoomCard
import dev.frost819.newbv.app.ui.component.livecard.LiveRoomCardData
import dev.frost819.newbv.app.ui.component.openLogin
import dev.frost819.newbv.app.ui.navigation.LiveFollowRoute
import dev.frost819.newbv.app.ui.navigation.LivePlayerRoute
import dev.frost819.newbv.app.viewmodel.live.LiveHomeUiState
import dev.frost819.newbv.app.viewmodel.live.LiveHomeViewModel
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.data.datastore.LeftNaviItem
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 直播浏览页，保留我的关注 / 更多、两级服务端分类与四列真实直播流。
 *
 * 分类切换不改外层滚动位置；菜单与顶部双击仍等待关注、分区及直播流的聚合刷新。
 * @param navFocusRequester 内容入口（我的关注“更多”），由MainScreen传入。
 * @param navController 真实关注与直播间路由。
 * @param focusSaver 内容焦点保存器。
 */
@Composable
fun LiveContent(
    navFocusRequester: FocusRequester,
    navController: NavController,
    focusSaver: FocusSaver,
    viewModel: LiveHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ownerUid by Prefs.uidFlow.collectAsStateWithLifecycle()
    val refreshRegistry = LocalTabRefreshRegistry.current
    val refreshScope = rememberCoroutineScope()
    RegisterTabRefresh(owner = LeftNaviItem.Live, contentKey = ownerUid) { viewModel.refreshForUser() }
    val refresh: () -> Unit = {
        if (refreshRegistry != null) {
            refreshRegistry.request(LeftNaviItem.Live, contentKey = ownerUid)
        } else {
            refreshScope.launch { viewModel.refreshForUser() }
        }
    }
    LiveHomeContent(
        state = state,
        navFocusRequester = navFocusRequester,
        focusSaver = focusSaver,
        onSelectArea = { parent, area ->
            val current = viewModel.uiState.value
            if (current.selectedParentAreaId != parent || current.selectedAreaId != area) {
                refreshRegistry?.cancel()
                viewModel.selectArea(parent, area)
            }
        },
        onMoreClick = { navController.navigate(LiveFollowRoute) },
        onLogin = navController::openLogin,
        onRoomClick = { room ->
            navController.navigate(LivePlayerRoute(roomId = room.roomId, title = room.title, cover = room.cover))
        },
        onLoadMore = viewModel::loadMoreRecommend,
        onReloadFeed = viewModel::loadRecommend,
        onReloadRecommendedAreas = {
            refreshRegistry?.cancel()
            viewModel.loadRecommendedAreas()
        },
        onRefresh = refresh,
    )
}

/**
 * 可独立验证的直播主页。分类组获焦期间保留底部滚动余量，短 / 空 / 失败新流不会钳位外层位置。
 *
 * 不展示旧分类房间；离开分类进入卡片或重试入口时释放余量，恢复原TV定轴滚动。
 * 横向分类拥有自己的可见区滚动规则，不受外层垂直保护影响。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LiveHomeContent(
    state: LiveHomeUiState,
    navFocusRequester: FocusRequester,
    focusSaver: FocusSaver,
    onSelectArea: (Int, Int) -> Unit,
    onMoreClick: () -> Unit,
    onRoomClick: (LiveRoomCardData) -> Unit,
    onLoadMore: () -> Unit,
    onReloadFeed: () -> Unit,
    onRefresh: () -> Unit,
    onReloadRecommendedAreas: () -> Unit = {},
    onLogin: () -> Unit = {},
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
) {
    RegisterRootBackToTop(
        owner = LeftNaviItem.Live,
        contentKey = state.selectedParentAreaId to state.selectedAreaId,
        canScrollBack = { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 },
    ) { gridState.scrollToItem(0) }
    var categoriesHaveFocus by remember { mutableStateOf(false) }
    val currentState by rememberUpdatedState(state)
    val currentLoadMore by rememberUpdatedState(onLoadMore)
    val verticalVisibility =
        remember {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ): Float = if (categoriesHaveFocus) 0f else offset - containerSize * 0.3f
            }
        }
    LaunchedEffect(gridState) {
        snapshotFlow {
            val layout = gridState.layoutInfo
            val index = layout.visibleItemsInfo.lastOrNull()?.index
            val current = currentState
            val canLoad = current.recommendHasMore && !current.recommendLoading && !current.recommendError
            if (index != null && index >= layout.totalItemsCount - 5 && canLoad) {
                index to current.recommendItems.size
            } else {
                null
            }
        }.distinctUntilChanged().collect { if (it != null) currentLoadMore() }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        // 一视口余量仅在分类组获焦期间存在，避免新空列表缩短总高度后自动滚回顶部。
        val bottomSpace = if (categoriesHaveFocus) maxHeight + 20.dp else 20.dp
        CompositionLocalProvider(LocalBringIntoViewSpec provides verticalVisibility) {
            LazyVerticalGrid(
                modifier =
                    Modifier.fillMaxSize().testTag("live_home_grid").onPreviewKeyEvent { event ->
                        if (event.key == Key.Menu && event.type == KeyEventType.KeyUp) {
                            onRefresh()
                            true
                        } else {
                            false
                        }
                    },
                state = gridState,
                columns = GridCells.Fixed(4),
                contentPadding = PaddingValues(start = 40.dp, end = 40.dp, top = 20.dp, bottom = bottomSpace),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                item(key = "live_follow_header", span = { GridItemSpan(maxLineSpan) }) {
                    FollowHeader(navFocusRequester, focusSaver, onMoreClick)
                }
                when {
                    state.followLoginRequired ->
                        item(key = "live_follow_status", span = { GridItemSpan(maxLineSpan) }) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("登录后查看关注的直播", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                BiliButton(
                                    onClick = onLogin,
                                    modifier =
                                        Modifier
                                            .testTag("live_home_login")
                                            .focusSaverItem(focusSaver, "live_home_login"),
                                ) { Text("登录") }
                            }
                        }
                    state.followLoading ->
                        item(key = "live_follow_status", span = { GridItemSpan(maxLineSpan) }) {
                            Text("加载中…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    state.followError ->
                        item(key = "live_follow_status", span = { GridItemSpan(maxLineSpan) }) {
                            Text("加载失败", color = MaterialTheme.colorScheme.error)
                        }
                    state.followItems.isEmpty() ->
                        item(key = "live_follow_status", span = { GridItemSpan(maxLineSpan) }) {
                            Text("暂无关注的直播", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    else ->
                        itemsIndexed(state.followItems.take(4), key = {
                            _,
                            room,
                            ->
                            "follow_${room.roomId}"
                        }) { _, room ->
                            LiveRoomCard(
                                modifier = Modifier.focusSaverItem(focusSaver, "live_follow_${room.roomId}"),
                                data = room,
                                onClick = { onRoomClick(room) },
                            )
                        }
                }
                item(key = "live_area_selector", span = { GridItemSpan(maxLineSpan) }) {
                    LiveAreaSelector(
                        areas = state.areaList,
                        selectedParentId = state.selectedParentAreaId,
                        selectedAreaId = state.selectedAreaId,
                        focusSaver = focusSaver,
                        onSelectArea = onSelectArea,
                        onFocusChange = { categoriesHaveFocus = it },
                        recommendedAreas = state.recommendedAreas,
                        recommendedAreasLoading = state.recommendedAreasLoading,
                        recommendedAreasError = state.recommendedAreasError,
                        onRetryRecommended = onReloadRecommendedAreas,
                    )
                }
                item(key = "live_feed_heading", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = state.areaList.firstOrNull { it.id == state.selectedParentAreaId }?.name ?: "推荐直播",
                        modifier = Modifier.height(30.dp),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
                itemsIndexed(state.recommendItems, key = { _, room -> "rec_${room.roomId}" }) { _, room ->
                    LiveRoomCard(
                        modifier = Modifier.focusSaverItem(focusSaver, "live_rec_${room.roomId}"),
                        data = room,
                        onClick = { onRoomClick(room) },
                    )
                }
                item(key = "live_feed_footer", span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ListFooterTip(
                            isLoading = state.recommendLoading,
                            isError = state.recommendError,
                            hasMore = state.recommendHasMore,
                            itemsIsEmpty = state.recommendItems.isEmpty(),
                        )
                        if (!state.recommendLoading && (state.recommendError || state.recommendItems.isEmpty())) {
                            if (!state.recommendError) Text("暂无直播")
                            BiliButton(
                                onClick = onReloadFeed,
                            ) { Text(if (state.recommendError) "重试" else "刷新") }
                        }
                    }
                }
            }
        }
    }
}

// ── 我的关注 Section ──────────────────────────────────────────────────

/**
 * "我的关注"标题行：标题 + "更多>"按钮。
 * 卡片列表直接放在外层 4 列网格中，不在此组件内。
 */
@Composable
private fun FollowHeader(
    focusRequester: FocusRequester,
    focusSaver: FocusSaver,
    onMoreClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "我的关注",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.width(12.dp))
        Surface(
            modifier =
                Modifier
                    .focusRequester(focusRequester)
                    .focusSaverItem(focusSaver, "live_follow_more")
                    .touchClickable(onClick = onMoreClick),
            onClick = onMoreClick,
            shape = ClickableSurfaceDefaults.shape(shape = MaterialTheme.shapes.small),
            colors =
                ClickableSurfaceDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "更多",
                    style = MaterialTheme.typography.labelMedium,
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                    contentDescription = null,
                    modifier = Modifier.height(12.dp),
                )
            }
        }
    }
}
