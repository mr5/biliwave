package dev.frost819.newbv.app.ui.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.testutil.IsolatedPrefsFixture
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.app.ui.component.settings.SettingSwitchListItem
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.data.datastore.NavigationStyle
import dev.frost819.newbv.data.datastore.Prefs
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Side 常驻分类与共享右页的真实焦点、长页恢复及外观 Flow 切换。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SideSettingsBrowserTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var preferences: IsolatedPrefsFixture

    @Before fun setUp() {
        preferences = IsolatedPrefsFixture()
    }

    @After fun tearDown() {
        if (this::preferences.isInitialized) preferences.close()
    }

    private fun focus(tag: String) {
        rule.waitUntil(5_000) {
            runCatching {
                val node = rule.onNodeWithTag(tag)
                node.fetchSemanticsNode().config.getOrElse(SemanticsProperties.Focused) { false } && node.isDisplayed()
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(tag).assertIsFocused().assertIsDisplayed()
    }

    private fun press(
        tag: String,
        key: Key,
        count: Int = 1,
    ) {
        rule.onNodeWithTag(tag).performKeyInput { repeat(count) { pressKey(key) } }
        rule.waitForIdle()
    }

    private fun setBrowser(
        onBack: () -> Unit = {},
        content: @Composable (SettingsMenuNavItem) -> Unit,
    ) {
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                SettingsBrowser(navigationStyle = NavigationStyle.Side, onBack = onBack, pageContent = content)
            }
        }
    }

    @Test
    fun categoryFocusDoesNotReplaceTheConfirmedPageAndRightEntersTheConfirmedContent() {
        var exits = 0
        var actions = 0
        setBrowser(onBack = { exits++ }) { category ->
            SettingsColumn {
                SettingListItem(Modifier.testTag("action_${category.name}"), "内容 ${category.name}", "", { actions++ })
            }
        }
        focus("settings_category_UI")
        rule.onNodeWithTag("action_UI").assertIsDisplayed().assertIsNotFocused()
        press("settings_category_UI", Key.DirectionDown)
        focus("settings_category_AudioVideo")
        rule.onNodeWithTag("action_UI").assertIsDisplayed()
        rule.onNodeWithTag("action_AudioVideo").assertDoesNotExist()
        press("settings_category_AudioVideo", Key.DirectionRight)
        focus("action_UI")
        pressBack()
        focus("settings_category_UI")
        press("settings_category_UI", Key.DirectionDown)
        focus("settings_category_AudioVideo")
        press("settings_category_AudioVideo", Key.DirectionCenter)
        focus("settings_category_AudioVideo")
        rule.onNodeWithTag("action_AudioVideo").assertIsDisplayed().assertIsNotFocused()
        val navigationRight =
            rule
                .onNodeWithTag("settings_side_navigation", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot.right
        val contentLeft =
            rule
                .onNodeWithTag("action_AudioVideo")
                .fetchSemanticsNode()
                .boundsInRoot.left
        assertThat(contentLeft).isGreaterThan(navigationRight)
        press("settings_category_AudioVideo", Key.DirectionRight)
        focus("action_AudioVideo")
        press("action_AudioVideo", Key.DirectionCenter)
        rule.runOnIdle { assertThat(actions).isEqualTo(1) }
        press("action_AudioVideo", Key.DirectionLeft)
        focus("settings_category_AudioVideo")
        pressBack()
        rule.runOnIdle { assertThat(exits).isEqualTo(1) }
    }

    @Test
    fun allNineOriginalCategoriesRemainReachableByDownInVisualOrder() {
        val opened = mutableListOf<SettingsMenuNavItem>()
        setBrowser { category ->
            SettingsColumn {
                SettingListItem(Modifier.testTag("action_${category.name}"), "执行 ${category.name}", "", {
                    opened +=
                        category
                })
            }
        }
        focus("settings_category_UI")
        sideSettingsCategories.forEachIndexed { index, category ->
            val tag = "settings_category_${category.name}"
            if (index > 0) {
                val previous = sideSettingsCategories[index - 1]
                press("settings_category_${previous.name}", Key.DirectionDown)
            }
            focus(tag)
            press(tag, Key.DirectionCenter)
            focus(tag)
            press(tag, Key.DirectionRight)
            focus("action_${category.name}")
            press("action_${category.name}", Key.DirectionCenter)
            pressBack()
            focus(tag)
        }
        rule.runOnIdle { assertThat(opened).containsExactlyElementsIn(sideSettingsCategories).inOrder() }
    }

    @Test
    fun lastRowScrollAndValueSurviveOtherCategoriesAndSavedStateRestoration() {
        var changed = 0
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                SettingsBrowser(navigationStyle = NavigationStyle.Side) { category ->
                    var checked by rememberSaveable { mutableStateOf(false) }
                    SettingsColumn {
                        repeat(24) { index ->
                            SettingListItem(Modifier.testTag("${category.name}_$index"), "项目 $index", "", {})
                        }
                        SettingSwitchListItem(
                            modifier = Modifier.testTag("last_${category.name}"),
                            title = "最后开关",
                            supportText = "",
                            checked = checked,
                            onCheckedChange = {
                                checked = it
                                changed++
                            },
                        )
                    }
                }
            }
        }
        focus("settings_category_UI")
        press("settings_category_UI", Key.DirectionRight)
        focus("UI_0")
        press("UI_0", Key.DirectionDown, 24)
        focus("last_UI")
        press("last_UI", Key.DirectionCenter)
        rule.onNodeWithText("打开").assertIsDisplayed()
        press("last_UI", Key.DirectionLeft)
        focus("settings_category_UI")
        press("settings_category_UI", Key.DirectionDown)
        focus("settings_category_AudioVideo")
        press("settings_category_AudioVideo", Key.DirectionCenter)
        press("settings_category_AudioVideo", Key.DirectionRight)
        focus("AudioVideo_0")
        pressBack()
        focus("settings_category_AudioVideo")
        press("settings_category_AudioVideo", Key.DirectionUp)
        focus("settings_category_UI")
        press("settings_category_UI", Key.DirectionCenter)
        press("settings_category_UI", Key.DirectionRight)
        focus("last_UI")
        rule.onNodeWithText("打开").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        focus("last_UI")
        rule.onNodeWithText("打开").assertIsDisplayed()
        press("last_UI", Key.DirectionCenter)
        rule.onNodeWithText("关闭").assertIsDisplayed()
        rule.runOnIdle { assertThat(changed).isEqualTo(2) }
    }

    @Test
    fun actualAppearanceFlowChangesOnlyLayoutAndKeepsTheSameLastActionAndPageState() {
        Prefs.navigationStyle = NavigationStyle.Side
        rule.setContent {
            val appearance by Prefs.appearanceFlow.collectAsState()
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                SettingsBrowser(navigationStyle = appearance.navigationStyle) { category ->
                    var count by rememberSaveable { mutableIntStateOf(0) }
                    SettingsColumn {
                        repeat(22) { index ->
                            SettingListItem(Modifier.testTag("style_${category.name}_$index"), "布局行 $index", "", {})
                        }
                        SettingListItem(
                            modifier = Modifier.testTag("style_switch_${category.name}"),
                            title = "切换导航布局",
                            supportText = "当前：$count",
                            onClick = {
                                count++
                                Prefs.navigationStyle =
                                    if (Prefs.navigationStyle == NavigationStyle.Side) {
                                        NavigationStyle.Top
                                    } else {
                                        NavigationStyle.Side
                                    }
                            },
                        )
                    }
                }
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("settings_side_navigation").fetchSemanticsNodes().isNotEmpty() }
        focus("settings_category_UI")
        press("settings_category_UI", Key.DirectionRight)
        focus("style_UI_0")
        press("style_UI_0", Key.DirectionDown, 22)
        focus("style_switch_UI")
        press("style_switch_UI", Key.DirectionCenter)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("settings_side_navigation").fetchSemanticsNodes().isEmpty() }
        focus("style_switch_UI")
        rule.onNodeWithText("1").assertIsDisplayed()
        press("style_switch_UI", Key.DirectionCenter)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("settings_side_navigation").fetchSemanticsNodes().isNotEmpty() }
        focus("style_switch_UI")
        rule.onNodeWithText("2").assertIsDisplayed()
        rule.runOnIdle {
            assertThat(Prefs.navigationStyle).isEqualTo(NavigationStyle.Side)
        }
    }
}
