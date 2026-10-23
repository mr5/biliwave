package dev.frost819.newbv.app.ui.screen.main

import androidx.compose.animation.core.Transition
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.frost819.newbv.data.datastore.NavigationStyle
import kotlinx.coroutines.flow.first

/**
 * 风格切换只改变放置，内容保持同一组合位置。侧边模式展开覆盖内容，不挤占网格宽度。
 *
 * 内容内部左键仍交给子项，只有真正退出整组才展开导航；重新进入恢复该组原子项。
 */
@Composable
internal fun MainNavigationLayout(
    style: NavigationStyle,
    onReturnToNavigation: () -> Boolean,
    navigation: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    sideExpanded: Boolean = false,
    contentEntryBlocked: Boolean = false,
    contentFocusRequester: FocusRequester = remember { FocusRequester() },
    content: @Composable () -> Unit,
) {
    val side = style == NavigationStyle.Side
    val focusManager = LocalFocusManager.current
    var openingNavigation by remember { mutableStateOf(false) }
    LaunchedEffect(openingNavigation) {
        if (openingNavigation) {
            // 同一输入 batch 在重组前也必须阻止旧内容确认；下一帧交给真实 expanded 状态。
            withFrameNanos { }
            openingNavigation = false
        }
    }
    Layout(
        modifier = modifier,
        content = {
            Box(
                Modifier.fillMaxWidth(),
                contentAlignment = if (side) Alignment.TopStart else Alignment.TopCenter,
            ) { navigation() }
            Box(
                Modifier
                    .semantics { if (side && sideExpanded) hideFromAccessibility() }
                    .focusRequester(contentFocusRequester)
                    .onPreviewKeyEvent { event ->
                        val contentBlocked = side && (sideExpanded || contentEntryBlocked || openingNavigation)
                        contentBlocked && event.key.isMainContentNavigationKey()
                    }.focusProperties {
                        onEnter = { if (side && (sideExpanded || contentEntryBlocked)) cancelFocusChange() }
                        onExit = {
                            if (side && requestedFocusDirection == FocusDirection.Left) cancelFocusChange()
                        }
                    }.onKeyEvent { event ->
                        if (side &&
                            !sideExpanded &&
                            event.key == Key.DirectionLeft &&
                            event.type == KeyEventType.KeyDown
                        ) {
                            // 子项先处理按键。只在组内方向搜索失败后展开，首卡不依赖外部 Left 候选。
                            if (focusManager.moveFocus(FocusDirection.Left)) {
                                true
                            } else {
                                openingNavigation = true
                                onReturnToNavigation().also { if (!it) openingNavigation = false }
                            }
                        } else {
                            false
                        }
                    }.focusGroup(),
            ) {
                // 恢复器与边界处理分属两级组，避免双方的 onEnter/onExit 属性互相覆盖。
                Box(Modifier.fillMaxSize().focusRestorer().focusGroup()) { content() }
            }
        },
    ) { measurables, constraints ->
        val navigationPlaceable = measurables[0].measure(constraints.copy(minWidth = 0, minHeight = 0))
        val inset = if (side) 62.dp.roundToPx().coerceAtMost(constraints.maxHeight) else navigationPlaceable.height
        val contentHeight = (constraints.maxHeight - inset).coerceAtLeast(0)
        val contentPlaceable =
            measurables[1].measure(
                constraints.copy(minHeight = contentHeight, maxHeight = contentHeight),
            )
        layout(constraints.maxWidth, constraints.maxHeight) {
            contentPlaceable.placeRelative(0, inset)
            navigationPlaceable.placeRelative(0, 0)
        }
    }
}

/**
 * 侧栏跨页确认等真实转场收敛后再进入内容，避免恢复到尚未退场的旧页卡片。
 *
 * 等待期间焦点留在当前栏目入口；同页返回仍使用内容组原焦点，无固定时间延迟。
 */
@Composable
internal fun <T> RequestMainContentFocus(
    pending: Boolean,
    sideExpanded: Boolean,
    pageTransition: Transition<T>,
    contentFocusRequester: FocusRequester,
    navigationFocusRequester: FocusRequester,
    onComplete: () -> Unit,
) {
    val complete = rememberUpdatedState(onComplete)
    LaunchedEffect(pending, sideExpanded, pageTransition.targetState) {
        if (!pending || sideExpanded) return@LaunchedEffect
        if (!pageTransition.isSettled) {
            withFrameNanos { }
            runCatching { navigationFocusRequester.requestFocus() }
            snapshotFlow { pageTransition.isSettled }.first { it }
        }
        withFrameNanos { }
        val entered = runCatching { contentFocusRequester.requestFocus() }.getOrDefault(false)
        if (!entered) runCatching { navigationFocusRequester.requestFocus() }
        complete.value()
    }
}

/** 当前内容转场已完成，退出中的页面不再参与方向搜索。 */
internal val Transition<*>.isSettled: Boolean
    get() = !isRunning && currentState == targetState

private fun Key.isMainContentNavigationKey(): Boolean =
    this == Key.DirectionLeft ||
        this == Key.DirectionRight ||
        this == Key.DirectionUp ||
        this == Key.DirectionDown ||
        this == Key.DirectionCenter ||
        this == Key.Enter ||
        this == Key.NumPadEnter
