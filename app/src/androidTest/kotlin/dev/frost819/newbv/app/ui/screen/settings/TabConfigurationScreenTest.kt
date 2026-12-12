package dev.frost819.newbv.app.ui.screen.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.frost819.newbv.app.testutil.IsolatedPrefsFixture
import dev.frost819.newbv.app.ui.navigation.SettingsRoute
import dev.frost819.newbv.app.ui.navigation.TabConfigurationRoute
import dev.frost819.newbv.app.ui.screen.main.legacyNavigationTabIds
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.data.datastore.HomeTopNavItem
import dev.frost819.newbv.data.datastore.NavigationStyle
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.TabConfiguration
import dev.frost819.newbv.data.datastore.TabGroup
import dev.frost819.newbv.data.datastore.TabIds
import kotlinx.coroutines.TimeoutCancellationException
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 独立真实 DataStore 与 Native 路由验证十五个全局入口，不改变用户账号或原偏好。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class TabConfigurationScreenTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var preferences: IsolatedPrefsFixture
    private var lastInput = "fixture setup"

    @Before fun setUp() {
        preferences = IsolatedPrefsFixture()
        Prefs.firstHomeTopNavItem = HomeTopNavItem.Recommend
    }

    @After fun tearDown() {
        if (this::preferences.isInitialized) preferences.close()
    }

    private fun focus(tag: String) {
        rule.waitUntil(5_000) {
            runCatching {
                rule.onNodeWithTag(tag).assertIsFocused().isDisplayed()
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(tag).assertIsFocused().assertIsDisplayed()
    }

    private fun press(
        tag: String,
        key: Key,
        count: Int = 1,
    ) {
        lastInput = "$tag: $key x$count"
        rule.onNodeWithTag(tag).assertIsFocused().performKeyInput { repeat(count) { pressKey(key) } }
        rule.waitForIdle()
    }

    private fun assertStored(expected: TabConfiguration) {
        rule.waitForIdle()
        val cached = Prefs.tabConfiguration
        assertWithMessage("Tab cache after $lastInput").that(cached).isEqualTo(expected.normalized())
        // hidden 为 Set，合法的插入顺序不同不改变含义；磁盘仍须精确匹配真实提交的完整编码。
        val committedValue = cached.encode()
        try {
            preferences.assertStored(stringPreferencesKey("tab_configuration"), committedValue)
        } catch (cause: TimeoutCancellationException) {
            throw AssertionError(
                "Timed out persisting Tab configuration after $lastInput; expected=$expected; committed=$committedValue",
                cause,
            )
        }
    }

    private fun assertBefore(
        firstId: String,
        secondId: String,
    ) {
        val first =
            rule
                .onNodeWithTag(
                    "tab_configuration_$firstId",
                ).assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot
        val second =
            rule
                .onNodeWithTag(
                    "tab_configuration_$secondId",
                ).assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot
        assertWithMessage("Relative order $firstId before $secondId after $lastInput")
            .that(first.bottom)
            .isAtMost(second.top)
    }

    private fun setConfigurationScreen(onBack: () -> Unit = {}) {
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                TabConfigurationScreen(onBack = onBack)
            }
        }
        focus("tab_configuration_sorting")
        rule.waitUntil(5_000) { Prefs.navigationTabsFlow.value.homePin == HomeTopNavItem.Recommend }
    }

    @Test
    fun allFifteenGlobalTabsCanBeHiddenAndResetDoesNotChangeOtherAppearancePreferences() {
        Prefs.tabConfiguration = TabConfiguration(hidden = emptySet())
        Prefs.showTabIcons = false
        val ids = Prefs.tabConfiguration.orderedIds(legacyNavigationTabIds(Prefs.firstHomeTopNavItem))
        assertThat(ids).containsExactlyElementsIn(TabIds.all)
        setConfigurationScreen()
        press("tab_configuration_sorting", Key.DirectionDown)
        ids.forEachIndexed { index, id ->
            if (index > 0) press("tab_configuration_${ids[index - 1]}", Key.DirectionDown)
            focus("tab_configuration_$id")
            press("tab_configuration_$id", Key.DirectionCenter)
            rule.onNodeWithTag("tab_configuration_$id").assertIsOff()
        }
        assertStored(TabConfiguration(hidden = TabIds.all.toSet()))
        press("tab_configuration_${ids.last()}", Key.DirectionDown)
        focus("tab_configuration_reset")
        press("tab_configuration_reset", Key.DirectionCenter)
        rule.waitUntil(5_000) { Prefs.navigationTabsFlow.value.configuration == TabConfiguration() }
        rule.runOnIdle {
            assertThat(Prefs.tabConfiguration).isEqualTo(TabConfiguration())
            assertThat(Prefs.showTabIcons).isFalse()
            assertThat(Prefs.firstHomeTopNavItem).isEqualTo(HomeTopNavItem.Recommend)
        }
        preferences.assertStored(booleanPreferencesKey("show_tab_icons"), false)
    }

    @Test
    fun sortingKeepsAnUncommittedDraftBackCancelsAndConfirmPersistsWithoutCrossingGroups() {
        var exits = 0
        val legacy = legacyNavigationTabIds(HomeTopNavItem.Recommend)
        val ids = TabConfiguration().orderedIds(legacy)
        val first = ids.first()
        val second = ids[1]
        setConfigurationScreen { exits++ }
        press("tab_configuration_sorting", Key.DirectionCenter)
        press("tab_configuration_sorting", Key.DirectionDown)
        focus("tab_configuration_$first")
        assertBefore(first, second)
        press("tab_configuration_$first", Key.DirectionCenter)
        rule.onNodeWithTag("tab_configuration_$first").assertIsSelected()
        press("tab_configuration_$first", Key.DirectionUp)
        focus("tab_configuration_$first")
        press("tab_configuration_$first", Key.DirectionDown)
        focus("tab_configuration_$first")
        // bringIntoView 会抵消整列的绝对位移，实际交换应通过相邻行的次序判断。
        assertBefore(second, first)
        rule.runOnIdle { assertThat(Prefs.tabConfiguration.order).isEmpty() }
        pressBack()
        focus("tab_configuration_$first")
        assertBefore(first, second)
        rule.runOnIdle {
            assertThat(Prefs.tabConfiguration.order).isEmpty()
            assertThat(exits).isEqualTo(0)
        }
        press("tab_configuration_$first", Key.DirectionCenter)
        press("tab_configuration_$first", Key.DirectionDown)
        press("tab_configuration_$first", Key.DirectionCenter)
        val changed = TabConfiguration().moved(TabGroup.Content, first, 1, legacy)
        assertStored(changed)
        assertBefore(second, first)
        val lastContent = changed.orderedIds(legacy).last { it in TabIds.content }
        press("tab_configuration_$first", Key.DirectionDown, TabIds.content.size - 2)
        focus("tab_configuration_$lastContent")
        press("tab_configuration_$lastContent", Key.DirectionCenter)
        press("tab_configuration_$lastContent", Key.DirectionDown)
        focus("tab_configuration_$lastContent")
        rule.runOnIdle { assertThat(Prefs.tabConfiguration).isEqualTo(changed) }
        pressBack()
        focus("tab_configuration_$lastContent")
        pressBack()
        rule.runOnIdle { assertThat(exits).isEqualTo(1) }
    }

    @Test
    fun sortingHasRealPointerAndAccessibleMoveActionsWithoutAnExtraRemoteFocusTarget() {
        val legacy = legacyNavigationTabIds(HomeTopNavItem.Recommend)
        setConfigurationScreen()
        press("tab_configuration_sorting", Key.DirectionCenter)
        press("tab_configuration_sorting", Key.DirectionDown)
        focus("tab_configuration_recommend")
        lastInput = "pointer 推荐下移"
        rule.onNodeWithTag("tab_move_down_recommend", useUnmergedTree = true).performTouchInput { click() }
        rule.waitForIdle()
        val moved = TabConfiguration().moved(TabGroup.Content, "recommend", 1, legacy)
        assertStored(moved)
        lastInput = "accessibility 推荐上移"
        rule
            .onNodeWithTag(
                "tab_configuration_recommend",
            ).performCustomAccessibilityActionWithLabel("上移")
        rule.waitForIdle()
        assertStored(moved.moved(TabGroup.Content, "recommend", -1, legacy))
        press("tab_configuration_recommend", Key.DirectionDown)
        focus("tab_configuration_discover")
    }

    @Test
    fun topSettingsOpensTheNativeConfigurationRouteAndBackRestoresTheExactSettingsRow() {
        checkNativeSettingsReturn(NavigationStyle.Top)
    }

    @Test
    fun sideSettingsUsesTheSameNativeRouteAndBackRestoresTheRightContentRow() {
        checkNativeSettingsReturn(NavigationStyle.Side)
    }

    private fun checkNativeSettingsReturn(style: NavigationStyle) {
        Prefs.navigationStyle = style
        lateinit var navController: NavHostController
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                navController = rememberNavController()
                NavHost(navController, startDestination = SettingsRoute) { settingsScreen(navController) }
            }
        }
        if (style == NavigationStyle.Side) {
            focus("settings_category_UI")
            press("settings_category_UI", Key.DirectionRight)
        } else {
            focus("settings_category_AudioVideo")
            press("settings_category_AudioVideo", Key.DirectionDown)
            focus("settings_category_UI")
            press("settings_category_UI", Key.DirectionCenter)
        }
        rule.waitUntil(5_000) {
            runCatching {
                rule.onNodeWithText("导航样式").assertIsFocused()
                true
            }.getOrDefault(false)
        }
        // 从导航样式依次经过启动页和两个置顶 Tab，进入 Tab 配置。
        rule.onNodeWithText("导航样式").performKeyInput { repeat(4) { pressKey(Key.DirectionDown) } }
        rule.waitForIdle()
        focus("settings_tab_configuration")
        press("settings_tab_configuration", Key.DirectionCenter)
        focus("tab_configuration_sorting")
        rule.runOnIdle {
            assertThat(navController.currentBackStackEntry?.destination?.route)
                .isEqualTo(TabConfigurationRoute::class.qualifiedName)
        }
        pressBack()
        focus("settings_tab_configuration")
        rule.runOnIdle {
            assertThat(
                navController.currentBackStackEntry?.destination?.route,
            ).isEqualTo(SettingsRoute::class.qualifiedName)
        }
        if (style == NavigationStyle.Side) {
            pressBack()
            focus("settings_category_UI")
        } else {
            pressBack()
            focus("settings_category_UI")
        }
    }
}
