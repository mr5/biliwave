package dev.frost819.newbv.app.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** 以稳定业务键恢复焦点。已挂载的同名节点共享请求器，最后一个节点移除时释放。 */
class FocusSaver(
    private val savedKey: MutableState<String>,
) {
    private val requesters = mutableMapOf<String, FocusRequester>()

    private val attachments = mutableMapOf<String, Int>()
    private var inputEpoch = 0L
    internal val requesterCount: Int get() = requesters.size

    fun focusRequesterFor(key: String): FocusRequester = requesters.getOrPut(key) { FocusRequester() }

    @Composable
    internal fun Modifier.bind(key: String): Modifier {
        val requester = focusRequesterFor(key)
        DisposableEffect(this@FocusSaver, key, requester) {
            requesters[key] = requester
            attachments[key] = (attachments[key] ?: 0) + 1
            onDispose {
                val count = attachments.getValue(key) - 1
                if (count == 0) {
                    attachments.remove(key)
                    requesters.remove(key)
                } else {
                    attachments[key] = count
                }
            }
        }
        return this
            .focusRequester(requester)
            .onFocusChanged { if (it.hasFocus) saveFocusedKey(key) }
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown) inputEpoch++
                false
            }
    }

    /**
     * 保存当前聚焦的 key。
     */
    fun saveFocusedKey(key: String) {
        savedKey.value = key
    }

    /**
     * 获取当前保存的 key（可能为空）。
     * 用于首次进入页面时判断是否需要手动聚焦默认元素。
     */
    fun savedKeyValue(): String = savedKey.value

    /**
     * 清除保存的焦点 key。
     *
     * 用于首次进入页面时丢弃"启动阶段系统自动聚焦"产生的 key，
     * 避免 [RestoreFocus] 将焦点错误恢复到该元素（如左侧栏头像）。
     */
    fun clearFocusedKey() {
        savedKey.value = ""
    }

    @Composable
    fun RestoreFocus() {
        val key = remember(this) { savedKey.value }
        val window = LocalWindowInfo.current
        LaunchedEffect(this) {
            if (key.isNotEmpty()) restore(window, key)
        }
    }

    /** 等待窗口可用，再有限次尝试。自动入口焦点允许被覆盖，用户输入优先。 */
    internal suspend fun restore(
        window: WindowInfo,
        target: String,
        fallback: String? = null,
        prepare: suspend () -> Unit = {},
    ): Boolean {
        val start = inputEpoch
        snapshotFlow { window.isWindowFocused }.first { it }
        withFrameNanos { }
        val initial = savedKey.value

        fun active() = window.isWindowFocused && start == inputEpoch && savedKey.value == initial

        if (!active()) return false
        val ready = withTimeoutOrNull(1000) { prepare() } != null
        if (ready) {
            repeat(12) {
                if (!active()) return false
                if (request(target)) return true
                withFrameNanos { }
            }
        }
        return active() && fallback != null && request(fallback)
    }

    private fun request(key: String): Boolean =
        runCatching { requesters[key]?.requestFocus() == true }.getOrDefault(false)
}

/**
 * 创建 [FocusSaver]，使用 [rememberSaveable] 持久化焦点 key。
 *
 * 焦点 key 在跨导航（页面移出再恢复 composition）和配置变更（如旋转）后保持。
 */
@Composable
fun rememberFocusSaver(): FocusSaver {
    val savedKey = rememberSaveable { mutableStateOf("") }
    return remember { FocusSaver(savedKey) }
}

@Composable
fun Modifier.focusSaverItem(
    focusSaver: FocusSaver,
    key: String,
): Modifier = with(focusSaver) { bind(key) }
