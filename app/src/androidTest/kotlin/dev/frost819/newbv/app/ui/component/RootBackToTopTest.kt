package dev.frost819.newbv.app.ui.component

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.data.datastore.LeftNaviItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 验证真实纵向回顶、事务防重入及离场注册隔离，不需要账户与网络。 */
@RunWith(AndroidJUnit4::class)
class RootBackToTopTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun hostBackHandlerClearsArmedExitWhenReturningGridToTop() {
        lateinit var dispatcher: OnBackPressedDispatcher
        lateinit var scope: CoroutineScope
        lateinit var grid: LazyGridState
        var exits = 0
        var focusRequests = 0
        rule.setContent {
            dispatcher = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            scope = rememberCoroutineScope()
            grid = rememberLazyGridState()
            val registry = remember { RootBackToTopRegistry(scope) { focusRequests++ } }
            val handleBack =
                rememberDoublePressExit(
                    onExit = { exits++ },
                    message = "再按一次退出",
                    // 用长窗口确保回顶后的首次返回不能靠计时自然过期而通过。
                    intervalMs = 60_000L,
                    resetKey = { LeftNaviItem.Home to registry.identity },
                    consumeBack = { registry.consumeBack(LeftNaviItem.Home) },
                )
            BackHandler { handleBack() }
            CompositionLocalProvider(LocalRootBackToTopRegistry provides registry) {
                RegisterRootBackToTop(
                    LeftNaviItem.Home,
                    canScrollBack = { grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > 0 },
                ) { grid.scrollToItem(0) }
                LazyVerticalGrid(GridCells.Fixed(1), Modifier.height(200.dp), state = grid) {
                    items(50) { Box(Modifier.height(50.dp)) }
                }
            }
        }
        rule.runOnIdle {
            // 首先在顶部真实分发返回，建立尚未过期的退出准备。
            dispatcher.onBackPressed()
            assertThat(exits).isEqualTo(0)
            scope.launch { grid.scrollToItem(20, 17) }
        }
        rule.waitUntil { grid.firstVisibleItemIndex == 20 && grid.firstVisibleItemScrollOffset == 17 }
        rule.runOnIdle {
            dispatcher.onBackPressed()
            assertThat(exits).isEqualTo(0)
        }
        rule.waitUntil { grid.firstVisibleItemIndex == 0 && grid.firstVisibleItemScrollOffset == 0 }
        rule.runOnIdle {
            assertThat(focusRequests).isEqualTo(1)
            assertThat(exits).isEqualTo(0)
            // 到顶后的第一下必须重新准备退出；只有紧接的第二下才能退出。
            dispatcher.onBackPressed()
            assertThat(exits).isEqualTo(0)
            dispatcher.onBackPressed()
            assertThat(exits).isEqualTo(1)
        }
    }

    @Test
    fun scrolledGridReachesRealFirstItemBeforeExitCanStart() {
        lateinit var registry: RootBackToTopRegistry
        var top = false
        var focusRequests = 0
        rule.setContent {
            val scope = rememberCoroutineScope()
            val grid = rememberLazyGridState(initialFirstVisibleItemIndex = 20)
            registry = remember { RootBackToTopRegistry(scope) { focusRequests++ } }
            CompositionLocalProvider(LocalRootBackToTopRegistry provides registry) {
                RegisterRootBackToTop(
                    LeftNaviItem.Home,
                    canScrollBack = { grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > 0 },
                ) {
                    grid.scrollToItem(0)
                    top = grid.firstVisibleItemIndex == 0 && grid.firstVisibleItemScrollOffset == 0
                }
                LazyVerticalGrid(GridCells.Fixed(1), Modifier.height(200.dp), state = grid) {
                    items(50) { Box(Modifier.height(50.dp)) }
                }
            }
        }
        rule.runOnIdle { assertThat(registry.consumeBack(LeftNaviItem.Home)).isTrue() }
        rule.waitUntil { top }
        rule.runOnIdle {
            assertThat(focusRequests).isEqualTo(1)
            assertThat(registry.consumeBack(LeftNaviItem.Home)).isFalse()
        }
    }

    @Test
    fun repeatedBackDuringScrollIsConsumedAndOldDisposalCannotRemoveNewPage() {
        lateinit var registry: RootBackToTopRegistry
        val completion = CompletableDeferred<Unit>()
        var starts = 0
        rule.setContent {
            val scope = rememberCoroutineScope()
            registry = remember { RootBackToTopRegistry(scope) {} }
        }
        rule.runOnIdle {
            val disposeOld =
                registry.register(LeftNaviItem.Home, "old", { true }) {
                    starts++
                    completion.await()
                }
            assertThat(registry.consumeBack(LeftNaviItem.Home)).isTrue()
            assertThat(registry.consumeBack(LeftNaviItem.Home)).isTrue()
            registry.register(LeftNaviItem.Personal, "current", { true }) { starts++ }
            disposeOld()
            assertThat(registry.consumeBack(LeftNaviItem.Home)).isFalse()
            assertThat(registry.consumeBack(LeftNaviItem.Personal)).isTrue()
        }
        rule.waitForIdle()
        rule.runOnIdle { assertThat(starts).isEqualTo(2) }
    }

    @Test
    fun outgoingAnimatedContentCannotReplaceActiveRegistration() {
        lateinit var registry: RootBackToTopRegistry
        var scrolls = 0
        rule.setContent {
            val scope = rememberCoroutineScope()
            registry = remember { RootBackToTopRegistry(scope) {} }
            CompositionLocalProvider(LocalRootBackToTopRegistry provides registry) {
                RegisterRootBackToTop(LeftNaviItem.Home, "current", { true }) { scrolls++ }
                CompositionLocalProvider(LocalRootBackToTopActive provides false) {
                    RegisterRootBackToTop(LeftNaviItem.Home, "old", { true }) { scrolls += 100 }
                }
            }
        }
        rule.runOnIdle { assertThat(registry.consumeBack(LeftNaviItem.Home)).isTrue() }
        rule.waitForIdle()
        rule.runOnIdle { assertThat(scrolls).isEqualTo(1) }
    }
}
