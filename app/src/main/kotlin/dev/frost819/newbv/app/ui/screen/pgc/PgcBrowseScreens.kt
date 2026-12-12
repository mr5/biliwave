package dev.frost819.newbv.app.ui.screen.pgc

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.LoadingTip
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.design.BiliButton
import dev.frost819.newbv.app.ui.component.design.BiliChoiceChip
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.component.settings.SettingsMenuSelectItem
import dev.frost819.newbv.app.ui.component.settings.SettingsOptionsDialog
import dev.frost819.newbv.app.ui.component.videocard.SeasonCard
import dev.frost819.newbv.app.ui.component.videocard.SeasonCardData
import dev.frost819.newbv.app.ui.navigation.PgcFeatureRoute
import dev.frost819.newbv.app.ui.navigation.PgcIndexRoute
import dev.frost819.newbv.app.ui.navigation.PgcRankRoute
import dev.frost819.newbv.app.viewmodel.pgc.PgcIndexField
import dev.frost819.newbv.app.viewmodel.pgc.PgcIndexUiState
import dev.frost819.newbv.app.viewmodel.pgc.PgcIndexViewModel
import dev.frost819.newbv.app.viewmodel.pgc.PgcUiState
import dev.frost819.newbv.app.viewmodel.pgc.PgcViewModel
import dev.frost819.newbv.app.viewmodel.pgc.displayName
import dev.frost819.newbv.biliapi.entity.pgc.PgcItem
import dev.frost819.newbv.biliapi.entity.pgc.PgcType
import dev.frost819.newbv.biliapi.entity.pgc.index.PgcIndexParam
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

/** 注册独立可返回的 PGC 索引与 Feed 排行路由，不把详情嵌入主导航内存状态。 */
fun NavGraphBuilder.pgcBrowseScreens(navController: NavController) {
    pgcTimelineScreen(navController)
    composable<PgcIndexRoute> { entry ->
        val route = entry.toRoute<PgcIndexRoute>()
        val viewModel: PgcIndexViewModel = hiltViewModel()
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        LaunchedEffect(route.type) { viewModel.load(pgcTypeFromRoute(route.type)) }
        PgcIndexContent(
            state = state,
            onBack = { navController.popBackStack() },
            onTypeChange = { navController.navigatePgcIndexType(it) },
            onFilterChange = viewModel::select,
            onRefresh = viewModel::refresh,
            onLoadMore = viewModel::loadMore,
            onItemClick = { navController.navigate(PgcFeatureRoute(seasonId = it.seasonId.toLong())) },
        )
    }
    composable<PgcRankRoute> { entry ->
        val type = pgcTypeFromRoute(entry.toRoute<PgcRankRoute>().type)
        val viewModel: PgcViewModel = hiltViewModel()
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        LaunchedEffect(type) { viewModel.switchType(type) }
        PgcRankContent(
            state = if (state.type == type) state else PgcUiState(type = type, loading = true),
            onBack = { navController.popBackStack() },
            onRefresh = viewModel::refresh,
            onLoadMore = viewModel::loadMore,
            onItemClick = { navController.navigate(PgcFeatureRoute(seasonId = it.seasonId.toLong())) },
        )
    }
}

/** 切分区同步替换类型安全路由，详情返回时不会再从旧路由重置当前筛选。 */
internal fun NavController.navigatePgcIndexType(type: PgcType) {
    navigate(PgcIndexRoute(type.name)) {
        popUpTo<PgcIndexRoute> { inclusive = true }
        launchSingleTop = true
    }
}

internal fun pgcTypeFromRoute(value: String): PgcType =
    PgcType.entries.firstOrNull { it.name == value } ?: PgcType.Anime

