package dev.frost819.newbv.app.ui.screen.main

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.printToString
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.component.rememberShortcutTabSelection
import dev.frost819.newbv.app.ui.navigation.HomeRoute
import dev.frost819.newbv.app.ui.navigation.PgcIndexRoute
import dev.frost819.newbv.app.ui.navigation.VideoDetailRoute
import dev.frost819.newbv.biliapi.entity.pgc.PgcType
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.data.datastore.HomeTopNavItem
import dev.frost819.newbv.data.datastore.LeftNaviItem
import dev.frost819.newbv.data.datastore.NavigationStyle
import dev.frost819.newbv.data.datastore.PersonalTopNavItem
import dev.frost819.newbv.data.datastore.TabConfiguration
import kotlinx.coroutines.flow.first
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** 真实快捷选择器、NavHost 与主导航的状态和遥控回归；不把 fixture 当网络或 Cheers 分类证据。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class MainShortcutNavigationTest {
    @get:Rule val rule = createComposeRule()

    private fun actionMatcher(label: String): SemanticsMatcher = hasText(label) or hasContentDescription(label)

    private fun sectionMatcher(section: MainSection): SemanticsMatcher = actionMatcher(section.label)

    private fun awaitFocus(matcher: SemanticsMatcher) {
        rule.waitUntil(5_000) {
            runCatching { rule.onNode(matcher and isFocused()).isDisplayed() }.getOrDefault(false)
        }
        rule.onNode(matcher and isFocused()).assertIsFocused().assertIsDisplayed()
    }

    private fun awaitDisplayedText(text: String) {
        try {
            rule.waitUntil(5_000) {
                runCatching { rule.onNodeWithText(text).isDisplayed() }.getOrDefault(false)
            }
        } catch (cause: ComposeTimeoutException) {
            val bounds =
                rule
                    .onAllNodes(hasText(text), useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .joinToString { "id=${it.id} bounds=${it.boundsInRoot}" }
                    .ifEmpty { "absent" }
            val tree = rule.onRoot(useUnmergedTree = true).printToString(maxDepth = 20)
            throw AssertionError("Expected visible text=$text; bounds=$bounds\ntree=$tree", cause)
        }
        rule.onNodeWithText(text).assertIsDisplayed()
    }

    private fun press(
        matcher: SemanticsMatcher,
        key: Key,
    ) {
        rule.onNode(matcher and isFocused()).performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    /** Fixture 控件也须具备真实指针入口；performClick 在当前 Compose 版本发送触摸事件。 */
    @Composable
    private fun FixtureButton(
        label: String,
        onClick: () -> Unit,
    ) {
        Button(modifier = Modifier.touchClickable(onClick), onClick = onClick) { Text(label) }
    }

    @Composable
    private fun RequestLaidOutNavigationFocus(
        requester: FocusRequester,
        laidOut: Boolean,
    ) {
        val window = LocalWindowInfo.current
        LaunchedEffect(requester, laidOut) {
            if (!laidOut) return@LaunchedEffect
            snapshotFlow { window.isWindowFocused }.first { it }
            repeat(60) {
                withFrameNanos { }
                if (runCatching { requester.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            }
        }
    }

    @Test
    fun detailRoundTripKeepsLocalPersonalSelectionAndOnlyANewSerialReplaysHistory() {
        val requests = mutableListOf<Pair<PersonalTopNavItem, Boolean>>()
        val disposals = AtomicInteger()
        val localClicks = AtomicInteger()
        lateinit var nav: NavHostController
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                var serial by rememberSaveable { mutableStateOf(1L) }
                nav = rememberNavController()
                NavHost(nav, startDestination = HomeRoute, modifier = Modifier.fillMaxSize()) {
                    composable<HomeRoute> {
                        DisposableEffect(Unit) { onDispose { disposals.incrementAndGet() } }
                        val selected =
                            rememberShortcutTabSelection(
                                PersonalTopNavItem.ToView,
                                PersonalTopNavItem.History,
                                serial,
                            ) { tab, changed -> requests += tab to changed }
                        Column(Modifier.fillMaxSize()) {
                            Text("当前栏目：${selected.value.name}")
                            FixtureButton("本地选择收藏") {
                                localClicks.incrementAndGet()
                                selected.value = PersonalTopNavItem.Favorite
                            }
                            FixtureButton("打开视频详情") { nav.navigate(VideoDetailRoute(aid = 170001)) }
                            FixtureButton("重新请求历史") { serial++ }
                        }
                    }
                    composable<VideoDetailRoute> {
                        FixtureButton("返回原栏目") { nav.popBackStack() }
                    }
                }
            }
        }
        awaitDisplayedText("当前栏目：History")
        rule.onNodeWithText("本地选择收藏").performClick()
        rule.runOnIdle { assertThat(localClicks.get()).isEqualTo(1) }
        awaitDisplayedText("当前栏目：Favorite")
        rule.onNodeWithText("打开视频详情").performClick()
        awaitDisplayedText("返回原栏目")
        rule.waitUntil(5_000) { disposals.get() == 1 }
        rule.runOnIdle {
            assertThat(nav.currentBackStackEntry?.toRoute<VideoDetailRoute>()).isEqualTo(VideoDetailRoute(aid = 170001))
            assertThat(requests).containsExactly(PersonalTopNavItem.History to false)
        }
        rule.onNodeWithText("返回原栏目").performClick()
        awaitDisplayedText("当前栏目：Favorite")
        rule.runOnIdle { assertThat(requests).containsExactly(PersonalTopNavItem.History to false) }
        rule.onNodeWithText("重新请求历史").performClick()
        awaitDisplayedText("当前栏目：History")
        rule.runOnIdle {
            assertThat(requests)
                .containsExactly(PersonalTopNavItem.History to false, PersonalTopNavItem.History to true)
                .inOrder()
        }
    }

    @Test
    fun saveableMainPageSlotKeepsPgcSelectionAndItsConsumedSerialAfterDisposal() {
        val requests = mutableListOf<Pair<PgcType, Boolean>>()
        val disposals = AtomicInteger()
        val localClicks = AtomicInteger()
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                val holder = rememberSaveableStateHolder()
                var page by rememberSaveable { mutableStateOf(LeftNaviItem.PGC) }
                var serial by rememberSaveable { mutableStateOf(7L) }
                Column(Modifier.fillMaxSize()) {
                    FixtureButton("切换主页面") {
                        page = if (page == LeftNaviItem.PGC) LeftNaviItem.Home else LeftNaviItem.PGC
                    }
                    FixtureButton("重新请求番剧") { serial++ }
                    holder.SaveableStateProvider(page) {
                        if (page == LeftNaviItem.PGC) {
                            DisposableEffect(Unit) { onDispose { disposals.incrementAndGet() } }
                            val selected =
                                rememberShortcutTabSelection(PgcType.Anime, PgcType.Anime, serial) { tab, changed ->
                                    requests += tab to changed
                                }
                            Column(Modifier.fillMaxWidth()) {
                                Text("当前PGC：${selected.value.name}")
                                FixtureButton("本地选择电影") {
                                    localClicks.incrementAndGet()
                                    selected.value = PgcType.Movie
                                }
                            }
                        } else {
                            Text("首页内容")
                        }
                    }
                }
            }
        }
        awaitDisplayedText("当前PGC：Anime")
        rule.onNodeWithText("本地选择电影").performClick()
        rule.runOnIdle { assertThat(localClicks.get()).isEqualTo(1) }
        awaitDisplayedText("当前PGC：Movie")
        rule.onNodeWithText("切换主页面").performClick()
        awaitDisplayedText("首页内容")
        rule.runOnIdle { assertThat(disposals.get()).isEqualTo(1) }
        rule.onNodeWithText("切换主页面").performClick()
        awaitDisplayedText("当前PGC：Movie")
        rule.runOnIdle { assertThat(requests).containsExactly(PgcType.Anime to false) }
        rule.onNodeWithText("重新请求番剧").performClick()
        awaitDisplayedText("当前PGC：Anime")
        rule.runOnIdle {
            assertThat(requests).containsExactly(PgcType.Anime to false, PgcType.Anime to true).inOrder()
        }
    }

    @Test
    fun animeAndCinemaConfirmationSelectDifferentPgcTypesInTheSharedPageSlot() {
        val requests = mutableListOf<PgcType>()
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                var section by rememberSaveable { mutableStateOf(MainSection.Cinema) }
                var serial by rememberSaveable { mutableStateOf(0L) }
                val selected =
                    rememberShortcutTabSelection(PgcType.Anime, section.pgcType, serial) { type, _ ->
                        requests += type
                    }
                Column(Modifier.fillMaxSize()) {
                    Text("入口分区：${selected.value.name}")
                    FixtureButton("确认番剧入口") {
                        section = MainSection.Anime
                        serial++
                    }
                    FixtureButton("确认影视入口") {
                        section = MainSection.Cinema
                        serial++
                    }
                    FixtureButton("本地选择纪录片") { selected.value = PgcType.Documentary }
                }
            }
        }
        awaitDisplayedText("入口分区：Movie")
        rule.onNodeWithText("确认番剧入口").performClick()
        awaitDisplayedText("入口分区：Anime")
        rule.onNodeWithText("确认影视入口").performClick()
        awaitDisplayedText("入口分区：Movie")
        rule.onNodeWithText("本地选择纪录片").performClick()
        awaitDisplayedText("入口分区：Documentary")
        rule.onNodeWithText("确认影视入口").performClick()
        awaitDisplayedText("入口分区：Movie")
        rule.runOnIdle {
            assertThat(requests)
                .containsExactly(PgcType.Movie, PgcType.Anime, PgcType.Movie, PgcType.Movie)
                .inOrder()
        }
    }

    @Test
    fun findMoviesOpensTheRealMovieIndexOnceAndBackKeepsTheOriginalMainSelection() {
        lateinit var nav: NavHostController
        val controls = mutableListOf<String>()
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                nav = rememberNavController()
                NavHost(nav, startDestination = HomeRoute, modifier = Modifier.fillMaxSize()) {
                    composable<HomeRoute> {
                        var selected by rememberSaveable { mutableStateOf(MainSection.Recommend) }
                        val requester = remember { FocusRequester() }
                        var laidOut by remember { mutableStateOf(false) }
                        Column(Modifier.fillMaxSize()) {
                            MainNavigation(
                                selectedSection = selected,
                                sections = listOf(MainSection.Recommend, MainSection.FindMovies, MainSection.Search),
                                avatar = "",
                                isLogin = false,
                                focusSaver = rememberFocusSaver(),
                                selectedFocusRequester = requester,
                                modifier = Modifier.fillMaxWidth().onGloballyPositioned { laidOut = true },
                                onSelect = {
                                    if (it.isIndexShortcut) controls += "open"
                                    if (!nav.openMainIndexShortcut(it)) selected = it
                                },
                                onEnterContent = { false },
                                onAccount = {},
                                onSettings = {},
                            )
                            Text("原内容：${selected.name}")
                        }
                        RequestLaidOutNavigationFocus(requester, laidOut)
                    }
                    composable<PgcIndexRoute> { entry ->
                        Column(Modifier.fillMaxSize()) {
                            Text("真实索引：${entry.toRoute<PgcIndexRoute>().type}")
                            FixtureButton("再次打开同一索引") {
                                controls += "repeat"
                                nav.openMainIndexShortcut(MainSection.FindMovies)
                            }
                            FixtureButton("返回原主页面") {
                                controls += "back"
                                nav.popBackStack()
                            }
                        }
                    }
                }
            }
        }
        awaitFocus(sectionMatcher(MainSection.Recommend))
        press(sectionMatcher(MainSection.Recommend), Key.DirectionRight)
        awaitFocus(sectionMatcher(MainSection.FindMovies))
        press(sectionMatcher(MainSection.FindMovies), Key.DirectionCenter)
        awaitDisplayedText("真实索引：Movie")
        rule.onNodeWithText("再次打开同一索引").performClick()
        rule.runOnIdle {
            assertThat(controls).containsExactly("open", "repeat").inOrder()
            assertThat(nav.currentBackStackEntry?.toRoute<PgcIndexRoute>()).isEqualTo(PgcIndexRoute(PgcType.Movie.name))
            assertThat(nav.previousBackStackEntry?.destination?.hasRoute<HomeRoute>()).isTrue()
        }
        rule.onNodeWithText("返回原主页面").performClick()
        rule.runOnIdle { assertThat(controls).containsExactly("open", "repeat", "back").inOrder() }
        awaitDisplayedText("原内容：Recommend")
        rule.onNode(sectionMatcher(MainSection.Recommend)).assertIsSelected()
        rule.runOnIdle {
            assertThat(nav.currentBackStackEntry?.destination?.hasRoute<HomeRoute>()).isTrue()
            assertThat(nav.previousBackStackEntry).isNull()
        }
    }

    @Test
    fun topNavigationDpadTraversesAllFifteenConfiguredEntriesAndSearchThenReturnsToTheStart() {
        val sections = navigationSectionsForPreferences(TabConfiguration(hidden = emptySet()), HomeTopNavItem.Recommend)
        val selections = mutableListOf<MainSection>()
        var settingsCalls = 0
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 4f, reduceMotion = true) {
                var selected by remember { mutableStateOf(sections.first()) }
                val requester = remember { FocusRequester() }
                var laidOut by remember { mutableStateOf(false) }
                MainNavigation(
                    selectedSection = selected,
                    sections = sections,
                    avatar = "",
                    isLogin = false,
                    focusSaver = rememberFocusSaver(),
                    selectedFocusRequester = requester,
                    modifier = Modifier.fillMaxWidth().onGloballyPositioned { laidOut = true },
                    onSelect = {
                        selected = it
                        selections += it
                    },
                    onEnterContent = { false },
                    onAccount = {},
                    onSettings = { settingsCalls++ },
                )
                RequestLaidOutNavigationFocus(requester, laidOut)
            }
        }
        assertThat(sections).hasSize(16)
        awaitFocus(sectionMatcher(sections.first()))
        sections.forEachIndexed { index, section ->
            awaitFocus(sectionMatcher(section))
            press(sectionMatcher(section), Key.DirectionCenter)
            rule.onNode(sectionMatcher(section)).assertIsSelected()
            if (index < sections.lastIndex) press(sectionMatcher(section), Key.DirectionRight)
        }
        rule.onNode(sectionMatcher(sections.first())).assertIsNotDisplayed()
        press(sectionMatcher(MainSection.Search), Key.DirectionRight)
        awaitFocus(actionMatcher("设置"))
        press(actionMatcher("设置"), Key.DirectionCenter)
        press(actionMatcher("设置"), Key.DirectionLeft)
        sections.asReversed().forEachIndexed { index, section ->
            awaitFocus(sectionMatcher(section))
            if (index < sections.lastIndex) press(sectionMatcher(section), Key.DirectionLeft)
        }
        rule.runOnIdle {
            assertThat(selections).containsExactlyElementsIn(sections).inOrder()
            assertThat(settingsCalls).isEqualTo(1)
        }
    }

    @Test
    fun sideNavigationDpadScrollsThroughAllConfiguredEntriesToSettingsWithoutSelectingOnFocus() {
        val sections = navigationSectionsForPreferences(TabConfiguration(hidden = emptySet()), HomeTopNavItem.Recommend)
        val selections = mutableListOf<MainSection>()
        var settingsCalls = 0
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                MainNavigation(
                    selectedSection = sections.first(),
                    sections = sections,
                    style = NavigationStyle.Side,
                    sideExpanded = true,
                    avatar = "",
                    isLogin = false,
                    focusSaver = rememberFocusSaver(),
                    selectedFocusRequester = remember { FocusRequester() },
                    modifier = Modifier.fillMaxSize(),
                    onSelect = { selections += it },
                    onEnterContent = { false },
                    onAccount = {},
                    onSettings = { settingsCalls++ },
                )
            }
        }
        awaitFocus(sectionMatcher(sections.first()))
        sections.forEachIndexed { index, section ->
            awaitFocus(sectionMatcher(section))
            if (index < sections.lastIndex) press(sectionMatcher(section), Key.DirectionDown)
        }
        press(sectionMatcher(MainSection.Search), Key.DirectionDown)
        awaitFocus(actionMatcher("设置"))
        press(actionMatcher("设置"), Key.DirectionCenter)
        rule.runOnIdle {
            assertThat(selections).isEmpty()
            assertThat(settingsCalls).isEqualTo(1)
        }
        press(actionMatcher("设置"), Key.DirectionUp)
        sections.asReversed().forEachIndexed { index, section ->
            awaitFocus(sectionMatcher(section))
            if (index < sections.lastIndex) press(sectionMatcher(section), Key.DirectionUp)
        }
        press(sectionMatcher(sections.first()), Key.DirectionUp)
        awaitFocus(actionMatcher("登录"))
        rule.runOnIdle { assertThat(selections).isEmpty() }
    }
}
