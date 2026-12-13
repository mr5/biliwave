package dev.frost819.newbv.app.ui.screen.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.testutil.IsolatedPrefsFixture
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import dev.frost819.newbv.app.ui.screen.settings.content.SubtitleSetting
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.SubtitleStyle
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 独立字幕入口、真实持久偏好、页底预览及返回焦点。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SubtitleSettingsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var preferences: IsolatedPrefsFixture
    private val sample = "这是一段测试字幕\n我长这样"

    @Before fun setUp() {
        preferences = IsolatedPrefsFixture()
    }

    @After fun cleanUp() {
        if (this::preferences.isInitialized) preferences.close()
    }

    private fun openSubtitleSettings() {
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                SettingsBrowser { category ->
                    if (category == SettingsMenuNavItem.Subtitle) {
                        SubtitleSetting()
                    } else {
                        SettingsColumn { SettingListItem(title = "原有分类", supportText = "", onClick = {}) }
                    }
                }
            }
        }
        rule.waitUntil(5_000) {
            rule
                .onNodeWithTag("settings_category_AudioVideo")
                .fetchSemanticsNode()
                .config
                .getOrElse(SemanticsProperties.Focused) { false }
        }
        rule.onNodeWithTag("settings_category_AudioVideo").performKeyInput { repeat(6) { pressKey(Key.DirectionDown) } }
        rule
            .onNodeWithTag(
                "settings_category_Subtitle",
            ).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        awaitFocus("自动加载视频字幕")
    }

    private fun awaitFocus(text: String) {
        rule.waitUntil(5_000) {
            runCatching {
                rule
                    .onNode(hasText(text) and isFocused())
                    .fetchSemanticsNode()
                    .config
                    .getOrElse(SemanticsProperties.Focused) { false }
            }.getOrDefault(false)
        }
        rule.onNode(hasText(text) and isFocused()).assertIsFocused()
    }

    private fun press(
        text: String,
        key: Key,
        count: Int = 1,
    ) {
        rule.onNode(hasText(text) and isFocused()).performKeyInput { repeat(count) { pressKey(key) } }
    }

    private fun previewLayout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        rule
            .onNodeWithText(sample, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    @Test
    fun automaticAndAiPreferencesPersistAndBoldReallyChangesTheSharedPreviewText() {
        openSubtitleSettings()
        press("自动加载视频字幕", Key.DirectionCenter)
        press("自动加载视频字幕", Key.DirectionDown)
        awaitFocus("自动加载 AI 字幕")
        press("自动加载 AI 字幕", Key.DirectionCenter)
        press("自动加载 AI 字幕", Key.DirectionDown, 2)
        awaitFocus("粗体")
        press("粗体", Key.DirectionCenter)
        press("粗体", Key.DirectionDown, 4)
        rule.onNodeWithTag("subtitle_preview").assertIsFocused().assertIsDisplayed()
        rule.runOnIdle {
            assertThat(Prefs.autoLoadSubtitles).isTrue()
            assertThat(Prefs.autoLoadAiSubtitles).isTrue()
            assertThat(Prefs.defaultSubtitleBold).isTrue()
        }
        assertThat(previewLayout().layoutInput.style.fontWeight).isEqualTo(FontWeight.Bold)
        assertThat(previewLayout().layoutInput.style.fontSize).isEqualTo(24.sp)
        preferences.assertStored(booleanPreferencesKey("auto_load_subtitles"), true)
        preferences.assertStored(booleanPreferencesKey("auto_load_ai_subtitles"), true)
        preferences.assertStored(booleanPreferencesKey("subtitle_bold"), true)
    }

    @Test
    fun sizeAdjustmentPersistsAndPageBottomCanReturnWithoutLosingItsCategory() {
        openSubtitleSettings()
        press("自动加载视频字幕", Key.DirectionDown, 4)
        awaitFocus("大小")
        press("大小", Key.DirectionCenter)
        val editor = hasTestTag("value_editor") and isFocused()
        rule.waitUntil(5_000) { rule.onAllNodes(editor).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(editor and hasText("24sp")).performKeyInput { pressKey(Key.DirectionLeft) }
        rule.onNode(editor and hasText("23sp")).performKeyInput { repeat(2) { pressKey(Key.DirectionRight) } }
        rule.onNode(editor and hasText("25sp")).performKeyInput { pressKey(Key.DirectionCenter) }
        awaitFocus("大小")
        press("大小", Key.DirectionDown, 3)
        rule.onNodeWithTag("subtitle_preview").assertIsFocused().assertIsDisplayed()
        assertThat(previewLayout().layoutInput.style.fontSize).isEqualTo(25.sp)
        assertThat(previewLayout().layoutInput.style.fontWeight).isEqualTo(FontWeight.Normal)
        preferences.assertStored(intPreferencesKey("dsfs"), 25)
        pressBack()
        rule.onNodeWithTag("settings_category_Subtitle").assertIsFocused()
    }

    @Test
    fun selectingOutlinePersistsAndReturnsToItsRowWhilePreviewAndOriginalOpacityRemainReachable() {
        openSubtitleSettings()
        press("自动加载视频字幕", Key.DirectionDown, 2)
        awaitFocus("样式")
        press("样式", Key.DirectionCenter)
        awaitFocus("黑底白字")
        press("黑底白字", Key.DirectionDown)
        awaitFocus("边框文字")
        press("边框文字", Key.DirectionCenter)
        awaitFocus("样式")
        preferences.assertStored(stringPreferencesKey("subtitle_style"), "outline")
        rule.runOnIdle { assertThat(Prefs.defaultSubtitleStyle).isEqualTo(SubtitleStyle.Outline) }
        press("样式", Key.DirectionDown, 5)
        rule.onNodeWithTag("subtitle_preview").assertIsFocused().assertIsDisplayed()
        assertThat(previewLayout().layoutInput.style.fontSize).isEqualTo(24.sp)
        rule.onNodeWithTag("subtitle_preview").performKeyInput { repeat(2) { pressKey(Key.DirectionUp) } }
        awaitFocus("不透明度")
        press("不透明度", Key.DirectionCenter)
        awaitFocus("40%")
        press("40%", Key.DirectionRight)
        pressBack()
        awaitFocus("不透明度")
        press("不透明度", Key.DirectionUp, 3)
        awaitFocus("样式")
        press("样式", Key.DirectionCenter)
        awaitFocus("边框文字")
        press("边框文字", Key.DirectionUp)
        press("黑底白字", Key.DirectionCenter)
        awaitFocus("样式")
        preferences.assertStored(stringPreferencesKey("subtitle_style"), "black_white")
        preferences.assertStored(
            androidx.datastore.preferences.core
                .floatPreferencesKey("dsbo"),
            0.41f,
        )
    }
}