/** 六分区完整筛选索引；空态与错误时仍保留全部当前分区支持的筛选入口。 */
@Composable
internal fun PgcIndexContent(
    state: PgcIndexUiState,
    onBack: () -> Unit,
    onTypeChange: (PgcType) -> Unit,
    onFilterChange: (PgcIndexParam) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onItemClick: (PgcItem) -> Unit,
) {
    val focusSaver = rememberFocusSaver()
    var activeFilter by remember { mutableStateOf<PgcIndexField?>(null) }
    val rows = state.filters.rows(state.type)
    val activeRow = rows.firstOrNull { it.field == activeFilter }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(28.dp)) {
        PgcBrowseHeader("找影片 · ${pgcTypeName(state.type)}", focusSaver, onBack, onRefresh)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
            items(PgcType.entries, key = { it.name }) { type ->
                PgcBrowseAction(
                    title = pgcTypeName(type),
                    focusSaver = focusSaver,
                    focusKey = "pgc_type_${type.name}",
                    onClick = { if (type == state.type) onRefresh() else onTypeChange(type) },
                    selected = type == state.type,
                )
            }
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(
                modifier = Modifier.width(210.dp).verticalScroll(rememberScrollState()).padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rows.forEach { row ->
                    PgcBrowseAction(
                        title = "${row.field.title}：${row.current.displayName()}",
                        focusSaver = focusSaver,
                        focusKey = "pgc_filter_${row.field.name}",
                        onClick = { activeFilter = row.field },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Box(Modifier.weight(1f)) {
                PgcIndexResults(state, focusSaver, onLoadMore, onItemClick)
            }
        }
    }
    if (activeRow != null) {
        SettingsOptionsDialog(initialFocusKey = activeRow.current.displayName(), onDismiss = { activeFilter = null }) {
            activeRow.options.forEach { option ->
                SettingsMenuSelectItem(
                    text = option.displayName(),
                    selected = option == activeRow.current,
                    onClick = {
                        onFilterChange(option)
                        activeFilter = null
                    },
                )
            }
        }
    } else {
        PgcRestoreFocus(focusSaver)
    }
}

@Composable
private fun PgcIndexResults(
    state: PgcIndexUiState,
    focusSaver: FocusSaver,
    onLoadMore: () -> Unit,
    onItemClick: (PgcItem) -> Unit,
) {
    val savedId = focusSaver.savedKeyValue().removePrefix("pgc_index_season_").toIntOrNull()
    val initialIndex = state.items.indexOfFirst { it.seasonId == savedId }.coerceAtLeast(0)
    val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = initialIndex)
    LaunchedEffect(gridState, state.items.size, state.loading, state.error, state.page.hasNext) {
        snapshotFlow {
            gridState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index ?: -1
        }.distinctUntilChanged()
            .collect { last ->
                val canLoad = !state.loading && !state.error && state.page.hasNext
                val nearEnd = state.items.isNotEmpty() && last >= state.items.size - 6
                if (canLoad && nearEnd) {
                    onLoadMore()
                }
            }
    }
    TvLazyVerticalGrid(
        modifier = Modifier.fillMaxSize(),
        state = gridState,
        columns = GridCells.Fixed(4),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(8.dp),
    ) {
        items(state.items, key = { it.seasonId }) { item ->
            PgcBrowseCard(item, focusSaver, "pgc_index_season_${item.seasonId}", onItemClick)
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            PgcBrowseStatus(
                loading = state.loading,
                error = state.error,
                empty = state.loaded && state.items.isEmpty(),
                hasMore = state.page.hasNext,
                focusSaver = focusSaver,
                onLoadMore = onLoadMore,
            )
        }
    }
}

/** Feed 原样返回的榜单分组与排序；没有返回榜单时给出真实空态和继续加载 / 重试。 */
@Composable
internal fun PgcRankContent(
    state: PgcUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onItemClick: (PgcItem) -> Unit,
) {
    val focusSaver = rememberFocusSaver()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(28.dp)) {
        PgcBrowseHeader("${pgcTypeName(state.type)}排行榜", focusSaver, onBack, onRefresh)
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(22.dp),
            contentPadding = PaddingValues(vertical = 20.dp),
        ) {
            items(state.ranks.withIndex().toList(), key = { "${it.index}_${it.value.title}" }) { (groupIndex, group) ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(group.title, fontSize = 21.sp, fontWeight = FontWeight.Medium)
                    if (group.subTitle.isNotBlank()) {
                        Text(group.subTitle, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (group.items.isEmpty()) Text("该榜单暂无内容", fontSize = 14.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp), contentPadding = PaddingValues(8.dp)) {
                        itemsIndexed(group.items, key = { _, item -> item.seasonId }) { index, item ->
                            Column(Modifier.width(145.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = (index + 1).toString().padStart(2, '0'),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 24.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                PgcBrowseCard(
                                    item,
                                    focusSaver,
                                    "pgc_rank_${groupIndex}_season_${item.seasonId}",
                                    onItemClick,
                                )
                            }
                        }
                    }
                }
            }
            item {
                PgcBrowseStatus(
                    loading = state.loading,
                    error = state.error,
                    empty = !state.loading && state.ranks.isEmpty(),
                    hasMore = state.hasMore,
                    focusSaver = focusSaver,
                    onLoadMore = onLoadMore,
                    emptyMessage = "当前分区未返回排行榜",
                )
            }
        }
    }
    PgcRestoreFocus(focusSaver)
}

