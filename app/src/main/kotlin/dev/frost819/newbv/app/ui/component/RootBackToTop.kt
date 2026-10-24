package dev.frost819.newbv.app.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import dev.frost819.newbv.data.datastore.LeftNaviItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 一级页面向主框架注册真实纵向滚动位置。 */
internal val LocalRootBackToTopRegistry = staticCompositionLocalOf<RootBackToTopRegistry?> { null }

/** AnimatedContent 的离场内容不可覆盖当前页面的注册。 */
internal val LocalRootBackToTopActive = staticCompositionLocalOf { true }

/** 主页面返回协调器：先完成回顶，期间吞掉重复返回，随后才允许退出计时。 */
internal class RootBackToTopRegistry(
    private val scope: CoroutineScope,
    private val focusNavigation: () -> Unit,
) {
    private class Entry(
        val owner: LeftNaviItem,
        val contentKey: Any?,
        val canScrollBack: () -> Boolean,
        val scrollToTop: suspend () -> Unit,
    )

    private var entry: Entry? = null
    private var job: Job? = null
    private var owner: LeftNaviItem? = null

    /** 当前有效内容实例，供双返回计时器在页面/子页更换后失效。 */
    var identity: Any? by mutableStateOf(null)
        private set

    /** 主导航切页立即废弃旧滚动事务与旧退出计时。 */
    fun activate(activeOwner: LeftNaviItem) {
        if (owner == activeOwner) return
        cancel()
        owner = activeOwner
        identity = Any()
    }

    /** 注册有效内容；旧组合卸载不会删除新内容。 */
    fun register(
        owner: LeftNaviItem,
        contentKey: Any?,
        canScrollBack: () -> Boolean,
        scrollToTop: suspend () -> Unit,
    ): () -> Unit {
        val current = Entry(owner, contentKey, canScrollBack, scrollToTop)
        cancel()
        entry = current
        identity = current
        return {
            if (entry === current) {
                cancel()
                entry = null
                identity = Any()
            }
        }
    }

    /** 消费非顶部与回顶中的返回；顶部返回交给既有双返回逻辑。 */
    fun consumeBack(activeOwner: LeftNaviItem): Boolean {
        if (job?.isActive == true) return true
        val current = entry?.takeIf { it.owner == activeOwner } ?: return false
        if (!current.canScrollBack()) return false
        // 先移开卡片焦点，防止 TV bringIntoView 在 scrollToItem 后重新拉回旧位置。
        focusNavigation()
        identity = Any()
        job = scope.launch { current.scrollToTop() }
        return true
    }

    /** 宿主离开后取消旧页面的滚动，不能把旧事务带回新页面。 */
    fun cancel() {
        job?.cancel()
        job = null
    }
}

/** 将真实纵向滚动注册给一级页面返回协调器；独立页面预览可省略宿主。 */
@Composable
internal fun RegisterRootBackToTop(
    owner: LeftNaviItem,
    contentKey: Any? = null,
    canScrollBack: () -> Boolean,
    scrollToTop: suspend () -> Unit,
) {
    val registry = LocalRootBackToTopRegistry.current
    val active = LocalRootBackToTopActive.current
    val currentCanScroll = rememberUpdatedState(canScrollBack)
    val currentScroll = rememberUpdatedState(scrollToTop)
    DisposableEffect(registry, active, owner, contentKey) {
        val dispose =
            if (active) {
                registry?.register(owner, contentKey, { currentCanScroll.value() }) { currentScroll.value() }
            } else {
                null
            }
        onDispose { dispose?.invoke() }
    }
}
