package dev.frost819.newbv.app.ui.screen.user

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCard
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.FollowRoute
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.util.formatHourMinSec
import dev.frost819.newbv.app.util.toWanString
import dev.frost819.newbv.app.viewmodel.common.CollectWatchLaterEffects
import dev.frost819.newbv.app.viewmodel.common.WatchLaterViewModel
import dev.frost819.newbv.app.viewmodel.user.UserSpaceUiState
import dev.frost819.newbv.app.viewmodel.user.UserSpaceViewModel
import dev.frost819.newbv.biliapi.entity.user.SpaceCollection
import dev.frost819.newbv.biliapi.entity.user.SpaceVideoOrder
import kotlinx.coroutines.flow.distinctUntilChanged

/** 注册独立作者空间路由，显示真实资料、分类投稿和合集，保留详情返回时的视频焦点。 */
fun NavGraphBuilder.userSpaceScreen(navController: NavController) {
    composable<UserSpaceRoute> { entry ->
        val route = entry.toRoute<UserSpaceRoute>()
        val viewModel: UserSpaceViewModel = hiltViewModel()
        val watchLater: WatchLaterViewModel = hiltViewModel()
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        LaunchedEffect(route.mid) { viewModel.init(route.mid, route.name.orEmpty(), route.face) }
        CollectWatchLaterEffects(watchLater)
        UserSpaceContent(
            state = state,
            focusSaver = rememberFocusSaver(),
            onRefresh = { viewModel.refresh(route.mid) },
            onRetryProfile = viewModel::retryProfile,
            onLoadMore = { viewModel.loadVideos(route.mid) },
            onSelectOrder = viewModel::selectOrder,
            onSelectCategory = viewModel::selectCategory,
            onLoadCollections = viewModel::loadCollections,
            onLoadMoreCollections = viewModel::loadMoreCollections,
            onSelectCollection = viewModel::selectCollection,
            onShowAllVideos = viewModel::showAllVideos,
            onFollowingClick = { navController.navigate(FollowRoute(mid = route.mid)) },
            onVideoClick = { navController.navigateFromVideoCard(it) },
            onVideoDetail = { navController.navigateFromVideoCard(it, forceDetail = true) },
            onAddWatchLater = { watchLater.addToView(aid = it) },
        )
    }
}