@Composable
internal fun PgcBrowseAction(
    title: String,
    focusSaver: FocusSaver,
    focusKey: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    icon: ImageVector? = null,
) {
    val target = modifier.focusSaverItem(focusSaver, focusKey)
    if (selected != null) {
        BiliChoiceChip(selected = selected, onClick = onClick, modifier = target) { Text(title) }
    } else {
        BiliButton(onClick = onClick, modifier = target) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(title)
        }
    }
}

@Composable
internal fun PgcBrowseHeader(
    title: String,
    focusSaver: FocusSaver,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        PgcBrowseAction("返回", focusSaver, "pgc_back", onBack, icon = TvIcons.Back)
        Text(title, modifier = Modifier.weight(1f), fontSize = 25.sp, fontWeight = FontWeight.Bold)
        PgcBrowseAction("刷新", focusSaver, "pgc_refresh", onRefresh)
    }
}

@Composable
internal fun PgcBrowseCard(
    item: PgcItem,
    focusSaver: FocusSaver,
    focusKey: String,
    onItemClick: (PgcItem) -> Unit,
) {
    SeasonCard(
        data = SeasonCardData(item.seasonId, item.title, item.subTitle, item.cover, item.rating),
        modifier = Modifier.focusSaverItem(focusSaver, focusKey),
        onClick = { if (item.seasonId > 0) onItemClick(item) },
    )
}

@Composable
internal fun PgcBrowseStatus(
    loading: Boolean,
    error: Boolean,
    empty: Boolean,
    hasMore: Boolean,
    focusSaver: FocusSaver,
    onLoadMore: () -> Unit,
    emptyMessage: String = "没有符合筛选条件的内容",
) {
    Column(
        Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when {
            loading -> LoadingTip()
            error -> Text("加载失败，请重试")
            empty -> Text(emptyMessage)
            !hasMore -> Text("已显示全部内容", fontSize = 12.sp)
        }
        if (!loading && (error || hasMore)) {
            PgcBrowseAction(if (error) "重试" else "加载更多", focusSaver, "pgc_load_more", onLoadMore)
        }
    }
}

/** 独立窗口关闭与返回详情后，只恢复一次已记录焦点；逐帧等待实际窗口和节点就绪。 */
@Composable
internal fun PgcRestoreFocus(
    focusSaver: FocusSaver,
    validKeys: Set<String>? = null,
) {
    val window = LocalWindowInfo.current
    val savedKey = remember(focusSaver) { focusSaver.savedKeyValue().ifBlank { "pgc_back" } }
    val target = savedKey.takeIf { validKeys == null || it in validKeys } ?: "pgc_back"
    var restored by remember(focusSaver) { mutableStateOf(false) }
    LaunchedEffect(focusSaver, target) {
        if (restored) return@LaunchedEffect
        snapshotFlow { window.isWindowFocused }.first { it }
        while (true) {
            if (window.isWindowFocused &&
                runCatching { focusSaver.focusRequesterFor(target).requestFocus() }.getOrDefault(false)
            ) {
                restored = true
                break
            }
            withFrameNanos { }
        }
    }
}

internal fun pgcTypeName(type: PgcType): String =
    when (type) {
        PgcType.Anime -> "番剧"
        PgcType.GuoChuang -> "国创"
        PgcType.Movie -> "电影"
        PgcType.Documentary -> "纪录片"
        PgcType.Tv -> "电视剧"
        PgcType.Variety -> "综艺"
    }
