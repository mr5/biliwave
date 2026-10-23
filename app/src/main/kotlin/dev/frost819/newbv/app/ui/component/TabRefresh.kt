package dev.frost819.newbv.app.ui.component

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.frost819.newbv.data.datastore.LeftNaviItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.TimeSource

/** 当前内容注册真实的挂起刷新动作；导航本身不猜测子分类或异步加载结果。 */
internal val LocalTabRefreshRegistry = staticCompositionLocalOf<TabRefreshRegistry?> { null }

/**
 * 主导航与子导航共享的一次刷新事务。
 *
 * 等待实际页面注册后调用真实请求，重复确认不会并发重载；页面/筛选改变后取消旧反馈。
 * 只有动作明确返回成功才显示“已刷新”，合法空列表也可由数据层返回成功。
 */
internal class TabRefreshRegistry(
    private val scope: CoroutineScope,
    private val onMessage: (String) -> Unit,
) {
    private data class Entry(
        val token: Any,
        val contentKey: Any?,
        val action: suspend () -> Boolean,
    )

    private class Attempt(
        val owner: LeftNaviItem,
        val contentKey: Any?,
        var entryToken: Any? = null,
    )

    private val entries = mutableStateMapOf<LeftNaviItem, Entry>()
    private var attempt by mutableStateOf<Attempt?>(null)
    private var refreshJob: Job? = null
    private var activeOwner: LeftNaviItem? = null
    private var activeKey: Any? = null

    /** 激活当前全局标签；离开该标签时不再显示其请求的完成提示。 */
    fun activate(
        owner: LeftNaviItem,
        contentKey: Any? = null,
    ) {
        if (activeOwner != owner || activeKey != contentKey) cancel()
        activeOwner = owner
        activeKey = contentKey
    }

    /** 注册与当前组合实例绑定的动作；旧页面卸载不会移除新实例。 */
    fun register(
        owner: LeftNaviItem,
        contentKey: Any?,
        action: suspend () -> Boolean,
    ): () -> Unit {
        val previous = entries[owner]
        if (previous != null && previous.contentKey != contentKey && attempt?.entryToken === previous.token) cancel()
        val entry = Entry(Any(), contentKey, action)
        entries[owner] = entry
        return {
            if (entries[owner]?.token === entry.token) {
                entries.remove(owner)
                if (attempt?.entryToken === entry.token) cancel()
            }
        }
    }

    /** 请求当前标签刷新；加载期间重复请求合并为同一次，不重置内容或抢焦点。 */
    fun request(
        owner: LeftNaviItem,
        contentKey: Any? = null,
    ) {
        if (attempt != null || (activeOwner != null && activeOwner != owner)) return
        val request = Attempt(owner, contentKey)
        attempt = request
        refreshJob =
            scope.launch {
                val started = TimeSource.Monotonic.markNow()
                try {
                    // 单击切页与第二次确认可发生在同一帧，必须等实际内容完成注册。
                    withFrameNanos { }
                    val entry =
                        withTimeout(5_000) {
                            snapshotFlow { entries[owner] }.filterNotNull().first {
                                contentKey == null || it.contentKey == contentKey
                            }
                        }
                    request.entryToken = entry.token
                    val success = entry.action()
                    // 极快请求也保留可见的一次 loading，避免转圈还未绘制就消失。
                    val remaining = 250L - started.elapsedNow().inWholeMilliseconds
                    if (remaining > 0) delay(remaining)
                    if (attempt === request && entries[owner]?.token === entry.token) {
                        onMessage(if (success) "已刷新" else "刷新失败，请重试")
                    }
                } catch (error: TimeoutCancellationException) {
                    if (attempt === request) onMessage("刷新超时，请重试")
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    if (attempt === request) onMessage("刷新失败，请重试")
                } finally {
                    if (attempt === request) {
                        attempt = null
                        refreshJob = null
                    }
                }
            }
    }

    /** 显式快捷入口换目标时取消旧内容反馈；同目标重复确认继续合并，等待新注册的请求不误取消。 */
    fun prepareTarget(
        owner: LeftNaviItem,
        contentKey: Any?,
    ) {
        val current = attempt ?: return
        val pendingKey = current.contentKey ?: entries[current.owner]?.contentKey
        if (current.owner != owner || (contentKey != null && pendingKey != contentKey)) cancel()
    }

    /** 对应标签可观察的加载状态，不额外创建可聚焦节点。 */
    fun isRefreshing(
        owner: LeftNaviItem,
        contentKey: Any? = null,
    ): Boolean {
        val current = attempt ?: return false
        return current.owner == owner &&
            (contentKey == null || (current.contentKey ?: entries[owner]?.contentKey) == contentKey)
    }

    /** 页面离开或宿主停止后结束等待及反馈，不取消其它页面自己的缓存加载。 */
    fun cancel() {
        val job = refreshJob
        attempt = null
        refreshJob = null
        job?.cancel()
    }
}

/** 将当前页面真实动作注册给导航；独立预览或组件测试无需提供注册器。 */
@Composable
internal fun RegisterTabRefresh(
    owner: LeftNaviItem,
    contentKey: Any? = null,
    action: suspend () -> Boolean,
) {
    val registry = LocalTabRefreshRegistry.current
    val currentAction = rememberUpdatedState(action)
    DisposableEffect(registry, owner, contentKey) {
        val dispose = registry?.register(owner, contentKey) { currentAction.value() }
        onDispose { dispose?.invoke() }
    }
}

/** 创建与Main组合/可见生命周期一致的反馈协调器，保留现有页面焦点。 */
@Composable
internal fun rememberTabRefreshRegistry(onMessage: ((String) -> Unit)? = null): TabRefreshRegistry {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val message = rememberUpdatedState(onMessage)
    val registry =
        remember(scope, context) {
            TabRefreshRegistry(scope) {
                val handler = message.value
                if (handler != null) handler(it) else Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            }
        }
    DisposableEffect(registry, lifecycle) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) registry.cancel()
            }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            registry.cancel()
        }
    }
    return registry
}
