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
import com.google.common.truth.Truth.assertThat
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

/** 真实音视频设置两项过滤的遥控切换、独立持久化与原有音频入口回归。 */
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

    @Test
    fun switchesAreIndependentPersistedAndKeepTheOriginalAudioSettingsReachable() {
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
        awaitFocus("过滤大于60帧的视频流")
        press("过滤大于60帧的视频流", Key.DirectionCenter)
        assertStored(booleanPreferencesKey("filter_above_60_fps"), true)
        press("过滤大于60帧的视频流", Key.DirectionDown)
        awaitFocus("过滤大于30帧的视频流")
        press("过滤大于30帧的视频流", Key.DirectionCenter)
        assertStored(booleanPreferencesKey("filter_above_30_fps"), true)
        rule.runOnIdle {
            assertThat(Prefs.filterAbove60Fps).isTrue()
            assertThat(Prefs.filterAbove30Fps).isTrue()
        }
        press("过滤大于30帧的视频流", Key.DirectionUp)
        awaitFocus("过滤大于60帧的视频流")
        press("过滤大于60帧的视频流", Key.DirectionCenter)
        assertStored(booleanPreferencesKey("filter_above_60_fps"), false)
        assertStored(booleanPreferencesKey("filter_above_30_fps"), true)
        press("过滤大于60帧的视频流", Key.DirectionDown, 2)
        awaitFocus("默认音频编码")
        pressBack()
        rule.onNodeWithTag("settings_category_AudioVideo").assertIsFocused()
    }
}
