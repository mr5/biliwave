package dev.frost819.newbv.app.ui.screen.user

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.remote.RegisterAppRemoteWindow
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.viewmodel.user.UserSpaceUiState
import dev.frost819.newbv.biliapi.entity.user.SpaceCollection
import dev.frost819.newbv.biliapi.entity.user.SpaceCollectionKind
import dev.frost819.newbv.biliapi.entity.user.SpaceVideoOrder
import kotlinx.coroutines.flow.distinctUntilChanged

/** 只展示空间投稿接口真实支持的两种排序；取消后恢复原来的排序按钮焦点。 */
@Composable
internal fun UserSpaceSortDialog(
    selected: SpaceVideoOrder,
    onDismiss: () -> Unit,
    onSelect: (SpaceVideoOrder) -> Unit,
) {
    val saver = rememberFocusSaver()
    val focus = remember { UserSpaceFocusState("") }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        RegisterAppRemoteWindow(onBack = onDismiss)
        UserSpaceRestoreFocus(saver, focus, null, "user_space_order_${selected.name}")
        Column(
            Modifier
                .width(
                    380.dp,
                ).clip(
                    RoundedCornerShape(20.dp),
                ).background(Color(0xFF282C2E))
                .padding(28.dp)
                .testTag("user_space_sort_dialog"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("视频排序", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            SpaceVideoOrder.entries.forEach { order ->
                UserSpaceAction(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .userSpaceFocusItem(
                                saver,
                                "user_space_order_${order.name}",
                                focus,
                            ).testTag("user_space_order_${order.name}"),
                    onClick = { onSelect(order) },
                    selected = selected == order,
                    padding = PaddingValues(14.dp),
                ) {
                    Text(
                        if (order == SpaceVideoOrder.PubDate) "最新发布" else "最多播放",
                        modifier = Modifier.testTag("user_space_order_${order.name}_label"),
                        fontSize = 17.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 真正分页的作者合集与系列目录；空态、重试和关闭均可通过遥控操作。 */
@Composable
internal fun UserSpaceCollectionsDialog(
    state: UserSpaceUiState,
    onDismiss: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onSelect: (SpaceCollection) -> Unit,
) {
    val saver = rememberFocusSaver()
    val focus = remember { UserSpaceFocusState("") }
    val grid = rememberLazyGridState()
    val collections = remember(state.collections) { state.collections.filter { it.id > 0 }.distinctBy { it.key } }
    val target =
        when {
            collections.isNotEmpty() -> "user_space_collection_${collections.first().key}"
            state.collectionsError -> "user_space_collections_retry"
            else -> "user_space_collections_close"
        }
    LaunchedEffect(grid, collections.size, state.collectionsLoading, state.collectionsError, state.collectionsHasMore) {
        if (state.collectionsLoading ||
            state.collectionsError ||
            !state.collectionsHasMore ||
            collections.isEmpty()
        ) {
            return@LaunchedEffect
        }
        snapshotFlow {
            grid.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index ?: -1
        }.distinctUntilChanged()
            .collect { if (it >= collections.size - 4) onLoadMore() }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        RegisterAppRemoteWindow(onBack = onDismiss)
        UserSpaceRestoreFocus(saver, focus, null, target)
        Column(
            Modifier
                .width(
                    740.dp,
                ).height(
                    440.dp,
                ).clip(
                    RoundedCornerShape(20.dp),
                ).background(Color(0xFF24292B))
                .padding(24.dp)
                .testTag("user_space_collections_dialog"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("合集与系列", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                UserSpaceAction(
                    modifier =
                        Modifier
                            .size(42.dp)
                            .userSpaceFocusItem(
                                saver,
                                "user_space_collections_close",
                                focus,
                            ).testTag("user_space_collections_close"),
                    onClick = onDismiss,
                    padding = PaddingValues(10.dp),
                ) {
                    Icon(
                        TvIcons.Close,
                        contentDescription = "关闭合集",
                        modifier = Modifier.size(20.dp).testTag("user_space_collections_close_icon"),
                    )
                }
            }
            when {
                collections.isEmpty() && state.collectionsLoading ->
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            Modifier.testTag("user_space_collections_loading"),
                            color = Color.White,
                        )
                    }
                collections.isEmpty() && state.collectionsError ->
                    Column(
                        Modifier.fillMaxWidth().weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                    ) {
                        Text("合集加载失败", fontSize = 18.sp)
                        UserSpaceAction(
                            modifier =
                                Modifier
                                    .userSpaceFocusItem(
                                        saver,
                                        "user_space_collections_retry",
                                        focus,
                                    ).testTag("user_space_collections_retry"),
                            onClick = onRetry,
                        ) { Text("重试", fontSize = 15.sp) }
                    }
                collections.isEmpty() ->
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text("这位 UP 主还没有合集或系列", fontSize = 17.sp, color = Color.White.copy(alpha = 0.6f))
                    }
                else ->
                    TvLazyVerticalGrid(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        state = grid,
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(5.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(collections, key = { it.key }) { collection ->
                            UserSpaceAction(
                                modifier =
                                    Modifier
                                        .userSpaceFocusItem(
                                            saver,
                                            "user_space_collection_${collection.key}",
                                            focus,
                                        ).testTag("user_space_collection_${collection.key}"),
                                onClick = { onSelect(collection) },
                                padding = PaddingValues(8.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Column(
                                    modifier = Modifier.testTag("user_space_collection_${collection.key}_content"),
                                    verticalArrangement = Arrangement.spacedBy(7.dp),
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(
                                                1.625f,
                                            ).clip(RoundedCornerShape(6.dp))
                                            .background(Color.Black.copy(alpha = 0.2f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (collection.cover.isBlank()) {
                                            Icon(
                                                TvIcons.Subscriptions,
                                                contentDescription = null,
                                                modifier = Modifier.size(32.dp),
                                            )
                                        } else {
                                            AsyncImage(
                                                model = collection.cover,
                                                contentDescription = null,
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop,
                                            )
                                        }
                                    }
                                    Text(
                                        collection.title,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val kindLabel = if (collection.kind == SpaceCollectionKind.Season) "合集" else "系列"
                                    Text(
                                        "$kindLabel · ${collection.count} 个视频",
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                        }
                    }
            }
            if (collections.isNotEmpty() && state.collectionsError) {
                UserSpaceAction(
                    modifier =
                        Modifier
                            .align(
                                Alignment.CenterHorizontally,
                            ).userSpaceFocusItem(
                                saver,
                                "user_space_collections_retry",
                                focus,
                            ).testTag("user_space_collections_retry"),
                    onClick = onLoadMore,
                ) { Text("加载更多失败，重试", fontSize = 13.sp) }
            } else if (collections.isNotEmpty() && state.collectionsLoading) {
                Text(
                    "正在加载更多",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}
