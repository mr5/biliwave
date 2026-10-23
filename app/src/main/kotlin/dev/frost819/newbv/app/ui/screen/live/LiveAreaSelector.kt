package dev.frost819.newbv.app.ui.screen.live

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaEntrance
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaParent
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.LocalReduceMotion

/**
 * 两级直播分类，推荐只展示首页服务端推荐入口，普通父区使用各自真实子目录。
 *
 * 两行保持固定高度和同一焦点组，切父区仅更新子行内容，不销毁分类容器。
 * 子区所有状态均透明，用文字及底部红线区分选择；焦点只改变文字，不画胶囊。
 * @param onFocusChange 整个两行分类组的焦点状态，组内移动不撤销宿主的滚动保护。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LiveAreaSelector(
    areas: List<LiveAreaParent>,
    selectedParentId: Int,
    selectedAreaId: Int,
    focusSaver: FocusSaver,
    onSelectArea: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    onFocusChange: (Boolean) -> Unit = {},
    recommendedAreas: List<LiveAreaEntrance> = emptyList(),
    recommendedAreasLoading: Boolean = false,
    recommendedAreasError: Boolean = false,
    onRetryRecommended: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val childState = rememberLazyListState()
    val children =
        areas
            .filter { selectedParentId > 0 && it.id == selectedParentId }
            .flatMap { parent -> parent.list.map { parent.id to it } }
            .filter { (_, child) -> (child.id.toIntOrNull() ?: 0) > 0 && child.name.isNotBlank() }
            .distinctBy { it.second.id }
    val horizontalVisibility =
        remember {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ): Float =
                    when {
                        offset < 0f -> offset
                        offset + size > containerSize -> offset + size - containerSize
                        else -> 0f
                    }
            }
        }
    LaunchedEffect(selectedParentId) { childState.scrollToItem(0) }
    // 父级仅锁垂直位置；子LazyRow仍必须能把真实远端分类横向滚到可见区域。
    CompositionLocalProvider(LocalBringIntoViewSpec provides horizontalVisibility) {
        Column(
            modifier =
                modifier
                    .fillMaxWidth()
                    .height(108.dp)
                    .padding(top = 8.dp)
                    .testTag("live_area_selector")
                    .onFocusChanged { onFocusChange(it.hasFocus) }
                    .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LazyRow(
                modifier =
                    Modifier.fillMaxWidth().height(44.dp).testTag("live_parent_categories").background(
                        colors.onSurface.copy(alpha = 0.05f),
                        RoundedCornerShape(28.dp),
                    ),
                contentPadding = PaddingValues(6.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "recommend") {
                    LiveCategoryLabel(
                        "推荐",
                        selectedParentId == 0,
                        true,
                        "live_parent_0",
                        Modifier.focusSaverItem(focusSaver, "live_area_0"),
                    ) { onSelectArea(0, recommendedAreas.firstOrNull()?.areaId ?: 0) }
                }
                items(areas, key = { it.id }) { area ->
                    LiveCategoryLabel(
                        area.name,
                        selectedParentId == area.id,
                        true,
                        "live_parent_${area.id}",
                        Modifier.focusSaverItem(focusSaver, "live_area_${area.id}"),
                    ) { onSelectArea(area.id, 0) }
                }
            }
            LazyRow(
                state = childState,
                modifier = Modifier.fillMaxWidth().height(44.dp).testTag("live_child_categories"),
                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (selectedParentId == 0) {
                    when {
                        recommendedAreasLoading && recommendedAreas.isEmpty() ->
                            item(key = "recommend_loading") {
                                Text("推荐分类加载中…", modifier = Modifier.padding(7.dp), color = colors.onSurfaceVariant)
                            }
                        recommendedAreas.isEmpty() ->
                            item(key = "recommend_retry") {
                                Button(
                                    onClick = onRetryRecommended,
                                    modifier =
                                        Modifier
                                            .testTag(
                                                "live_recommended_retry",
                                            ).touchClickable(onRetryRecommended),
                                ) { Text(if (recommendedAreasError) "推荐分类加载失败，重试" else "暂无推荐分类，重试") }
                            }
                    }
                    items(recommendedAreas, key = { "recommended_${it.id}_${it.parentAreaId}_${it.areaId}" }) { area ->
                        LiveCategoryLabel(
                            area.title,
                            selectedAreaId == area.areaId,
                            false,
                            "live_child_0_${area.areaId}",
                            Modifier.focusSaverItem(focusSaver, "live_child_0_${area.areaId}"),
                        ) { onSelectArea(0, area.areaId) }
                    }
                    if (recommendedAreasError && recommendedAreas.isNotEmpty()) {
                        item(key = "recommend_retry") {
                            Button(
                                onClick = onRetryRecommended,
                                modifier =
                                    Modifier
                                        .testTag(
                                            "live_recommended_retry",
                                        ).touchClickable(onRetryRecommended),
                            ) { Text("推荐分类更新失败，重试") }
                        }
                    }
                } else {
                    item(key = "all") {
                        LiveCategoryLabel(
                            "全部",
                            selectedAreaId == 0,
                            false,
                            "live_child_${selectedParentId}_0",
                            Modifier.focusSaverItem(focusSaver, "live_child_${selectedParentId}_0"),
                        ) { onSelectArea(selectedParentId, 0) }
                    }
                    items(children, key = { "${it.first}_${it.second.id}" }) { (parentId, area) ->
                        LiveCategoryLabel(
                            area.name,
                            selectedAreaId.toString() == area.id,
                            false,
                            "live_child_${selectedParentId}_${area.id}",
                            Modifier.focusSaverItem(focusSaver, "live_child_${parentId}_${area.id}"),
                        ) { onSelectArea(selectedParentId, requireNotNull(area.id.toIntOrNull())) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveCategoryLabel(
    label: String,
    selected: Boolean,
    parent: Boolean,
    tag: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val red = if (colors.surface.luminance() < 0.5f) Color(0xFFFF6BA8) else Color(0xFFC53F72)
    var focused by remember { mutableStateOf(false) }
    val requester = remember { FocusRequester() }
    val choose = {
        runCatching { requester.requestFocus() }
        onClick()
    }
    Surface(
        onClick = choose,
        modifier =
            modifier
                .testTag(tag)
                .focusRequester(requester)
                .onFocusChanged { focused = it.isFocused }
                .semantics {
                    role = Role.Tab
                    this.selected = selected
                }.touchClickable(choose),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(24.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (parent && !LocalReduceMotion.current) 1.03f else 1f),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = if (parent && selected) colors.onSurface.copy(alpha = 0.12f) else Color.Transparent,
                contentColor =
                    if (!parent &&
                        selected
                    ) {
                        red
                    } else {
                        colors.onSurface.copy(alpha = if (parent) 0.95f else 0.62f)
                    },
                focusedContainerColor = if (parent) colors.onSurface else Color.Transparent,
                focusedContentColor =
                    if (parent) {
                        colors.surface
                    } else if (selected) {
                        red
                    } else {
                        colors.onSurface
                    },
            ),
    ) {
        // Reserve underline space independently: font metrics may exceed the requested line height.
        Box(
            modifier =
                Modifier
                    .height(if (parent) 32.dp else 38.dp)
                    .padding(horizontal = if (parent) 14.dp else 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                modifier = Modifier.padding(bottom = if (parent) 0.dp else 6.dp),
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
            )
            if (!parent) {
                Spacer(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 5.dp)
                        .width(28.dp)
                        .height(2.dp)
                        .testTag("${tag}_underline")
                        .background(if (selected) red else Color.Transparent),
                )
            }
        }
    }
}