/** 作者空间内容；所有筛选和合集操作均回到真实数据源，不创建静态占位页面。 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun UserSpaceContent(
    state: UserSpaceUiState,
    focusSaver: FocusSaver,
    onRefresh: () -> Unit,
    onRetryProfile: () -> Unit,
    onLoadMore: () -> Unit,
    onSelectOrder: (SpaceVideoOrder) -> Unit,
    onSelectCategory: (Int) -> Unit,
    onLoadCollections: () -> Unit,
    onLoadMoreCollections: () -> Unit,
    onSelectCollection: (SpaceCollection) -> Unit,
    onShowAllVideos: () -> Unit,
    onFollowingClick: () -> Unit,
    onVideoClick: (VideoCardData) -> Unit,
    onVideoDetail: (VideoCardData) -> Unit,
    onAddWatchLater: (Long) -> Unit,
) {
    // Cheers author pages use a dark material regardless of the Android system theme.
    // Inherit the current typography/shapes so private fonts, density and motion preferences remain intact.
    MaterialTheme(colorScheme = darkColorScheme(background = Color(0xFF1D1D1B), onSurface = Color.White)) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            val grid = rememberLazyGridState()
            val bringIntoView =
                remember {
                    object : BringIntoViewSpec {
                        override fun calculateScrollDistance(
                            offset: Float,
                            size: Float,
                            containerSize: Float,
                        ): Float =
                            // Keep the complete reference header visible while its categories and actions already fit.
                            if (offset >= 0f && offset + size <= containerSize) 0f else offset - containerSize * 0.3f
                    }
                }
            val focus = remember(focusSaver) { UserSpaceFocusState(focusSaver.savedKeyValue()) }
            var dialog by rememberSaveable(state.mid) { mutableStateOf<String?>(null) }
            var requestedFocus by remember { mutableStateOf<String?>(null) }
            var focusEpoch by remember { mutableStateOf(0) }
            val videos =
                remember(state.videos) {
                    state.videos.filter { it.aid > 0 || it.bvid.isNotBlank() }.distinctBy {
                        userSpaceVideoKey(
                            it.aid,
                            it.bvid,
                        )
                    }
                }
            val source = "${state.mid}:${state.selectedTid}:${state.order}:${state.selectedCollection?.key}"
            val controls =
                buildSet {
                    add("user_space_collections")
                    if (state.following != null) add("user_space_following")
                    if (state.profileError || state.categoriesError) add("user_space_profile_retry")
                    if (state.selectedCollection == null) {
                        add("user_space_sort")
                        add("user_space_category_0")
                        state.categories.forEach { add("user_space_category_${it.tid}") }
                    } else {
                        add("user_space_collection_exit")
                    }
                    if (state.error) add("user_space_video_retry")
                }
            val defaultKey =
                if (state.selectedCollection ==
                    null
                ) {
                    "user_space_category_${state.selectedTid}"
                } else {
                    "user_space_collection_exit"
                }
            val target =
                requestedFocus?.takeIf { it in controls } ?: focus.initialKey.takeIf {
                    it in controls || videos.any { video -> userSpaceVideoKey(video.aid, video.bvid) == it }
                } ?: defaultKey
            val videoIndex = videos.indexOfFirst { userSpaceVideoKey(it.aid, it.bvid) == target }
            UserSpaceRestoreFocus(
                saver = focusSaver,
                focus = focus,
                grid = grid,
                target = target,
                gridIndex =
                    when {
                        videoIndex >= 0 -> videoIndex + 1
                        target == "user_space_video_retry" -> videos.size + 1
                        else -> 0
                    },
                enabled = dialog == null,
                epoch = focusEpoch,
                fallback =
                    if (videoIndex >= 0) {
                        (videos.getOrNull(videoIndex + 1) ?: videos.getOrNull(videoIndex - 1))
                            ?.let { userSpaceVideoKey(it.aid, it.bvid) }
                    } else {
                        defaultKey
                    },
            )
            val restoreControl: (String) -> Unit = { key ->
                requestedFocus = key
                focusEpoch++
            }
            val showAll = {
                restoreControl("user_space_category_${state.selectedTid}")
                onShowAllVideos()
            }
            BackHandler(enabled = state.selectedCollection != null && dialog == null, onBack = showAll)
            LaunchedEffect(grid, source, state.loading, state.error, state.hasMore, videos.size) {
                if (state.loading || state.error || !state.hasMore || videos.isEmpty()) return@LaunchedEffect
                snapshotFlow {
                    grid.layoutInfo.visibleItemsInfo
                        .lastOrNull()
                        ?.index ?: -1
                }.distinctUntilChanged()
                    .collect { last -> if (last >= videos.size - 8) onLoadMore() }
            }
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .testTag("user_space_screen")
                    .background(
                        Brush.radialGradient(
                            listOf(Color(0xFF233238), MaterialTheme.colorScheme.background, Color(0xFF1B1B19)),
                            radius = 1600f,
                        ),
                    ).onKeyEvent {
                        if (it.key == Key.Menu && it.type == KeyEventType.KeyUp) {
                            onRefresh()
                            true
                        } else {
                            false
                        }
                    },
            ) {
                val viewportWidth = maxWidth
                CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoView) {
                    LazyVerticalGrid(
                        modifier = Modifier.fillMaxSize().testTag("user_space_grid"),
                        state = grid,
                        columns = GridCells.Fixed(4),
                        contentPadding = PaddingValues(start = 40.dp, end = 40.dp, bottom = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(33.dp),
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        item(key = "author_header", span = { GridItemSpan(maxLineSpan) }) {
                            UserSpaceHeader(
                                state = state,
                                viewportWidth = viewportWidth,
                                focusSaver = focusSaver,
                                focus = focus,
                                onFollowingClick = onFollowingClick,
                                onRetryProfile = onRetryProfile,
                                onSelectCategory = { tid ->
                                    restoreControl("user_space_category_$tid")
                                    onSelectCategory(tid)
                                },
                                onShowAllVideos = showAll,
                                onOpenCollections = {
                                    dialog = "collections"
                                    onLoadCollections()
                                },
                                onOpenSort = { dialog = "sort" },
                            )
                        }
                        itemsIndexed(videos, key = {
                            _,
                            video,
                            ->
                            userSpaceVideoKey(video.aid, video.bvid)
                        }) { index, video ->
                            val card =
                                remember(video, state.mid, state.face, state.name) {
                                    VideoCardData(
                                        avid = video.aid,
                                        bvid = video.bvid,
                                        title = video.title,
                                        cover = video.cover,
                                        playString = video.play.takeIf { it != -1 }.toWanString(),
                                        danmakuString = video.danmaku.takeIf { it != -1 }.toWanString(),
                                        timeString = (video.duration * 1000L).formatHourMinSec(),
                                        upName = video.author.ifBlank { state.name },
                                        upMid = state.mid,
                                        upAvatar = state.face,
                                        pubTime = video.pubTime,
                                        progress = (video.playbackPosition / 100f).takeIf { it > 0f },
                                    )
                                }
                            SmallVideoCard(
                                modifier =
                                    Modifier
                                        .padding(top = if (index < 4) 20.dp else 27.dp)
                                        .userSpaceFocusItem(
                                            focusSaver,
                                            userSpaceVideoKey(video.aid, video.bvid),
                                            focus,
                                        ).testTag(userSpaceVideoKey(video.aid, video.bvid)),
                                data = card,
                                showCreatorAvatar = false,
                                showDanmakuCount = false,
                                onClick = { onVideoClick(card) },
                                onGoToDetailPage = { onVideoDetail(card) },
                                onAddWatchLater = if (video.aid > 0) ({ onAddWatchLater(video.aid) }) else null,
                            )
                        }
                        item(key = "author_footer", span = { GridItemSpan(maxLineSpan) }) {
                            if (videos.isEmpty() && state.loading) {
                                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(
                                        Modifier.testTag("user_space_loading"),
                                        color = Color.White,
                                    )
                                }
                            } else if (state.error) {
                                Column(
                                    Modifier.fillMaxWidth().padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text("视频加载失败", fontSize = 17.sp)
                                    UserSpaceAction(
                                        modifier =
                                            Modifier
                                                .userSpaceFocusItem(
                                                    focusSaver,
                                                    "user_space_video_retry",
                                                    focus,
                                                ).testTag("user_space_video_retry"),
                                        onClick = onLoadMore,
                                    ) { Text("重试", fontSize = 14.sp) }
                                }
                            } else if (videos.isEmpty()) {
                                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        if (state.selectedCollection ==
                                            null
                                        ) {
                                            "暂无投稿视频"
                                        } else {
                                            "这个合集暂无视频"
                                        },
                                        fontSize = 17.sp,
                                        color = Color.White.copy(alpha = 0.6f),
                                    )
                                }
                            } else {
                                ListFooterTip(state.loading, state.error, state.hasMore, false)
                            }
                        }
                    }
                }
            }
            when (dialog) {
                "sort" ->
                    UserSpaceSortDialog(
                        selected = state.order,
                        onDismiss = {
                            dialog = null
                            restoreControl("user_space_sort")
                        },
                        onSelect = {
                            dialog = null
                            restoreControl("user_space_sort")
                            onSelectOrder(it)
                        },
                    )
                "collections" ->
                    UserSpaceCollectionsDialog(
                        state = state,
                        onDismiss = {
                            dialog = null
                            restoreControl("user_space_collections")
                        },
                        onLoadMore = onLoadMoreCollections,
                        onRetry = onLoadCollections,
                        onSelect = {
                            dialog = null
                            restoreControl("user_space_collection_exit")
                            onSelectCollection(it)
                        },
                    )
            }
        }
    }
}

/** 稳定的视频焦点 key，不随分类分页中的位置变化。 */
internal fun userSpaceVideoKey(
    aid: Long,
    bvid: String = "",
): String = if (aid > 0) "user_space_video_$aid" else "user_space_video_bv_$bvid"
