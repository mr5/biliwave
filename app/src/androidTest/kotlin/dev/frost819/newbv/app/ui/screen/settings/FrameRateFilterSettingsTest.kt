package dev.frost819.newbv.app.ui.screen.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertWithMessage
import dev.frost819.newbv.app.testutil.IsolatedPrefsFixture
import dev.frost819.newbv.app.ui.screen.settings.content.AudioVideoSetting
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.TimeoutCancellationException
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 帧率上限的真实弹层、旧配置兼容、两标记持久化和音质入口回归。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class FrameRateFilterSettingsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var preferences: IsolatedPrefsFixture
    private var lastInput = "fixture setup"

    @Before fun setUp() {
        preferences = IsolatedPrefsFixture()
    }

    @After fun cleanUp() {
        if (this::preferences.isInitialized) preferences.close()
    }

    private fun awaitFocus(text: String) {
        rule.waitUntil(5_000) {
            runCatching {
                rule
                    .onNodeWithText(text)
                    .fetchSemanticsNode()
                    .config
                    .getOrElse(SemanticsProperties.Focused) { false }
            }.getOrDefault(false)
        }
        rule.onNodeWithText(text).assertIsFocused().assertIsDisplayed()
    }

    private fun press(
        text: String,
        key: Key,
        count: Int = 1,
    ) {
        lastInput = "$text: $key x$count"
        rule.onNodeWithText(text).performKeyInput { repeat(count) { pressKey(key) } }
        rule.waitForIdle()
    }

    private fun <T> assertStored(
        key: Preferences.Key<T>,
        expected: T,
    ) {
        rule.waitForIdle()
        val cached: Any =
            when (key.name) {
                "filter_above_60_fps" -> Prefs.filterAbove60Fps
                "filter_above_30_fps" -> Prefs.filterAbove30Fps
                else -> error("Unexpected frame-rate filter preference key: ${key.name}")
            }
        assertWithMessage("In-memory preference '${key.name}' after $lastInput").that(cached).isEqualTo(expected)
        try {
            preferences.assertStored(key, expected)
        } catch (cause: TimeoutCancellationException) {
            throw AssertionError(
                "Timed out persisting frame-rate filter preference '${key.name}' expected=$expected cached=$cached after $lastInput",
                cause,
            )
        }
    }

    private fun openFrameRateLimit() {
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                SettingsBrowser { AudioVideoSetting() }
            }
        }
        rule.waitUntil(5_000) {
            runCatching {
                rule
                    .onNodeWithTag("settings_category_AudioVideo")
                    .fetchSemanticsNode()
                    .config
                    .getOrElse(SemanticsProperties.Focused) { false }
            }.getOrDefault(false)
        }
        rule.onNodeWithTag("settings_category_AudioVideo").performKeyInput { pressKey(Key.DirectionCenter) }
        awaitFocus("默认分辨率")
        press("默认分辨率", Key.DirectionDown, 2)
        awaitFocus("帧率上限")
    }

    private fun assertFilters(
        above60: Boolean,
        above30: Boolean,
    ) {
        assertStored(booleanPreferencesKey("filter_above_60_fps"), above60)
        assertStored(booleanPreferencesKey("filter_above_30_fps"), above30)
    }

    @Test
    fun limitOptionsPersistExistingFlagsAndKeepAudioSettingsReachable() {
        openFrameRateLimit()
        press("帧率上限", Key.DirectionCenter)
        awaitFocus("不限制")
        press("不限制", Key.DirectionDown)
        awaitFocus("最高60fps")
        press("最高60fps", Key.DirectionCenter)
        awaitFocus("帧率上限")
        assertFilters(above60 = true, above30 = false)
        press("帧率上限", Key.DirectionCenter)
        awaitFocus("最高60fps")
        press("最高60fps", Key.DirectionDown)
        awaitFocus("最高30fps")
        press("最高30fps", Key.DirectionCenter)
        awaitFocus("帧率上限")
        assertFilters(above60 = false, above30 = true)
        press("帧率上限", Key.DirectionCenter)
        awaitFocus("最高30fps")
        press("最高30fps", Key.DirectionUp, 2)
        awaitFocus("不限制")
        press("不限制", Key.DirectionCenter)
        awaitFocus("帧率上限")
        assertFilters(above60 = false, above30 = false)
        press("帧率上限", Key.DirectionDown)
        awaitFocus("默认音质")
        pressBack()
        rule.onNodeWithTag("settings_category_AudioVideo").assertIsFocused()
    }

    @Test
    fun legacyBothFlagsSelectThirtyAndOpeningDoesNotRewritePreferences() {
        Prefs.filterAbove60Fps = true
        Prefs.filterAbove30Fps = true
        openFrameRateLimit()
        press("帧率上限", Key.DirectionCenter)
        awaitFocus("最高30fps")
        pressBack()
        awaitFocus("帧率上限")
        assertFilters(above60 = true, above30 = true)
    }
}
