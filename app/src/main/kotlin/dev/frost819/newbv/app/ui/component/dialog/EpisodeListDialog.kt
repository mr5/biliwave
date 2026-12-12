package dev.frost819.newbv.app.ui.component.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.design.BiliChoiceChip
import dev.frost819.newbv.app.ui.component.design.BiliControlDefaults
import dev.frost819.newbv.app.ui.component.design.BiliDialogSurface
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.BiliWaveDesign

/**
 * 分 P / 分集通用按钮。
 *
 * 文字按钮样式，无封面，可在底部叠加播放进度条。
 *
 * @param title 按钮标题。
 * @param duration 总时长（秒），用于计算进度条比例。
 * @param played 已播放时长（秒），0 表示无进度；传负数表示已看完（进度条拉满）。
 * @param isCurrent 是否为当前正在播放的项。
 * @param onClick 点击回调。
 * @param modifier 外部修饰符。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EpisodeListButton(
    title: String,
    duration: Int,
    played: Int,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        scale = BiliControlDefaults.focusScale(),
        // 不要在外层用 .clip()：它会裁剪掉 Surface 内部的聚焦放大，导致没有漂浮效果
        modifier =
            modifier
                .width(200.dp)
                .height(64.dp)
                .touchClickable(onClick = onClick),
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(BiliWaveDesign.RowRadius)),
        colors = BiliControlDefaults.colors(selected = isCurrent),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (isCurrent) {
                Icon(
                    TvIcons.History,
                    contentDescription = "上次观看",
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 14.dp).size(18.dp),
                )
            }
            if (played != 0 && duration > 0) {
                val ratio = if (played < 0) 1f else (played.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.BottomStart)
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(ratio)
                            .height(4.dp)
                            .background(BiliWaveDesign.Accent),
                )
            }
            Text(
                modifier =
                    Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 16.dp, end = if (isCurrent) 42.dp else 16.dp),
                text = title,
                fontSize = BiliWaveDesign.ControlTextSize,
                lineHeight = BiliWaveDesign.ControlLineHeight,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 分 P / 分集分页网格弹窗。
 *
 * 使用分类按钮按 [pageSize] 分页，每页两列网格。可通过 [keyOf] 为网格项提供
 * 稳定 key，避免列表复用错位。分集数较少（单页）时不显示 Tab。
 *
 * @param title 弹窗标题；为 `null` 时不显示标题行。
 * @param entries 全部条目。
 * @param pageSize 每页条目数。
 * @param keyOf 提取条目的稳定 key，用于网格项 key。
 * @param titleOf 提取条目显示标题。
 * @param durationOf 提取条目总时长（秒）。
 * @param playedOf 提取条目已播放时长（秒），0 表示无进度。
 * @param isCurrentOf 判断条目是否为当前播放项。
 * @param tabLabelOf 根据页码区间生成 Tab 文案，参数为 1-based 的起止序号。
 * @param onDismiss 关闭回调。
 * @param onSelect 选中条目回调。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun <T> EpisodeListDialog(
    title: String?,
    entries: List<T>,
    pageSize: Int,
    keyOf: (T) -> Any,
    titleOf: (T) -> String,
    durationOf: (T) -> Int,
    playedOf: (T) -> Int,
    isCurrentOf: (T) -> Boolean,
    tabLabelOf: (start: Int, end: Int) -> String,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    val pageCount = (entries.size + pageSize - 1) / pageSize
    val current = entries.indexOfFirst(isCurrentOf).coerceAtLeast(0)
    var selectedTab by remember(pageCount) { mutableStateOf(current / pageSize) }
    val tabFocusRequester = remember { FocusRequester() }
    val entryFocusRequester = remember { FocusRequester() }

    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
            ),
    ) {
        BiliDialogSurface(
            modifier = Modifier.width(600.dp).heightIn(max = 350.dp),
            onBack = onDismiss,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (title != null) {
                    Text(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 20.dp, top = 16.dp),
                        text = title,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (pageCount > 1) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().focusRestorer(tabFocusRequester),
                        state = rememberLazyListState(initialFirstVisibleItemIndex = selectedTab),
                        horizontalArrangement = Arrangement.spacedBy(BiliWaveDesign.ControlGap),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        items(pageCount) { index ->
                            val start = index * pageSize + 1
                            val end = minOf((index + 1) * pageSize, entries.size)
                            val target =
                                if (index ==
                                    selectedTab
                                ) {
                                    Modifier.focusRequester(tabFocusRequester)
                                } else {
                                    Modifier
                                }
                            BiliChoiceChip(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                modifier = target.onFocusChanged { if (it.isFocused) selectedTab = index },
                            ) {
                                Text(tabLabelOf(start, end))
                            }
                        }
                    }
                }
                val start = (selectedTab * pageSize).coerceAtMost(entries.size)
                val end = minOf(start + pageSize, entries.size)
                val slice = entries.subList(start, end)
                val initialIndex = (current - start).takeIf { it in slice.indices } ?: 0
                val gridState = key(selectedTab) { rememberLazyGridState(initialFirstVisibleItemIndex = initialIndex) }
                // 只在弹窗打开时定位断点，横向换页时让焦点留在页签上。
                LaunchedEffect(Unit) {
                    if (slice.isNotEmpty()) {
                        withFrameNanos { }
                        runCatching { entryFocusRequester.requestFocus() }
                    }
                }
                TvLazyVerticalGrid(
                    state = gridState,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = if (pageCount > 1) 8.dp else 18.dp),
                    columns = GridCells.Fixed(2),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(slice, key = { _, entry -> keyOf(entry) }) { index, entry ->
                        EpisodeListButton(
                            modifier =
                                if (index == initialIndex) {
                                    Modifier.focusRequester(entryFocusRequester)
                                } else {
                                    Modifier
                                },
                            title = titleOf(entry),
                            duration = durationOf(entry),
                            played = playedOf(entry),
                            isCurrent = isCurrentOf(entry),
                            onClick = { onSelect(entry) },
                        )
                    }
                }
            }
        }
    }
}
