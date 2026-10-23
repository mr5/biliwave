package dev.frost819.newbv.app.ui.screen.user

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.focusSaverItem
import kotlinx.coroutines.flow.first

/** 每个作者页面和独立对话框使用自己的稳定 aid 焦点记录，避免和外层个人页互相覆盖。 */
internal class UserSpaceFocusState(
    val initialKey: String,
) {
    val laidOut = mutableStateMapOf<String, Boolean>()
    val focused = mutableStateMapOf<String, Boolean>()
    var restoredEpoch = -1
    var restoredTarget: String? = null
}

/** 只有真正测量过且所在窗口可用时才请求焦点，避免电视导航回来时丢掉不可见的旧视频。 */
@Composable
internal fun UserSpaceRestoreFocus(
    saver: FocusSaver,
    focus: UserSpaceFocusState,
    grid: LazyGridState?,
    target: String,
    gridIndex: Int = -1,
    enabled: Boolean = true,
    epoch: Int = 0,
) {
    val window = LocalWindowInfo.current
    LaunchedEffect(target, enabled, epoch, gridIndex) {
        if (!enabled || (focus.restoredEpoch == epoch && focus.restoredTarget == target)) return@LaunchedEffect
        if (gridIndex >= 0 && grid != null) {
            snapshotFlow { window.isWindowFocused && grid.layoutInfo.totalItemsCount > gridIndex }.first { it }
            // Header controls return to the complete banner; offscreen videos restore their own stable aid.
            if (gridIndex == 0 || focus.laidOut[target] != true) grid.scrollToItem(gridIndex)
        }
        snapshotFlow { window.isWindowFocused && focus.laidOut[target] == true }.first { it }
        while (true) {
            withFrameNanos { }
            val accepted =
                window.isWindowFocused &&
                    runCatching { saver.focusRequesterFor(target).requestFocus() }.getOrDefault(false)
            if (accepted && focus.focused[target] == true) {
                focus.restoredEpoch = epoch
                focus.restoredTarget = target
                break
            }
        }
    }
}

/** 非可聚焦卡片 Column 通过 hasFocus 跟踪其封面子节点，并登记布局是否已准备好。 */
@Composable
internal fun Modifier.userSpaceFocusItem(
    saver: FocusSaver,
    key: String,
    state: UserSpaceFocusState,
): Modifier {
    DisposableEffect(state, key) {
        onDispose {
            state.laidOut.remove(key)
            state.focused.remove(key)
        }
    }
    return focusSaverItem(saver, key)
        .onGloballyPositioned { state.laidOut[key] = true }
        .onFocusChanged { state.focused[key] = it.hasFocus }
}
