package dev.frost819.newbv.app.ui.screen.settings

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.frost819.newbv.app.testutil.IsolatedPrefsFixture
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.data.datastore.NavigationStyle
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.TimeoutCancellationException
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 真实设置页 / 选项窗口操作三种外观偏好，不写用户 DataStore。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class AppearanceSettingsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var preferences: IsolatedPrefsFixture
    private var lastInput = "fixture setup"

    @Before fun setUp() {
        preferences = IsolatedPrefsFixture()
    }

    @After fun cleanUp() {
        if (this::preferences.isInitialized) preferences.close()
    }

    private fun focus(text: String) {
        val target = hasText(text) and isFocused()
        rule.waitUntil(5_000) { runCatching { rule.onNode(target).isDisplayed() }.getOrDefault(false) }
        rule.onNode(target).assertIsFocused().assertIsDisplayed()
    }

    private fun press(
        text: String,
        key: Key,
        count: Int = 1,
    ) {
        lastInput = "$text: $key x$count"
        rule.onNode(hasText(text) and isFocused()).performKeyInput { repeat(count) { pressKey(key) } }
        rule.waitForIdle()
    }

    private fun <T> assertStored(
        key: Preferences.Key<T>,
        expected: T,
    ) {
        rule.waitForIdle()
        val cached: Any =
            when (key.name) {
                "navigation_style" -> Prefs.navigationStyle.code
                "show_tab_icons" -> Prefs.showTabIcons
                "reduce_motion" -> Prefs.reduceMotion
                else -> error("Unexpected appearance preference key: ${key.name}")
            }
        assertWithMessage("In-memory preference '${key.name}' after $lastInput").that(cached).isEqualTo(expected)
        try {
            preferences.assertStored(key, expected)
        } catch (cause: TimeoutCancellationException) {
            throw AssertionError("Timed out persisting appearance preference '${key.name}' after $lastInput", cause)
        }
    }

    @Test
    fun realAppearanceCategoryPersistsNavigationIconsAndMotionIndependently() {
        rule.setContent {
            val appearance by Prefs.appearanceFlow.collectAsState()
            BVTheme(
                themeMode = ThemeMode.Dark,
                density = 2f,
                reduceMotion = appearance.reduceMotion,
            ) { SettingsScreen() }
        }
        focus("播放设置")
        press("播放设置", Key.DirectionDown)
        focus("界面与导航")
        press("界面与导航", Key.DirectionCenter)
        focus("导航样式")
        press("导航样式", Key.DirectionCenter)
        val top = hasText("顶部导航") and hasAnyAncestor(isDialog())
        rule.waitUntil(5_000) {
            runCatching {
                rule
                    .onNode(
                        top,
                    ).fetchSemanticsNode()
                    .config
                    .getOrElse(SemanticsProperties.Focused) { false }
            }.getOrDefault(false)
        }
        lastInput = "顶部导航 dialog: Down -> Center (侧边导航)"
        rule.onNode(top).performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionCenter)
        }
        rule.waitForIdle()
        assertStored(intPreferencesKey("navigation_style"), NavigationStyle.Side.code)
        // 真实 Side 布局先聚焦常驻分类，Right 再回已确认外观页及其最后一行。
        focus("界面与导航")
        press("界面与导航", Key.DirectionRight)
        focus("导航样式")
        press("导航样式", Key.DirectionDown, 5)
        focus("Tab 图标")
        press("Tab 图标", Key.DirectionCenter)
        assertStored(booleanPreferencesKey("show_tab_icons"), false)
        press("Tab 图标", Key.DirectionDown)
        focus("减少动画效果")
        press("减少动画效果", Key.DirectionCenter)
        assertStored(booleanPreferencesKey("reduce_motion"), true)
        rule.runOnIdle {
            assertThat(Prefs.navigationStyle).isEqualTo(NavigationStyle.Side)
            assertThat(Prefs.showTabIcons).isFalse()
            assertThat(Prefs.reduceMotion).isTrue()
        }
        pressBack()
        rule.onNodeWithTag("settings_category_UI").assertIsFocused()
    }
}
