package dev.frost819.newbv.app.ui.screen.home

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.core.focus.touchClickable

/** 真实分类的稳定 ID、显示名称和可选分组标题；组件不定义服务端分类。 */
internal data class PopularCategoryItem(
    val id: String,
    val label: String,
    val groupLabel: String? = null,
)

/**
 * Cheers 热门分类的纯文字侧栏，焦点进入即选择；确认、触摸和恢复同项不会重复选择。
 *
 * Right 交给当前内容入口，最后一项 Down 停留，Left 与 Back 交给外层导航。
 * 入口绑定最后聚焦的稳定 ID；该项消失时回退当前选中项、再回退首项。
 * 本组件不主动抢焦点；列表滚动、焦点及业务选择分别保存。
 *
 * @param items 实际分类；重复 ID 只保留第一次出现的项。
 * @param selectedId 当前实际显示内容的分类。
 * @param onSelect 焦点或触摸选择变化时调用，同一项确认不重复调用。
 * @param onEnterContent 请求进入当前内容，返回是否接受此次 Right。
 * @param navFocusRequester 第一项 Up 的可选顶部目标。
 * @param onFocusNavigation 第一项 Up 的宿主导航回调，优先于请求器。
 * @param entryFocusRequester 侧栏入口，供宿主从内容返回。
 * @param focusSaver 可选的宿主焦点保存器，所有分类使用独立稳定 key。
 * @param modifier 外部宽高约束优先于默认 230dp 宽度。
 */
@Composable
internal fun PopularCategorySidebar(
    items: List<PopularCategoryItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    onEnterContent: () -> Boolean,
    modifier: Modifier = Modifier,
    navFocusRequester: FocusRequester? = null,
    onFocusNavigation: (() -> Boolean)? = null,
    entryFocusRequester: FocusRequester? = null,
    focusSaver: FocusSaver? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val categories = items.distinctBy { it.id }
    var lastFocusedId by rememberSaveable { mutableStateOf<String?>(null) }
    var requestedId by remember { mutableStateOf(selectedId) }
    LaunchedEffect(selectedId) { requestedId = selectedId }
    val select: (String) -> Unit = { id ->
        // 触摸先请求焦点再确认，两个回调可能在父级重组前到达。
        if (requestedId != id) {
            requestedId = id
            onSelect(id)
        }
    }
    val entryId =
        lastFocusedId?.takeIf { id -> categories.any { it.id == id } }
            ?: selectedId.takeIf { id -> categories.any { it.id == id } }
            ?: categories.firstOrNull()?.id
    Column(
        modifier =
            modifier
                .width(230.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(start = 32.dp, end = 2.dp, top = 18.25.dp, bottom = 16.dp)
                .focusGroup(),
    ) {
        categories.forEachIndexed { index, item ->
            if (item.groupLabel != null && (index == 0 || categories[index - 1].groupLabel != item.groupLabel)) {
                if (index > 0) Spacer(Modifier.height(6.5.dp))
                Box(
                    Modifier.fillMaxWidth().height(44.dp).padding(start = 28.5.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = item.groupLabel,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Normal,
                        color = scheme.onSurface.copy(alpha = 0.5f),
                    )
                }
            }
            key(item.id) {
                val rowRequester = remember { FocusRequester() }
                var focused by remember { mutableStateOf(false) }
                val selected = item.id == selectedId
                val focusedColor = scheme.onSurface.copy(alpha = 0.76f)
                val entryModifier =
                    if (item.id == entryId && entryFocusRequester != null) {
                        Modifier.focusRequester(entryFocusRequester)
                    } else {
                        Modifier
                    }
                val saverModifier =
                    if (focusSaver != null) {
                        Modifier.focusSaverItem(focusSaver, "popular_category_${item.id}")
                    } else {
                        Modifier
                    }
                Box(
                    Modifier.fillMaxWidth().height(54.25.dp).drawBehind {
                        if (focused) {
                            val outset = 0.5.dp.toPx()
                            drawRoundRect(
                                color = focusedColor,
                                topLeft = Offset(-outset, -outset),
                                size = Size(size.width + outset * 2, size.height + outset * 2),
                                cornerRadius = CornerRadius(15.5.dp.toPx()),
                            )
                        }
                    },
                ) {
                    Surface(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .focusRequester(rowRequester)
                                .then(entryModifier)
                                .then(saverModifier)
                                .onFocusChanged {
                                    focused = it.isFocused
                                    if (it.isFocused) {
                                        lastFocusedId = item.id
                                        select(item.id)
                                    }
                                }.semantics {
                                    role = Role.Tab
                                    this.selected = selected
                                }.onPreviewKeyEvent { event ->
                                    when {
                                        event.key == Key.DirectionRight && event.type == KeyEventType.KeyDown ->
                                            onEnterContent()
                                        event.key == Key.DirectionUp &&
                                            index == 0 &&
                                            event.type == KeyEventType.KeyDown ->
                                            onFocusNavigation?.invoke()
                                                ?: runCatching {
                                                    navFocusRequester?.requestFocus() ?: false
                                                }.getOrDefault(false)
                                        event.key == Key.DirectionDown && index == categories.lastIndex -> true
                                        else -> false
                                    }
                                }.touchClickable(onClick = { select(item.id) }),
                        onClick = { select(item.id) },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(15.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                        colors =
                            ClickableSurfaceDefaults.colors(
                                containerColor = Color.Transparent,
                                contentColor = scheme.onSurface.copy(alpha = if (selected) 1f else 0.5f),
                                focusedContainerColor = Color.Transparent,
                                focusedContentColor = scheme.surface,
                            ),
                    ) {
                        Box(
                            Modifier.fillMaxSize().padding(horizontal = 26.5.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = item.label,
                                fontSize = if (selected || focused) 24.sp else 21.sp,
                                lineHeight = 30.sp,
                                fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
