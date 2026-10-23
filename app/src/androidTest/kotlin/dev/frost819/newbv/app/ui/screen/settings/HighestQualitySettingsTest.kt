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
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.testutil.IsolatedPrefsFixture
import dev.frost819.newbv.app.ui.screen.settings.content.AudioVideoSetting
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.Resolution
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 真实默认画质弹层的取消、最高策略持久化和旧分辨率往返回归。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class HighestQualitySettingsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var preferences: IsolatedPrefsFixture
    private val qualityKey = intPreferencesKey("dq")

    @Before
    fun setUp() {
        preferences = IsolatedPrefsFixture()
        Prefs.defaultQuality = Resolution.R1080P
        preferences.assertStored(qualityKey, 80)
    }

    @After
    fun restorePreferences() {
        if (this::preferences.isInitialized) preferences.close()
    }

    private fun focusedLabel(
        text: String,
        withinDialog: Boolean = false,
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
            rule.onAllNodes(focused).fetchSemanticsNodes().size == 1 && rule.onNode(focused).isDisplayed()
        }
        rule.onNode(focused).assertIsFocused().assertIsDisplayed()
    }

    private fun press(
        text: String,
        key: Key,
        withinDialog: Boolean = false,
    ) {
        rule.onNode(focusedLabel(text, withinDialog)).performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun openOptions() {
        awaitFocus("默认分辨率")
        press("默认分辨率", Key.DirectionCenter)
    }

    @Test
    fun highestAvailablePersistsOnlyOnConfirmationAndReopensAtTheActualSelection() {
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
        openOptions()
        awaitFocus("1080P", withinDialog = true)
        pressBack()
        awaitFocus("默认分辨率")
        rule.runOnIdle { assertThat(Prefs.defaultQuality).isEqualTo(Resolution.R1080P) }
        preferences.assertStored(qualityKey, 80)

        openOptions()
        val towardHighest = listOf("1080P", "720P60", "720P", "480P", "360P", "240P")
        towardHighest.forEach { label ->
            awaitFocus(label, withinDialog = true)
            press(label, Key.DirectionUp, withinDialog = true)
        }
        awaitFocus("最高可用画质", withinDialog = true)
        rule.runOnIdle { assertThat(Prefs.defaultQuality).isEqualTo(Resolution.R1080P) }
        press("最高可用画质", Key.DirectionCenter, withinDialog = true)
        awaitFocus("默认分辨率")
        rule.runOnIdle { assertThat(Prefs.defaultQuality).isEqualTo(Resolution.HighestAvailable) }
        preferences.assertStored(qualityKey, 0)

        openOptions()
        awaitFocus("最高可用画质", withinDialog = true)
        val towardLegacy = listOf("最高可用画质", "240P", "360P", "480P", "720P", "720P60")
        towardLegacy.forEach { label ->
            awaitFocus(label, withinDialog = true)
            press(label, Key.DirectionDown, withinDialog = true)
        }
        awaitFocus("1080P", withinDialog = true)
        press("1080P", Key.DirectionCenter, withinDialog = true)
        awaitFocus("默认分辨率")
        rule.runOnIdle { assertThat(Prefs.defaultQuality).isEqualTo(Resolution.R1080P) }
        preferences.assertStored(qualityKey, 80)
        openOptions()
        awaitFocus("1080P", withinDialog = true)
        pressBack()
        awaitFocus("默认分辨率")
    }
}
