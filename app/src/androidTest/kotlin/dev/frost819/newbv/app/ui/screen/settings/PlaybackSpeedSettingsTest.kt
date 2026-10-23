package dev.frost819.newbv.app.ui.screen.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.testutil.IsolatedPrefsFixture
import dev.frost819.newbv.app.ui.screen.settings.content.AudioVideoSetting
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.data.datastore.PlaySpeed
import dev.frost819.newbv.data.datastore.PlaybackSpeeds
import dev.frost819.newbv.data.datastore.Prefs
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 真正播放设置页的倍速持久化、可编辑列表及弹层返回焦点。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class PlaybackSpeedSettingsTest {
    @get:Rule
    val rule = createComposeRule()
    private lateinit var preferences: IsolatedPrefsFixture

    @Before
    fun setUp() {
        preferences = IsolatedPrefsFixture()
    }

    @After
    fun restorePreferences() {
        if (this::preferences.isInitialized) preferences.close()
    }

    private fun openPlayback() {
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
    }

    private fun focusedLabel(
        text: String,
        withinDialog: Boolean,
    ): SemanticsMatcher {
        val focused = hasText(text) and SemanticsMatcher.expectValue(SemanticsProperties.Focused, true)
        return if (withinDialog) focused and hasAnyAncestor(isDialog()) else focused
    }

    private fun awaitFocus(
        text: String,
        withinDialog: Boolean = false,
    ) {
        val focused = focusedLabel(text, withinDialog)
        rule.waitUntil(5_000) {
            rule.onAllNodes(focused).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNode(focused).assertIsFocused()
    }

    private fun press(
        text: String,
        key: Key,
        count: Int = 1,
        withinDialog: Boolean = false,
    ) {
        val focused = focusedLabel(text, withinDialog)
        rule.onNode(focused).performKeyInput { repeat(count) { pressKey(key) } }
    }

    private fun openCommonSpeeds() {
        press("默认分辨率", Key.DirectionDown, 6)
        awaitFocus("常用倍速")
        press("常用倍速", Key.DirectionCenter)
        awaitFocus("0.5x")
    }

    @Test
    fun defaultSpeedIncludesPointSevenFiveWithoutChangingCommonList() {
        openPlayback()
        press("默认分辨率", Key.DirectionDown, 5)
        awaitFocus("默认播放速度")
        press("默认播放速度", Key.DirectionCenter)
        awaitFocus("1x", withinDialog = true)
        press("1x", Key.DirectionUp, withinDialog = true)
        awaitFocus("0.75x", withinDialog = true)
        press("0.75x", Key.DirectionCenter, withinDialog = true)
        awaitFocus("默认播放速度")
        rule.runOnIdle {
            assertThat(Prefs.defaultPlaySpeed).isEqualTo(PlaySpeed.X0_75)
            assertThat(Prefs.commonPlaySpeeds).isEqualTo(PlaybackSpeeds.defaults)
        }
        preferences.assertStored(intPreferencesKey("dps"), 5)
    }

    @Test
    fun commonListCanReachOnlyNormalSpeedAndBackRestoresItsRealRow() {
        openPlayback()
        openCommonSpeeds()
        val optional = listOf("0.5x", "0.75x", "1.25x", "1.5x", "2.0x")
        optional.forEach { text ->
            awaitFocus(text)
            press(text, Key.DirectionCenter)
            press(text, Key.DirectionDown)
        }
        awaitFocus("完成")
        rule.runOnIdle { assertThat(Prefs.commonPlaySpeeds).containsExactly(1f) }
        preferences.assertStored(stringPreferencesKey("common_play_speeds"), "1.0")
        press("完成", Key.DirectionCenter)
        awaitFocus("常用倍速")
        press("常用倍速", Key.DirectionCenter)
        awaitFocus("0.5x")
        press("0.5x", Key.DirectionDown)
        awaitFocus("0.75x")
        press("0.75x", Key.DirectionCenter)
        rule.runOnIdle { assertThat(Prefs.commonPlaySpeeds).containsExactly(0.75f, 1f).inOrder() }
        preferences.assertStored(stringPreferencesKey("common_play_speeds"), "0.75,1.0")
        pressBack()
        awaitFocus("常用倍速")
        rule.onNodeWithTag("settings_AudioVideo", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun memorySwitchPersistsBothDirectionsAndOriginalShortcutEntryIsStillReachable() {
        openPlayback()
        press("默认分辨率", Key.DirectionDown, 7)
        awaitFocus("记录上次倍速设置")
        press("记录上次倍速设置", Key.DirectionCenter)
        rule.runOnIdle { assertThat(Prefs.rememberPlaySpeed).isTrue() }
        preferences.assertStored(booleanPreferencesKey("remember_play_speed"), true)
        press("记录上次倍速设置", Key.DirectionCenter)
        rule.runOnIdle { assertThat(Prefs.rememberPlaySpeed).isFalse() }
        preferences.assertStored(booleanPreferencesKey("remember_play_speed"), false)
        press("记录上次倍速设置", Key.DirectionDown, 2)
        awaitFocus("自定义播放快捷键")
        rule.onNodeWithText("自定义播放快捷键").assertIsDisplayed()
    }
}
