package dev.frost819.newbv.app.ui.component

import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Tab
import androidx.tv.material3.TabRow
import androidx.tv.material3.TabRowDefaults
import androidx.tv.material3.TabRowScope
import androidx.tv.material3.Text
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.LocalReduceMotion

/**
 * 顶部导航 Tab 栏。
 *
 * TV Material3 [TabRow] 封装，支持 D-Pad 焦点导航。
 * Tab 切换时触发 [onSelectedChanged]；单次确认触发 [onClick]，双击触发 [onDoubleClick]。
 *
 * @param items Tab 项列表（已按首选项排序）。
 * @param selectedIndex 当前选中的 Tab 索引（由外部控制，用于导航返回后恢复）。
 * @param isLargePadding 内容区未获焦点时使用较大内边距。
 * @param onSelectedChanged Tab 焦点切换回调。
 * @param onClick Tab 点击回调。
 * @param entryFocusRequester 从主导航进入时，直接聚焦当前选中的分类。
 * @param animateTransitions 是否保留滑动胶囊与间距动画；关闭时由各 Tab 即时绘制背景。
 */
@Composable
fun TopNav(
    modifier: Modifier = Modifier,
    items: List<TopNavItem>,
    selectedIndex: Int = 0,
    isLargePadding: Boolean,
    onSelectedChanged: (TopNavItem) -> Unit = {},
    onClick: (TopNavItem) -> Unit = {},
    onDoubleClick: (TopNavItem) -> Unit = {},
    refreshingItem: TopNavItem? = null,
    animateTransitions: Boolean = true,
    entryFocusRequester: FocusRequester? = null,
) {
    val focusRequester = remember { FocusRequester() }
    val doubleActivation =
        remember { TabDoubleActivation<TopNavItem>(ViewConfiguration.getDoubleTapTimeout().toLong()) }

    var selectedTabIndex by remember { mutableIntStateOf(selectedIndex) }

    LaunchedEffect(selectedIndex) {
        selectedTabIndex = selectedIndex
    }
    val animate = animateTransitions && !LocalReduceMotion.current
    val targetPadding = if (isLargePadding) 12.dp else 6.dp
    val verticalPadding =
        if (!animate) {
            targetPadding
        } else {
            animateDpAsState(targetValue = targetPadding, label = "top-nav-padding").value
        }

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(12.dp, verticalPadding),
        horizontalArrangement = Arrangement.Center,
    ) {
        TabRow(
            modifier =
                Modifier.focusRestorer(entryFocusRequester ?: focusRequester),
            selectedTabIndex = selectedTabIndex,
            separator = { Spacer(modifier = Modifier.width(12.dp)) },
            indicator = { positions, hasFocus ->
                // The default indicator animates its offset/width even when the individual
                // tabs already draw their own capsule. Omit it entirely for instant switching.
                if (animate) {
                    positions.getOrNull(selectedTabIndex)?.let { position ->
                        TabRowDefaults.PillIndicator(currentTabPosition = position, doesTabRowHaveFocus = hasFocus)
                    }
                }
            },
        ) {
            items.forEachIndexed { index, tab ->
                NavItemTab(
                    modifier =
                        (if (index == 0) Modifier.focusRequester(focusRequester) else Modifier)
                            .then(
                                if (index == selectedIndex && entryFocusRequester != null) {
                                    Modifier.focusRequester(entryFocusRequester)
                                } else {
                                    Modifier
                                },
                            ).onFocusChanged { if (!it.hasFocus) doubleActivation.reset() },
                    topNavItem = tab,
                    selected = index == selectedTabIndex,
                    refreshing = refreshingItem == tab,
                    onFocus = {
                        selectedTabIndex = index
                        onSelectedChanged(tab)
                    },
                    onClick = {
                        selectedTabIndex = index
                        onSelectedChanged(tab)
                        onClick(tab)
                        if (doubleActivation.activate(tab, SystemClock.uptimeMillis())) onDoubleClick(tab)
                    },
                )
            }
        }
    }
}

@Composable
private fun TabRowScope.NavItemTab(
    modifier: Modifier = Modifier,
    topNavItem: TopNavItem,
    selected: Boolean,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    refreshing: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    var hasFocus by remember { mutableStateOf(false) }
    val containerColor =
        when {
            hasFocus -> scheme.onSurface
            selected -> scheme.onSurface.copy(alpha = 0.12f)
            else -> Color.Transparent
        }
    Tab(
        modifier =
            modifier
                .onFocusChanged { hasFocus = it.hasFocus }
                .clip(RoundedCornerShape(50))
                .background(containerColor)
                .semantics { if (refreshing) stateDescription = "正在刷新" }
                .touchClickable(onClick = onClick),
        selected = selected,
        onFocus = onFocus,
        onClick = onClick,
    ) {
        // 用固定高度的 Box 居中文字：直接对 Text 设 height 会把字形顶对齐，
        // 字体行高与剩余空间不等时文字就偏上，不同字体/字号下表现不一致。
        Box(
            modifier =
                Modifier
                    .height(32.dp)
                    .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = topNavItem.displayName,
                color =
                    if (hasFocus) {
                        scheme.surface
                    } else if (selected) {
                        scheme.onSurface
                    } else {
                        scheme.onSurfaceVariant
                    },
                style = MaterialTheme.typography.labelLarge,
            )
            if (refreshing) {
                // 使用既有左padding，不改变Tab宽度，也不替换文字/焦点节点。
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.CenterStart).offset(x = (-15).dp).size(14.dp),
                    color = if (hasFocus) scheme.surface else scheme.onSurface,
                    strokeWidth = 1.5.dp,
                )
            }
        }
    }
}

/**
 * 顶部导航项接口。
 */
interface TopNavItem {
    /** 导航中展示的名称。 */
    val displayName: String
}

private data class DummyTopNavItem(
    override val displayName: String,
) : TopNavItem

@Preview(showBackground = true)
@Composable
private fun TopNavPreview() {
    dev.frost819.newbv.core.theme.BVTheme {
        TopNav(
            items =
                listOf(
                    DummyTopNavItem("推荐"),
                    DummyTopNavItem("热门"),
                    DummyTopNavItem("动态"),
                ),
            isLargePadding = true,
        )
    }
}
