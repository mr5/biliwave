package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalWindowInfo
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.biliapi.entity.user.HistoryItem
import dev.frost819.newbv.biliapi.entity.user.ToViewItem
import kotlinx.coroutines.flow.first

internal fun HistoryItem.historyKey() = "history_${type}_${oid}_${cid}_${epid}_$kid"

internal fun ToViewItem.toViewKey() = "toview_${type}_${oid}_${cid}_$epid"

/** 列表重排时跟随原卡片。原卡片已移除时，优先选择其后继，再选前一项。null 表示分组标题。 */
internal fun personalFocusTarget(
    saved: String,
    previous: List<String?>,
    current: List<String?>,
): String? {
    val oldIndex = previous.indexOf(saved)
    val index = current.indexOf(saved)
    if (index >= 0) return saved.takeIf { index != oldIndex }
    if (oldIndex < 0) return null
    return previous.getOrNull(oldIndex + 1)?.takeIf { it in current }
        ?: previous.getOrNull(oldIndex - 1)?.takeIf { it in current }
        ?: current.drop(oldIndex).firstOrNull { it != null }
        ?: current.lastOrNull { it != null }
}

@Composable
internal fun RestorePersonalGrid(
    grid: LazyGridState,
    saver: FocusSaver,
    keys: List<String?>,
    owner: Any,
) {
    val previous = remember(owner) { mutableStateOf<List<String?>>(emptyList()) }
    val window = LocalWindowInfo.current
    LaunchedEffect(keys, owner) {
        if (keys.isEmpty()) return@LaunchedEffect
        val target = personalFocusTarget(saver.savedKeyValue(), previous.value, keys)
        previous.value = keys
        if (target == null) return@LaunchedEffect
        val index = keys.indexOf(target)
        val fallback = keys.getOrNull(index + 1) ?: keys.getOrNull(index - 1)
        saver.restore(window, target, fallback) {
            snapshotFlow { grid.layoutInfo.totalItemsCount > index }.first { it }
            if (grid.layoutInfo.visibleItemsInfo.none { it.key == target }) grid.scrollToItem(index)
        }
    }
}
