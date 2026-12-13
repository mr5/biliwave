package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.ListFooterTip
import dev.frost819.newbv.app.ui.component.RegisterRootBackToTop
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCard
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.util.ToastUtils
import dev.frost819.newbv.app.util.formatHourMinSec
import dev.frost819.newbv.app.viewmodel.personal.PersonalUiEffect
import dev.frost819.newbv.app.viewmodel.personal.PersonalViewModel
import dev.frost819.newbv.data.datastore.LeftNaviItem

/**
 * 稍后再看页面。
 *
 * 按观看状态分为"未看完"和"已看完"两组，在个人侧栏右侧以 3 列网格展示。
 * 使用 [mutableStateListOf] 原地增删，删除项后 Compose 自动保持焦点到同位置下一项。
 *
 * @param viewModel 个人页 ViewModel。
 * @param navController 导航控制器。
 * @param focusSaver 焦点恢复器（由 MainScreen 共享传入）。
 */
@Composable
fun ToViewScreen(
    modifier: Modifier = Modifier,
    viewModel: PersonalViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    RegisterRootBackToTop(
        owner = LeftNaviItem.Personal,
        contentKey = "toView",
        canScrollBack = { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 },
    ) { gridState.scrollToItem(0) }
    val context = LocalContext.current

    val (unwatched, watched) =
        remember(viewModel.toViewItems.toList()) {
            viewModel.toViewItems.distinctBy { it.toViewKey() }.partition { it.progress != -1 }
        }
    val keys =
        remember(unwatched, watched) {
            buildList<String?> {
                if (unwatched.isNotEmpty()) add(null)
                unwatched.forEach { add(it.toViewKey()) }
                if (watched.isNotEmpty()) add(null)
                watched.forEach { add(it.toViewKey()) }
            }
        }

    RestorePersonalGrid(gridState, focusSaver, keys, state.ownerUid)

    LaunchedEffect(Unit) {
        viewModel.effect.collect { effect ->
            when (effect) {
                is PersonalUiEffect.ShowToast -> {
                    ToastUtils.show(context, effect.message)
                }
            }
        }
    }

    if (viewModel.toViewItems.isEmpty() && !state.toViewLoading && !state.toViewError) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            androidx.tv.material3.Text(
                text = "没有稍后再看的视频",
                color = androidx.tv.material3.MaterialTheme.colorScheme.onSurface,
            )
        }
        return
    }

    TvLazyVerticalGrid(
        modifier = modifier,
        state = gridState,
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(start = 30.dp, top = 16.dp, end = 40.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(33.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        if (unwatched.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "unwatched_header") {
                SectionHeader(title = "未看完 (${unwatched.size})")
            }
            items(items = unwatched, key = { it.toViewKey() }) { item ->
                val cardData =
                    remember(item) {
                        val durationMs = item.duration * 1000L
                        val progressRatio =
                            if (item.duration > 0) {
                                item.progress.toFloat() / item.duration.toFloat()
                            } else {
                                null
                            }
                        val timeString =
                            if (item.progress > 0 && item.duration > 0) {
                                "${(item.progress * 1000L).formatHourMinSec()} / ${durationMs.formatHourMinSec()}"
                            } else {
                                durationMs.formatHourMinSec()
                            }
                        VideoCardData(
                            avid = item.oid,
                            bvid = item.bvid,
                            cid = item.cid,
                            epid = item.epid,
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
                SmallVideoCard(
                    modifier = Modifier.focusSaverItem(focusSaver, item.toViewKey()),
                    data = cardData,
                    onClick = {
                        navController.navigateFromVideoCard(cardData)
                    },
                    onGoToDetailPage = {
                        navController.navigateFromVideoCard(cardData, forceDetail = true)
                    },
                    onRemoveWatchLater = {
                        viewModel.delToView(aid = item.oid)
                    },
                    onGoToUpPage =
                        item.mid?.let { mid ->
                            { navController.navigate(UserSpaceRoute(mid = mid, name = item.author)) }
                        },
                )
            }
        }

        if (watched.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "watched_header") {
                SectionHeader(title = "已看完 (${watched.size})")
            }
            items(items = watched, key = { it.toViewKey() }) { item ->
                val cardData =
                    remember(item) {
                        val durationMs = item.duration * 1000L
                        VideoCardData(
                            avid = item.oid,
                            bvid = item.bvid,
                            cid = item.cid,
                            epid = item.epid,
                            title = item.title,
                            cover = item.cover,
                            playString = "",
                            danmakuString = "",
                            timeString = "已看完 / ${durationMs.formatHourMinSec()}",
                            upName = item.author,
                            upMid = item.mid,
                            upAvatar = item.authorAvatar,
                            progress = 1f,
                        )
                    }
                SmallVideoCard(
                    modifier = Modifier.focusSaverItem(focusSaver, item.toViewKey()),
                    data = cardData,
                    onClick = {
                        navController.navigateFromVideoCard(cardData)
                    },
                    onGoToDetailPage = {
                        navController.navigateFromVideoCard(cardData, forceDetail = true)
                    },
                    onRemoveWatchLater = {
                        viewModel.delToView(aid = item.oid)
                    },
                    onGoToUpPage =
                        item.mid?.let { mid ->
                            { navController.navigate(UserSpaceRoute(mid = mid, name = item.author)) }
                        },
                )
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            ListFooterTip(
                isLoading = state.toViewLoading,
                isError = state.toViewError,
                hasMore = false,
                itemsIsEmpty = viewModel.toViewItems.isEmpty(),
            )
        }
    }
}

/**
 * 分区标题。
 */
@Composable
private fun SectionHeader(title: String) {
    androidx.tv.material3.Text(
        text = title,
        style = androidx.tv.material3.MaterialTheme.typography.titleMedium,
        color = androidx.tv.material3.MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    )
}
