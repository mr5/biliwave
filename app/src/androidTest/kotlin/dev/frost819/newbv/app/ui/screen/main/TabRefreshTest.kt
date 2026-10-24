package dev.frost819.newbv.app.ui.screen.main

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.Text
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.LocalTabRefreshRegistry
import dev.frost819.newbv.app.ui.component.RegisterTabRefresh
import dev.frost819.newbv.app.ui.component.TabRefreshRegistry
import dev.frost819.newbv.app.ui.component.TopNav
import dev.frost819.newbv.app.ui.component.TopNavItem
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.component.rememberTabRefreshRegistry
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.data.datastore.HomeTopNavItem
import dev.frost819.newbv.data.datastore.LeftNaviItem
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 实际遥控/触摸双击、挂起刷新、单次loading、完成/失败提示与焦点不被刷新抢走。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class TabRefreshTest {
    @get:Rule val rule = createComposeRule()

    private data class TestTab(
        override val displayName: String,
    ) : TopNavItem

    @Test
    fun instantCategoryFocusHasNoSlidingCapsuleAfterTheFirstFrame() {
        rule.setContent {
            BVTheme(density = 2f, reduceMotion = false) {
                TopNav(
                    items = listOf(TestTab("动画"), TestTab("游戏"), TestTab("音乐")),
                    isLargePadding = true,
                    animateTransitions = false,
                )
            }
        }
        rule.onNodeWithText("动画").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        try {
            rule.onNodeWithText("游戏").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            rule.mainClock.advanceTimeByFrame()
            rule.onNodeWithText("游戏").assertIsFocused().assertIsSelected()
            val firstFrame = rule.onRoot().captureToImage().asAndroidBitmap()
            rule.mainClock.advanceTimeBy(500)
            val settled = rule.onRoot().captureToImage().asAndroidBitmap()
            assertThat(firstFrame.sameAs(settled)).isTrue()
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun remoteDoubleConfirmRefreshesOnceShowsLoadingAndConfirmsOnlyAfterSuccess() {
        val completion = CompletableDeferred<Boolean>()
        val messages = mutableListOf<String>()
        var requests = 0
        rule.setContent {
            val scope = rememberCoroutineScope()
            val registry = remember { TabRefreshRegistry(scope) { messages += it } }
            val requester = remember { FocusRequester() }
            CompositionLocalProvider(LocalTabRefreshRegistry provides registry) {
                RegisterTabRefresh(LeftNaviItem.Home, HomeTopNavItem.Recommend) {
                    requests++
                    completion.await()
                }
                BVTheme(density = 2f, reduceMotion = true) {
                    MainNavigation(
                        selectedSection = MainSection.Recommend,
                        sections = listOf(MainSection.Recommend),
                        avatar = "",
                        isLogin = false,
                        focusSaver = rememberFocusSaver(),
                        selectedFocusRequester = requester,
                        onSelect = {},
                        onDoubleClick = { registry.request(it.page, it.homeTab) },
                        refreshingSection = MainSection.Recommend.takeIf { registry.isRefreshing(it.page, it.homeTab) },
                        onEnterContent = { false },
                        onAccount = {},
                        onSettings = {},
                    )
                    LaunchedEffect(Unit) { requester.requestFocus() }
                }
            }
        }
        rule.onNodeWithText("推荐").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertThat(requests).isEqualTo(0) }
        // 另起一对，避免单击断言/设备调度消耗双击窗口。
        rule.onNodeWithText("推荐").performKeyInput {
            pressKey(Key.DirectionCenter)
            pressKey(Key.DirectionCenter)
        }
        rule.waitUntil(5_000) { requests == 1 }
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "正在刷新")).assertIsFocused()
        rule.runOnIdle { assertThat(messages).isEmpty() }
        rule.onNodeWithText("推荐").performKeyInput {
            pressKey(Key.DirectionCenter)
            pressKey(Key.DirectionCenter)
        }
        rule.runOnIdle { assertThat(requests).isEqualTo(1) }
        rule.runOnIdle { completion.complete(true) }
        rule.waitUntil(5_000) { messages.isNotEmpty() }
        rule.runOnIdle { assertThat(messages).containsExactly("已刷新") }
        rule.onNodeWithText("推荐").assertIsFocused().assertIsSelected()
    }

    @Test
    fun pointerDoubleClickShowsFailureAndNeverClaimsRefreshed() {
        val completion = CompletableDeferred<Boolean>()
        val messages = mutableListOf<String>()
        var requests = 0
        rule.setContent {
            val scope = rememberCoroutineScope()
            val registry = remember { TabRefreshRegistry(scope) { messages += it } }
            BVTheme(density = 2f, reduceMotion = true) {
                CompositionLocalProvider(LocalTabRefreshRegistry provides registry) {
                    RegisterTabRefresh(LeftNaviItem.Search) {
                        requests++
                        completion.await()
                    }
                    MainNavigation(
                        selectedSection = MainSection.Search,
                        sections = listOf(MainSection.Search),
                        avatar = "",
                        isLogin = false,
                        focusSaver = rememberFocusSaver(),
                        selectedFocusRequester = remember { FocusRequester() },
                        onSelect = {},
                        onDoubleClick = { registry.request(it.page) },
                        refreshingSection = MainSection.Search.takeIf { registry.isRefreshing(it.page) },
                        onEnterContent = { false },
                        onAccount = {},
                        onSettings = {},
                    )
                }
            }
        }
        rule.onNodeWithContentDescription("搜索").performTouchInput { click() }
        rule.runOnIdle { assertThat(requests).isEqualTo(0) }
        rule.onNodeWithContentDescription("搜索").performTouchInput { doubleClick() }
        rule.waitUntil(5_000) { requests == 1 }
        rule.onNodeWithContentDescription("搜索").assertIsFocused()
        rule.runOnIdle {
            assertThat(messages).isEmpty()
            completion.complete(false)
        }
        rule.waitUntil(5_000) { messages.isNotEmpty() }
        rule.runOnIdle { assertThat(messages).containsExactly("刷新失败，请重试") }
        rule.onNodeWithContentDescription("搜索").assertIsFocused()
    }

    @Test
    fun changingSelectionCancelsOldFeedbackAndAnOldDisposalCannotRemoveTheNewHandler() {
        val oldCompletion = CompletableDeferred<Boolean>()
        val messages = mutableListOf<String>()
        var oldRequests = 0
        var newRequests = 0
        lateinit var registry: TabRefreshRegistry
        var category by mutableStateOf("old")
        rule.setContent {
            val scope = rememberCoroutineScope()
            registry = remember { TabRefreshRegistry(scope) { messages += it } }
            CompositionLocalProvider(LocalTabRefreshRegistry provides registry) {
                val current = category
                RegisterTabRefresh(LeftNaviItem.UGC, current) {
                    if (current == "old") {
                        oldRequests++
                        oldCompletion.await()
                    } else {
                        newRequests++
                        true
                    }
                }
            }
        }
        rule.runOnIdle { registry.request(LeftNaviItem.UGC, "old") }
        rule.waitUntil(5_000) { oldRequests == 1 }
        rule.runOnIdle { category = "new" }
        rule.waitForIdle()
        rule.runOnIdle { oldCompletion.complete(true) }
        rule.runOnIdle {
            assertThat(messages).isEmpty()
            registry.request(LeftNaviItem.UGC, "new")
        }
        rule.waitUntil(5_000) { messages.isNotEmpty() }
        rule.runOnIdle {
            assertThat(newRequests).isEqualTo(1)
            assertThat(messages).containsExactly("已刷新")
        }
    }

    @Test
    fun aShortcutCancelsTheOldContentRefreshButKeepsTheRequestWaitingForItsOwnTarget() {
        val oldCompletion = CompletableDeferred<Boolean>()
        val messages = mutableListOf<String>()
        var oldRequests = 0
        var newRequests = 0
        lateinit var registry: TabRefreshRegistry
        rule.setContent {
            val scope = rememberCoroutineScope()
            registry = remember { TabRefreshRegistry(scope) { messages += it } }
        }
        rule.runOnIdle {
            registry.activate(LeftNaviItem.Personal, MainSection.History)
            registry.register(LeftNaviItem.Personal, "favorites") {
                oldRequests++
                oldCompletion.await()
            }
            registry.request(LeftNaviItem.Personal, "favorites")
        }
        rule.waitUntil(5_000) { oldRequests == 1 }
        rule.runOnIdle {
            registry.prepareTarget(LeftNaviItem.Personal, "history")
            assertThat(registry.isRefreshing(LeftNaviItem.Personal)).isFalse()
            registry.request(LeftNaviItem.Personal, "history")
            registry.prepareTarget(LeftNaviItem.Personal, "history")
            assertThat(registry.isRefreshing(LeftNaviItem.Personal, "history")).isTrue()
            oldCompletion.complete(true)
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertThat(messages).isEmpty()
            assertThat(newRequests).isEqualTo(0)
            registry.register(LeftNaviItem.Personal, "history") {
                newRequests++
                true
            }
        }
        rule.waitUntil(5_000) { messages.isNotEmpty() }
        rule.runOnIdle {
            assertThat(oldRequests).isEqualTo(1)
            assertThat(newRequests).isEqualTo(1)
            assertThat(messages).containsExactly("已刷新")
        }
    }

    @Test
    fun oldDisposalAfterNewRegistrationCannotDeleteTheNewAction() {
        val messages = mutableListOf<String>()
        var oldRequests = 0
        var newRequests = 0
        lateinit var registry: TabRefreshRegistry
        rule.setContent {
            val scope = rememberCoroutineScope()
            registry = remember { TabRefreshRegistry(scope) { messages += it } }
        }
        rule.runOnIdle {
            val oldDispose =
                registry.register(LeftNaviItem.UGC, "old") {
                    oldRequests++
                    false
                }
            registry.register(LeftNaviItem.UGC, "new") {
                newRequests++
                true
            }
            oldDispose()
            registry.request(LeftNaviItem.UGC, "new")
        }
        rule.waitUntil(5_000) { messages.isNotEmpty() }
        rule.runOnIdle {
            assertThat(oldRequests).isEqualTo(0)
            assertThat(newRequests).isEqualTo(1)
            assertThat(messages).containsExactly("已刷新")
        }
    }

    @Test
    fun sameTurnSelectionWaitsForTheMatchingHomeTabInsteadOfRefreshingTheOldFeed() {
        val messages = mutableListOf<String>()
        var recommendRequests = 0
        var popularRequests = 0
        var tab by mutableStateOf(HomeTopNavItem.Recommend)
        lateinit var registry: TabRefreshRegistry
        rule.setContent {
            val scope = rememberCoroutineScope()
            registry = remember { TabRefreshRegistry(scope) { messages += it } }
            CompositionLocalProvider(LocalTabRefreshRegistry provides registry) {
                val current = tab
                RegisterTabRefresh(LeftNaviItem.Home, current) {
                    if (current == HomeTopNavItem.Recommend) recommendRequests++ else popularRequests++
                    true
                }
            }
        }
        rule.runOnIdle {
            tab = HomeTopNavItem.Popular
            registry.request(LeftNaviItem.Home, HomeTopNavItem.Popular)
        }
        rule.waitUntil(5_000) { messages.isNotEmpty() }
        rule.runOnIdle {
            assertThat(recommendRequests).isEqualTo(0)
            assertThat(popularRequests).isEqualTo(1)
            assertThat(messages).containsExactly("已刷新")
        }
    }

    @Test
    fun navigatingAwayCancelsFeedbackBeforeTheOutgoingTransitionHasFinished() {
        val completion = CompletableDeferred<Boolean>()
        val messages = mutableListOf<String>()
        var requests = 0
        var mainDisposed = false
        lateinit var nav: NavHostController
        lateinit var registry: TabRefreshRegistry
        rule.setContent {
            nav = rememberNavController()
            NavHost(
                modifier = Modifier.fillMaxSize(),
                navController = nav,
                startDestination = "main",
                enterTransition = { fadeIn(tween(700)) },
                exitTransition = { fadeOut(tween(700)) },
            ) {
                composable("main") {
                    DisposableEffect(Unit) {
                        onDispose { mainDisposed = true }
                    }
                    registry = rememberTabRefreshRegistry { messages += it }
                    CompositionLocalProvider(LocalTabRefreshRegistry provides registry) {
                        RegisterTabRefresh(LeftNaviItem.Home, HomeTopNavItem.Recommend) {
                            requests++
                            completion.await()
                        }
                    }
                    Text("原页面")
                }
                composable("detail") { Text("详情页面") }
            }
        }
        rule.runOnIdle { registry.request(LeftNaviItem.Home, HomeTopNavItem.Recommend) }
        rule.waitUntil(5_000) { requests == 1 }
        rule.runOnIdle {
            assertThat(nav.getBackStackEntry("main").lifecycle.currentState).isEqualTo(Lifecycle.State.RESUMED)
            assertThat(registry.isRefreshing(LeftNaviItem.Home, HomeTopNavItem.Recommend)).isTrue()
        }
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnIdle { nav.navigate("detail") }
            rule.mainClock.advanceTimeByFrame()
            rule.runOnIdle {
                assertThat(
                    nav
                        .getBackStackEntry("main")
                        .lifecycle.currentState
                        .isAtLeast(Lifecycle.State.RESUMED),
                ).isFalse()
                assertThat(mainDisposed).isFalse()
                assertThat(registry.isRefreshing(LeftNaviItem.Home, HomeTopNavItem.Recommend)).isFalse()
                completion.complete(true)
            }
            rule.mainClock.advanceTimeBy(300)
            rule.runOnIdle { assertThat(messages).isEmpty() }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.waitForIdle()
        rule.runOnIdle { assertThat(messages).isEmpty() }
    }

    @Test
    fun contentTopTabsAlsoRequireDoubleConfirmAndKeepTheirOwnLoadingFeedback() {
        val tabs = listOf(TestTab("动画"), TestTab("音乐"))
        val completion = CompletableDeferred<Boolean>()
        val messages = mutableListOf<String>()
        var requests = 0
        rule.setContent {
            val scope = rememberCoroutineScope()
            val registry = remember { TabRefreshRegistry(scope) { messages += it } }
            var selected by remember { mutableStateOf<TopNavItem>(tabs.first()) }
            BVTheme(density = 2f, reduceMotion = true) {
                CompositionLocalProvider(LocalTabRefreshRegistry provides registry) {
                    RegisterTabRefresh(LeftNaviItem.UGC, selected) {
                        requests++
                        completion.await()
                    }
                    TopNav(
                        items = tabs,
                        selectedIndex = tabs.indexOfFirst { it == selected },
                        isLargePadding = true,
                        onSelectedChanged = { selected = it },
                        onDoubleClick = { registry.request(LeftNaviItem.UGC, it) },
                        refreshingItem = selected.takeIf { registry.isRefreshing(LeftNaviItem.UGC, it) },
                    )
                }
            }
        }
        // 直接向组内第二项请求焦点会先被focusRestorer的首次进入fallback接管；
        // 使用实际遥控Right移到第二项，并在刷新前确认目标，避免误测首项。
        rule.onNodeWithText("动画").performSemanticsAction(SemanticsActions.RequestFocus)
        rule.onNodeWithText("动画").assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        rule.onNodeWithText("音乐").assertIsFocused().assertIsSelected()
        val initialBounds = rule.onNodeWithText("音乐").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithText("音乐").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertThat(requests).isEqualTo(0) }
        rule.onNodeWithText("音乐").performKeyInput {
            pressKey(Key.DirectionCenter)
            pressKey(Key.DirectionCenter)
        }
        rule.waitUntil(5_000) { requests == 1 }
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "正在刷新")).assertIsFocused()
        rule.onNodeWithText("音乐").assertIsFocused().assertIsSelected()
        assertThat(rule.onNodeWithText("音乐").fetchSemanticsNode().boundsInRoot).isEqualTo(initialBounds)
        rule.runOnIdle {
            assertThat(messages).isEmpty()
            completion.complete(true)
        }
        rule.waitUntil(5_000) { messages.isNotEmpty() }
        rule.runOnIdle { assertThat(messages).containsExactly("已刷新") }
        rule.onNodeWithText("音乐").assertIsFocused().assertIsSelected()
        assertThat(rule.onNodeWithText("音乐").fetchSemanticsNode().boundsInRoot).isEqualTo(initialBounds)
    }
}
