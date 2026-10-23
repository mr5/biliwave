package dev.frost819.newbv.app.ui.screen.main

import android.os.SystemClock
import android.view.InputDevice
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.printToString
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.TopNav
import dev.frost819.newbv.app.ui.component.TopNavItem
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.data.datastore.HomeTopNavItem
import dev.frost819.newbv.data.datastore.LeftNaviItem
import dev.frost819.newbv.data.datastore.NavigationStyle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import android.view.KeyEvent as AndroidKeyEvent

/** 侧栏 / 文字导航的真实遥控语义、位置切换内容状态及减少运动行为。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class MainAppearanceTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun sideNavigationRetainsAllDestinationsPinnedOrderAndAccountActions() {
        var selected: MainSection? = null
        var accounts = 0
        var settings = 0
        rule.setContent {
            var section by remember { mutableStateOf(MainSection.Popular) }
            BVTheme(density = 2f) {
                MainNavigation(
                    selectedSection = section,
                    sections = MainSection.orderedForPreferences(HomeTopNavItem.Popular),
                    avatar = "",
                    isLogin = false,
                    style = NavigationStyle.Side,
                    sideExpanded = true,
                    focusSaver = rememberFocusSaver(),
                    selectedFocusRequester = remember { FocusRequester() },
                    onSelect = {
                        section = it
                        selected = it
                    },
                    onEnterContent = { false },
                    onAccount = { accounts++ },
                    onSettings = { settings++ },
                )
            }
        }
        val popularTop =
            rule
                .onNodeWithText("热门")
                .fetchSemanticsNode()
                .boundsInRoot.top
        val recommendTop =
            rule
                .onNodeWithText("推荐")
                .fetchSemanticsNode()
                .boundsInRoot.top
        assertThat(popularTop).isLessThan(recommendTop)
        MainSection.legacySections.forEach { section ->
            rule.onNodeWithText(section.label).assertIsDisplayed().performClick()
            rule.onNodeWithText(section.label).assertIsSelected()
            rule.runOnIdle { assertThat(selected).isEqualTo(section) }
        }
        rule.onNodeWithText("登录").performClick()
        rule.onNodeWithText("设置").performClick()
        rule.runOnIdle {
            assertThat(accounts).isEqualTo(1)
            assertThat(settings).isEqualTo(1)
        }
    }

    @Test
    fun turningTabIconsOffKeepsSearchAsTextAndPreservesAccountAndSettingsActions() {
        var selected: MainSection? = null
        rule.setContent {
            BVTheme(density = 2f) {
                MainNavigation(
                    selectedSection = MainSection.Recommend,
                    avatar = "",
                    isLogin = false,
                    showTabIcons = false,
                    focusSaver = rememberFocusSaver(),
                    selectedFocusRequester = remember { FocusRequester() },
                    onSelect = { selected = it },
                    onEnterContent = { false },
                    onAccount = {},
                    onSettings = {},
                )
            }
        }
        MainSection.legacySections.forEach { rule.onNodeWithText(it.label).assertIsDisplayed() }
        rule.onNodeWithText("搜索").performSemanticsAction(SemanticsActions.RequestFocus)
        rule.onNodeWithText("搜索").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertThat(selected).isEqualTo(MainSection.Search) }
        rule.onNodeWithContentDescription("登录").assertIsDisplayed()
        rule.onNodeWithContentDescription("设置").assertIsDisplayed()
    }

    @Test
    fun sideOverlayDoesNotShiftContentAndLeftReturnsOnlyAfterTheRowBoundary() {
        val style = mutableStateOf(NavigationStyle.Side)
        var childConsumed = 0
        var contentActions = 0
        var boundaryExpandRequests = 0
        var badgeExpandRequests = 0
        var dismisses = 0
        var enterRequests = 0
        var selections = 0
        val expandedState = mutableStateOf(true)
        val enterContentState = mutableStateOf(false)
        lateinit var rootView: View
        rule.setContent {
            rootView = LocalView.current
            val navigationRequester = remember { FocusRequester() }
            val contentRequester = remember { FocusRequester() }
            val focusSaver = rememberFocusSaver()
            var expanded by expandedState
            var enterContent by enterContentState
            LaunchedEffect(enterContent, expanded) {
                if (enterContent && !expanded) {
                    withFrameNanos { }
                    contentRequester.requestFocus()
                    enterContent = false
                }
            }
            BVTheme(density = 2f, reduceMotion = true) {
                MainNavigationLayout(
                    modifier = Modifier.fillMaxSize(),
                    style = style.value,
                    sideExpanded = expanded,
                    contentFocusRequester = contentRequester,
                    onReturnToNavigation = {
                        boundaryExpandRequests++
                        expanded = true
                        true
                    },
                    navigation = {
                        MainNavigation(
                            selectedSection = MainSection.Popular,
                            avatar = "",
                            isLogin = false,
                            style = style.value,
                            sideExpanded = expanded,
                            focusSaver = focusSaver,
                            selectedFocusRequester = navigationRequester,
                            onSelect = { selections++ },
                            onSideExpand = {
                                badgeExpandRequests++
                                expanded = true
                            },
                            onSideDismiss = {
                                dismisses++
                                expanded = false
                                enterContent = true
                            },
                            onEnterContent = {
                                enterRequests++
                                expanded = false
                                enterContent = true
                                true
                            },
                            onAccount = {},
                            onSettings = {},
                        )
                    },
                ) {
                    var count by remember { mutableStateOf(0) }
                    Row(Modifier.padding(20.dp)) {
                        Button(onClick = {
                            count++
                            contentActions++
                        }) { Text("计数 $count") }
                        Button(
                            modifier =
                                Modifier.onPreviewKeyEvent { event ->
                                    if (event.key == Key.DirectionLeft &&
                                        event.type == KeyEventType.KeyDown &&
                                        childConsumed == 0
                                    ) {
                                        childConsumed++
                                        true
                                    } else {
                                        false
                                    }
                                },
                            onClick = {},
                        ) { Text("第二项") }
                    }
                }
            }
        }
        awaitFocus("热门")
        rule.onNodeWithText("热门").performKeyInput { pressKey(Key.DirectionRight) }
        awaitFocus("计数 0")
        rule.onNodeWithText("计数 0").performKeyInput {
            pressKey(Key.DirectionCenter)
            pressKey(Key.DirectionRight)
        }
        awaitFocus("第二项")
        rule.onNodeWithText("第二项").performKeyInput { pressKey(Key.DirectionLeft) }
        rule.onNodeWithText("第二项").assertIsFocused()
        rule.runOnIdle { assertThat(childConsumed).isEqualTo(1) }
        rule.onNodeWithText("第二项").performKeyInput { pressKey(Key.DirectionLeft) }
        awaitFocus("计数 1")
        val contentLeft =
            rule
                .onNodeWithText("计数 1")
                .fetchSemanticsNode()
                .boundsInRoot.left
        // 单独验证普通 Left 的边界、覆盖层位置和 Right 恢复，不混入合法的菜单确认。
        rule.onNodeWithText("计数 1").performKeyInput { pressKey(Key.DirectionLeft) }
        try {
            awaitFocus("热门")
        } catch (cause: ComposeTimeoutException) {
            val state =
                rule.runOnIdle {
                    "boundaryExpandRequests=$boundaryExpandRequests badgeExpandRequests=$badgeExpandRequests " +
                        "dismisses=$dismisses enterRequests=$enterRequests selections=$selections " +
                        "expanded=${expandedState.value} enterContent=${enterContentState.value} " +
                        "childConsumed=$childConsumed contentActions=$contentActions autoAdvance=${rule.mainClock.autoAdvance}"
                }
            val overlay =
                rule
                    .onAllNodesWithTag("side_navigation_overlay", useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .joinToString { "id=${it.id} bounds=${it.boundsInRoot}" }
                    .ifEmpty { "absent" }
            val focused = rule.onAllNodes(isFocused(), useUnmergedTree = true).printToString()
            val tree = rule.onRoot(useUnmergedTree = true).printToString(maxDepth = 20)
            throw AssertionError(
                "Expected 热门 focus after plain boundary Left. $state\noverlay=$overlay\nfocused=$focused\ntree=$tree",
                cause,
            )
        }
        rule.onNodeWithText("计数 2").assertDoesNotExist()
        assertThat(
            rule
                .onNodeWithText("计数 1")
                .fetchSemanticsNode()
                .boundsInRoot.left,
        ).isEqualTo(contentLeft)
        rule.onNodeWithText("热门").performKeyInput { pressKey(Key.DirectionRight) }
        awaitFocus("计数 1")
        // 同一次 UI 调用分发标准原生按键，不让两键之间主循环运行异步焦点 effect。
        val expansionsBeforeBatch = rule.runOnIdle { boundaryExpandRequests }
        var leftDownHandled = false
        var centerDownHandled = false
        rule.runOnUiThread {
            listOf(AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_CENTER).forEach { code ->
                val downTime = SystemClock.uptimeMillis()
                listOf(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.ACTION_UP).forEach { action ->
                    val event = AndroidKeyEvent(downTime, SystemClock.uptimeMillis(), action, code, 0)
                    event.source = InputDevice.SOURCE_DPAD
                    val handled = rootView.dispatchKeyEvent(event)
                    if (action == AndroidKeyEvent.ACTION_DOWN) {
                        when (code) {
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> leftDownHandled = handled
                            AndroidKeyEvent.KEYCODE_DPAD_CENTER -> centerDownHandled = handled
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertThat(leftDownHandled).isTrue()
            assertThat(centerDownHandled).isTrue()
            assertThat(boundaryExpandRequests).isEqualTo(expansionsBeforeBatch + 1)
            assertThat(contentActions).isEqualTo(1)
        }
        rule.onNodeWithText("计数 2").assertDoesNotExist()
        // 合并按键的最终焦点由导航的合法确认决定；这里只证明旧内容未被误点。
        rule.runOnIdle { style.value = NavigationStyle.Top }
        rule.onNodeWithText("计数 1").assertIsDisplayed()
        rule.runOnIdle { style.value = NavigationStyle.Side }
        rule.onNodeWithText("计数 1").assertIsDisplayed()
    }

    @Test
    fun sideConfirmNeverFocusesOrClicksAnOutgoingPageAndSameHomeTabSwitchUsesTheNewProvider() {
        var recommendClicks = 0
        var popularClicks = 0
        var discoverClicks = 0
        rule.setContent {
            var section by remember { mutableStateOf(MainSection.Recommend) }
            var displayedHomeTab by remember { mutableStateOf(HomeTopNavItem.Recommend) }
            var expanded by remember { mutableStateOf(true) }
            var enterContent by remember { mutableStateOf(false) }
            val navigationRequester = remember { FocusRequester() }
            val contentRequester = remember { FocusRequester() }
            val focusSaver = rememberFocusSaver()
            val transition = updateTransition(section.page, label = "test-main-pages")
            val homeTabs = rememberSaveableStateHolder()
            RequestMainContentFocus(
                pending = enterContent,
                sideExpanded = expanded,
                pageTransition = transition,
                contentFocusRequester = contentRequester,
                navigationFocusRequester = navigationRequester,
                onComplete = { enterContent = false },
            )
            BVTheme(density = 2f) {
                MainNavigationLayout(
                    modifier = Modifier.fillMaxSize(),
                    style = NavigationStyle.Side,
                    sideExpanded = expanded,
                    contentEntryBlocked = enterContent && !transition.isSettled,
                    contentFocusRequester = contentRequester,
                    onReturnToNavigation = {
                        expanded = true
                        true
                    },
                    navigation = {
                        MainNavigation(
                            selectedSection = section,
                            avatar = "",
                            isLogin = false,
                            focusSaver = focusSaver,
                            selectedFocusRequester = navigationRequester,
                            style = NavigationStyle.Side,
                            sideExpanded = expanded,
                            onSideExpand = { expanded = true },
                            onSideDismiss = {
                                expanded = false
                                enterContent = true
                            },
                            onSelect = { requested ->
                                requested.homeTab?.let { displayedHomeTab = it }
                                section = requested
                            },
                            onEnterContent = {
                                expanded = false
                                enterContent = true
                                true
                            },
                            onAccount = {},
                            onSettings = {},
                        )
                    },
                ) {
                    transition.AnimatedContent(
                        transitionSpec = { fadeIn(tween(700)) togetherWith fadeOut(tween(700)) },
                    ) { page ->
                        if (page == LeftNaviItem.Home) {
                            // 与全局 HomeContent 相同：同页 Tab 用独立保存区，不叠加第二层转场。
                            homeTabs.SaveableStateProvider(displayedHomeTab) {
                                if (displayedHomeTab == HomeTopNavItem.Popular) {
                                    Button(onClick = { popularClicks++ }) { Text("热门内容") }
                                } else {
                                    Button(onClick = { recommendClicks++ }) { Text("推荐内容") }
                                }
                            }
                        } else {
                            Button(onClick = { discoverClicks++ }) { Text("发现内容") }
                        }
                    }
                }
            }
        }
        awaitFocus("推荐")
        rule.onNodeWithText("推荐").performKeyInput { pressKey(Key.DirectionRight) }
        awaitFocus("推荐内容")
        rule.onNodeWithText("推荐内容").performKeyInput {
            pressKey(Key.DirectionCenter)
            pressKey(Key.DirectionLeft)
        }
        awaitFocus("推荐")
        rule.onNodeWithText("热门").performSemanticsAction(SemanticsActions.RequestFocus)
        rule.onNodeWithText("热门").performKeyInput { pressKey(Key.DirectionCenter) }
        awaitFocus("热门内容")
        rule.onNodeWithText("推荐内容").assertDoesNotExist()
        rule.onNodeWithText("热门内容").performKeyInput { pressKey(Key.DirectionLeft) }
        awaitFocus("热门")
        rule.onNodeWithText("发现").performSemanticsAction(SemanticsActions.RequestFocus)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("发现").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.mainClock.advanceTimeBy(64)
        rule.onNodeWithText("热门内容").assertIsNotFocused()
        rule.onNodeWithText("发现").assertIsFocused()
        // 转场中再次确认只能打开当前栏目入口，不能误点尚在退场的热门卡。
        rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.mainClock.advanceTimeBy(64)
        rule.onNodeWithText("发现").assertIsFocused()
        rule.onNodeWithText("发现").performKeyInput { pressKey(Key.DirectionRight) }
        rule.mainClock.advanceTimeBy(900)
        rule.mainClock.autoAdvance = true
        awaitFocus("发现内容")
        rule.onNodeWithText("发现内容").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle {
            assertThat(recommendClicks).isEqualTo(1)
            assertThat(popularClicks).isEqualTo(0)
            assertThat(discoverClicks).isEqualTo(1)
        }
    }

    private fun awaitFocus(text: String) {
        rule.waitUntil(5_000) {
            runCatching {
                rule
                    .onNodeWithText(
                        text,
                    ).fetchSemanticsNode()
                    .config
                    .getOrElse(SemanticsProperties.Focused) { false }
            }.getOrDefault(false)
        }
        rule.onNodeWithText(text).assertIsFocused()
    }

    @Test
    fun reducedMotionInheritedByNestedThemeSnapsRealTabPaddingWithoutWaitingForTheSpring() {
        val large = mutableStateOf(true)
        rule.setContent {
            BVTheme(density = 2f, reduceMotion = true) {
                BVTheme(density = 2f) {
                    Box(Modifier.fillMaxSize()) {
                        TopNav(items = listOf(SampleTab), isLargePadding = large.value)
                    }
                }
            }
        }
        val before =
            rule
                .onNodeWithText("测试内容")
                .fetchSemanticsNode()
                .boundsInRoot.top
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { large.value = false }
        rule.mainClock.advanceTimeByFrame()
        val after =
            rule
                .onNodeWithText("测试内容")
                .fetchSemanticsNode()
                .boundsInRoot.top
        assertThat(before - after).isWithin(0.5f).of(12f)
        rule.mainClock.autoAdvance = true
    }

    private object SampleTab : TopNavItem {
        override val displayName = "测试内容"
    }
}
