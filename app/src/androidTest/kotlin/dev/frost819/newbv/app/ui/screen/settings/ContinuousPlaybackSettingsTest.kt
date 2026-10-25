package dev.frost819.newbv.app.ui.screen.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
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
import dev.frost819.newbv.data.datastore.ActionAfterPlay
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.TimeoutCancellationException
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 真实结束动作弹层、三项独立持久化和返回焦点；使用独立存储，不修改用户偏好。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ContinuousPlaybackSettingsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var preferences: IsolatedPrefsFixture
    private var lastInput = "fixture setup"

    @Before fun setUp() {
        preferences = IsolatedPrefsFixture()
        Prefs.actionAfterPlay = ActionAfterPlay.Pause
    }

    @After fun cleanUp() {
        if (this::preferences.isInitialized) preferences.close()
    }

    private fun focusedLabel(
        text: String,
        withinDialog: Boolean,
    ) = (hasText(text) and isFocused()).let { label ->
        if (withinDialog) label and hasAnyAncestor(isDialog()) else label and !hasAnyAncestor(isDialog())
    }

    private fun awaitFocus(
        text: String,
        withinDialog: Boolean = false,
    ) {
        rule.waitUntil(5_000) {
            runCatching {
                rule
                    .onNode(focusedLabel(text, withinDialog))
                    .fetchSemanticsNode()
                    .config
                    .getOrElse(SemanticsProperties.Focused) { false }
            }.getOrDefault(false)
        }
        rule.onNode(focusedLabel(text, withinDialog)).assertIsFocused().assertIsDisplayed()
    }

    private fun press(
        text: String,
        key: Key,
        count: Int = 1,
        withinDialog: Boolean = false,
    ) {
        lastInput = "$text: $key x$count"
        rule.onNode(focusedLabel(text, withinDialog)).performKeyInput { repeat(count) { pressKey(key) } }
        rule.waitForIdle()
    }

    private fun <T> assertStored(
        key: Preferences.Key<T>,
        expected: T,
    ) {
        rule.waitForIdle()
        val cached: Any =
            when (key.name) {
                "continuous_episodes" -> Prefs.continuousEpisodes
                "continuous_collections" -> Prefs.continuousCollections
                "continuous_recommendations" -> Prefs.continuousRecommendations
                "action_after_play" -> Prefs.actionAfterPlay.code
                else -> error("Unexpected continuous playback preference key: ${key.name}")
            }
        assertWithMessage("In-memory preference '${key.name}' after $lastInput").that(cached).isEqualTo(expected)
        try {
            preferences.assertStored(key, expected)
        } catch (cause: TimeoutCancellationException) {
            throw AssertionError(
                "Timed out persisting continuous playback preference '${key.name}' expected=$expected cached=$cached after $lastInput",
                cause,
            )
        }
    }

    @Test
    fun realCategoryTogglesEachSourceIndependentlyAndKeepsTheLegacyCompletionAction() {
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) { SettingsScreen() }
        }
        awaitFocus("播放设置")
        press("播放设置", Key.DirectionDown, SettingsMenuNavItem.Continuous.ordinal)
        rule.onNodeWithTag("settings_category_Continuous").assertIsFocused()
        rule.onNodeWithTag("settings_category_Continuous").performKeyInput { pressKey(Key.DirectionCenter) }
        awaitFocus("播放结束后动作")
        press("播放结束后动作", Key.DirectionCenter)
        rule.waitForIdle()
        awaitFocus("暂停", withinDialog = true)
        press("暂停", Key.DirectionDown, withinDialog = true)
        awaitFocus("播放下一集", withinDialog = true)
        press("播放下一集", Key.DirectionCenter, withinDialog = true)
        awaitFocus("播放结束后动作")
        assertStored(intPreferencesKey("action_after_play"), ActionAfterPlay.PlayNext.code)
        press("播放结束后动作", Key.DirectionCenter)
        awaitFocus("播放下一集", withinDialog = true)
        press("播放下一集", Key.DirectionUp, withinDialog = true)
        awaitFocus("暂停", withinDialog = true)
        press("暂停", Key.DirectionCenter, withinDialog = true)
        awaitFocus("播放结束后动作")
        assertStored(intPreferencesKey("action_after_play"), ActionAfterPlay.Pause.code)
        press("播放结束后动作", Key.DirectionDown)
        awaitFocus("分集连播")
        press("分集连播", Key.DirectionCenter)
        assertStored(booleanPreferencesKey("continuous_episodes"), false)
        press("分集连播", Key.DirectionDown)
        awaitFocus("合集连播")
        press("合集连播", Key.DirectionCenter)
        assertStored(booleanPreferencesKey("continuous_collections"), false)
        press("合集连播", Key.DirectionDown)
        awaitFocus("推荐连播")
        press("推荐连播", Key.DirectionCenter)
        assertStored(booleanPreferencesKey("continuous_recommendations"), false)
        press("推荐连播", Key.DirectionUp)
        awaitFocus("合集连播")
        press("合集连播", Key.DirectionCenter)
        assertStored(booleanPreferencesKey("continuous_collections"), true)
        assertStored(booleanPreferencesKey("continuous_episodes"), false)
        assertStored(booleanPreferencesKey("continuous_recommendations"), false)
        assertStored(intPreferencesKey("action_after_play"), ActionAfterPlay.Pause.code)
        rule.runOnIdle {
            assertThat(Prefs.continuousEpisodes).isFalse()
            assertThat(Prefs.continuousCollections).isTrue()
            assertThat(Prefs.continuousRecommendations).isFalse()
            assertThat(Prefs.actionAfterPlay).isEqualTo(ActionAfterPlay.Pause)
        }
        pressBack()
        rule.onNodeWithTag("settings_category_Continuous").assertIsFocused()
        rule.onNodeWithTag("settings_category_Continuous").performKeyInput { pressKey(Key.DirectionCenter) }
        awaitFocus("合集连播")
        press("合集连播", Key.DirectionLeft)
        rule.onNodeWithTag("settings_category_Continuous").assertIsFocused()
    }
}
