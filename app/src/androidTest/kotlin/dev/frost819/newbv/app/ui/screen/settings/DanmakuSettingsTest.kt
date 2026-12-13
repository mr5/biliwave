package dev.frost819.newbv.app.ui.screen.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.frost819.newbv.app.testutil.IsolatedPrefsFixture
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.data.datastore.DanmakuType
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.TimeoutCancellationException
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real settings navigation, disk persistence and full vertical reachability with isolated preferences. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class DanmakuSettingsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var preferences: IsolatedPrefsFixture
    private var lastInput = "fixture setup"

    @Before fun setUp() {
        preferences = IsolatedPrefsFixture()
    }

    @After fun tearDown() {
        if (this::preferences.isInitialized) preferences.close()
    }

    private fun focus(text: String) {
        rule.waitUntil(5_000) {
            rule.onAllNodes(hasText(text) and isFocused()).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNode(hasText(text) and isFocused()).assertIsFocused().assertIsDisplayed()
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
        val cached: Any =
            when (key.name) {
                "danmaku_enabled" -> Prefs.defaultDanmakuEnabled
                "ddts" -> Prefs.defaultDanmakuTypes.joinToString(",") { it.ordinal.toString() }
                "danmaku_allow_overlap" -> Prefs.defaultDanmakuAllowOverlap
                "danmaku_bold" -> Prefs.defaultDanmakuBold
                "dds2" -> Prefs.defaultDanmakuScale
                "ddo" -> Prefs.defaultDanmakuOpacity
                "dda" -> Prefs.defaultDanmakuArea
                "prefer_enable_webmark" -> Prefs.defaultDanmakuMask
                "ddsf" -> Prefs.defaultDanmakuSpeedFactor
                else -> error("Unexpected danmaku preference key: ${key.name}")
            }
        assertWithMessage("In-memory preference '${key.name}' after $lastInput").that(cached).isEqualTo(expected)
        try {
            preferences.assertStored(key, expected)
        } catch (cause: TimeoutCancellationException) {
            throw AssertionError("Timed out persisting danmaku preference '${key.name}'", cause)
        }
    }

    private fun openPage() {
        rule.setContent { BVTheme(themeMode = ThemeMode.Dark, density = 2f) { SettingsScreen() } }
        focus("播放设置")
        press("播放设置", Key.DirectionDown, SettingsMenuNavItem.Danmaku.ordinal)
        rule.onNodeWithTag("settings_category_Danmaku").assertIsFocused()
        rule.onNodeWithTag("settings_category_Danmaku").performKeyInput { pressKey(Key.DirectionCenter) }
        focus("启用弹幕")
    }

    @Test
    fun globalMasterPreservesFiltersAndStyleChangesPersistThroughActualDialogs() {
        Prefs.defaultDanmakuTypes = listOf(DanmakuType.Rolling, DanmakuType.Bottom)
        Prefs.defaultDanmakuScale = 1.63f
        assertStored(stringPreferencesKey("ddts"), "2,3")
        openPage()
        press("启用弹幕", Key.DirectionCenter)
        assertStored(booleanPreferencesKey("danmaku_enabled"), false)
        assertStored(stringPreferencesKey("ddts"), "2,3")
        press("启用弹幕", Key.DirectionCenter)
        assertStored(booleanPreferencesKey("danmaku_enabled"), true)
        press("启用弹幕", Key.DirectionDown)
        focus("允许重叠")
        press("允许重叠", Key.DirectionCenter)
        assertStored(booleanPreferencesKey("danmaku_allow_overlap"), true)
        press("允许重叠", Key.DirectionDown)
        focus("粗体")
        press("粗体", Key.DirectionCenter)
        assertStored(booleanPreferencesKey("danmaku_bold"), true)
        press("粗体", Key.DirectionDown)
        focus("字体大小")
        rule.runOnIdle { assertThat(Prefs.defaultDanmakuScale).isEqualTo(1.63f) }
        press("字体大小", Key.DirectionCenter)
        focus("默认")
        pressBack()
        focus("字体大小")
        rule.runOnIdle { assertThat(Prefs.defaultDanmakuScale).isEqualTo(1.63f) }
        press("字体大小", Key.DirectionCenter)
        focus("默认")
        press("默认", Key.DirectionDown, 2)
        focus("极小")
        press("极小", Key.DirectionCenter)
        focus("字体大小")
        assertStored(floatPreferencesKey("dds2"), 0.75f)
        press("字体大小", Key.DirectionDown)
        focus("弹幕不透明度")
        press("弹幕不透明度", Key.DirectionCenter)
        focus("70%")
        press("70%", Key.DirectionRight)
        assertStored(floatPreferencesKey("ddo"), 0.7f + 0.01f)
        pressBack()
        focus("弹幕不透明度")
        press("弹幕不透明度", Key.DirectionDown)
        focus("显示范围")
        press("显示范围", Key.DirectionCenter)
        focus("50%")
        press("50%", Key.DirectionRight)
        assertStored(floatPreferencesKey("dda"), 0.5f + 0.01f)
        pressBack()
        focus("显示范围")
    }

    @Test
    fun fullPageReachesFixedAndRollingFiltersMaskAndLastAdvancedControlThenRestoresFocus() {
        openPage()
        press("启用弹幕", Key.DirectionDown, 6)
        focus("屏蔽顶部固定弹幕")
        press("屏蔽顶部固定弹幕", Key.DirectionCenter)
        rule.runOnIdle { assertThat(Prefs.defaultDanmakuTypes).doesNotContain(DanmakuType.Top) }
        press("屏蔽顶部固定弹幕", Key.DirectionDown)
        focus("屏蔽底部固定弹幕")
        press("屏蔽底部固定弹幕", Key.DirectionCenter)
        rule.runOnIdle { assertThat(Prefs.defaultDanmakuTypes).containsExactly(DanmakuType.Rolling) }
        press("屏蔽底部固定弹幕", Key.DirectionDown)
        focus("自动防遮挡")
        press("自动防遮挡", Key.DirectionCenter)
        assertStored(booleanPreferencesKey("prefer_enable_webmark"), true)
        press("自动防遮挡", Key.DirectionDown)
        focus("屏蔽滚动弹幕")
        press("屏蔽滚动弹幕", Key.DirectionCenter)
        assertStored(stringPreferencesKey("ddts"), "")
        rule.runOnIdle { assertThat(Prefs.defaultDanmakuEnabled).isTrue() }
        press("屏蔽滚动弹幕", Key.DirectionDown, 2)
        focus("弹幕滚动速度")
        press("弹幕滚动速度", Key.DirectionCenter)
        focus("1.0×")
        press("1.0×", Key.DirectionRight)
        assertStored(floatPreferencesKey("ddsf"), 1f + 0.1f)
        pressBack()
        focus("弹幕滚动速度")
        pressBack()
        rule.onNodeWithTag("settings_category_Danmaku").assertIsFocused().assertIsDisplayed()
        rule.onNodeWithTag("settings_category_Danmaku").performKeyInput { pressKey(Key.DirectionCenter) }
        focus("弹幕滚动速度")
        press("弹幕滚动速度", Key.DirectionLeft)
        rule.onNodeWithTag("settings_category_Danmaku").assertIsFocused()
    }
}
