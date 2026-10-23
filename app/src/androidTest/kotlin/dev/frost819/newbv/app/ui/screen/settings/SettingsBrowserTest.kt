package dev.frost819.newbv.app.ui.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.settings.OptionDialog
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.app.ui.component.settings.SettingSectionTitle
import dev.frost819.newbv.app.ui.component.settings.SettingSwitchListItem
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import dev.frost819.newbv.app.ui.screen.settings.content.InfoSetting
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 真实设置骨架的遥控器回归：六类入口、长页末项、独立选项窗口及跨导航状态。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SettingsBrowserTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setContent(
        onBack: () -> Unit = {},
        content: @Composable (SettingsMenuNavItem) -> Unit = { category ->
            SettingsColumn {
                SettingSectionTitle(category.displayName)
                SettingListItem(Modifier.testTag("page_action"), "真实操作", "", {})
            }
        },
    ) {
        composeRule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                SettingsBrowser(onBack = onBack, pageContent = content)
            }
        }
    }

    private fun press(
        tag: String,
        key: Key,
        count: Int = 1,
    ) {
        composeRule.onNodeWithTag(tag).performKeyInput { repeat(count) { pressKey(key) } }
    }

    private fun awaitFocus(tag: String) {
        composeRule.waitUntil(5_000) {
            runCatching {
                composeRule
                    .onNodeWithTag(
                        tag,
                    ).fetchSemanticsNode()
                    .config
                    .getOrElse(SemanticsProperties.Focused) { false }
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag(tag).assertIsFocused()
    }

    private fun awaitTextFocus(text: String) {
        composeRule.waitUntil(5_000) {
            runCatching {
                val item = composeRule.onNodeWithText(text)
                // requestFocus 先更新语义，滚动与 Dialog 裁切布局异步完成；二者都成立才操作该行。
                item.fetchSemanticsNode().config.getOrElse(SemanticsProperties.Focused) { false } && item.isDisplayed()
            }.getOrDefault(false)
        }
        composeRule.onNodeWithText(text).assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun overviewStartsAtPlaybackAndDirectionChangesDoNotGetStolen() {
        setContent()
        awaitFocus("settings_category_AudioVideo")
        press("settings_category_AudioVideo", Key.DirectionDown, 3)
        awaitFocus("settings_category_Storage")
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.onNodeWithTag("settings_category_Storage").assertIsFocused()
    }

    @Test
    fun everyOriginalCategoryCanOpenAndLeftReturnsToTheSameRow() {
        setContent()
        awaitFocus("settings_category_AudioVideo")
        SettingsMenuNavItem.entries.forEachIndexed { index, category ->
            if (index > 0) press("settings_category_${SettingsMenuNavItem.entries[index - 1].name}", Key.DirectionDown)
            val tag = "settings_category_${category.name}"
            awaitFocus(tag)
            press(tag, Key.DirectionCenter)
            awaitFocus("page_action")
            composeRule.onNodeWithTag("settings_${category.name}", useUnmergedTree = true).assertIsDisplayed()
            press("page_action", Key.DirectionLeft)
            awaitFocus(tag)
        }
    }

    @Test
    fun longPageReachesAndOperatesTheLastSwitchThenCanReturnToTheTop() {
        var changed = false
        setContent { _ ->
            var checked by remember { mutableStateOf(false) }
            SettingsColumn {
                SettingSectionTitle("较长的真实设置组")
                repeat(24) { index ->
                    SettingListItem(Modifier.testTag("row_$index"), "设置 $index", "保留设置说明", {})
                }
                SettingSwitchListItem(
                    modifier = Modifier.testTag("last_switch"),
                    title = "最后一项",
                    supportText = "位于所有设置之后",
                    checked = checked,
                    onCheckedChange = {
                        checked = it
                        changed = it
                    },
                )
            }
        }
        awaitFocus("settings_category_AudioVideo")
        press("settings_category_AudioVideo", Key.DirectionCenter)
        awaitFocus("row_0")
        press("row_0", Key.DirectionDown, 24)
        awaitFocus("last_switch")
        composeRule.onNodeWithTag("last_switch").assertIsDisplayed()
        press("last_switch", Key.DirectionCenter)
        composeRule.runOnIdle { assertThat(changed).isTrue() }
        composeRule.onNodeWithText("打开").assertIsDisplayed()
        press("last_switch", Key.DirectionUp, 24)
        awaitFocus("row_0")
        composeRule.onNodeWithTag("row_0").assertIsDisplayed()
    }

    @Test
    fun systemBackRestoresCategoryBeforeLeavingSettings() {
        var exits = 0
        setContent(onBack = { exits++ })
        awaitFocus("settings_category_AudioVideo")
        press("settings_category_AudioVideo", Key.DirectionDown, 2)
        awaitFocus("settings_category_Other")
        press("settings_category_Other", Key.DirectionCenter)
        awaitFocus("page_action")
        pressBack()
        awaitFocus("settings_category_Other")
        composeRule.runOnIdle { assertThat(exits).isEqualTo(0) }
        pressBack()
        composeRule.runOnIdle { assertThat(exits).isEqualTo(1) }
    }

    @Test
    fun savedStateRestoresThePageScrollAndLastAction() {
        var actions = 0
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                SettingsBrowser { _ ->
                    SettingsColumn {
                        repeat(22) { index ->
                            SettingListItem(Modifier.testTag("saved_$index"), "项目 $index", "", { actions++ })
                        }
                    }
                }
            }
        }
        awaitFocus("settings_category_AudioVideo")
        press("settings_category_AudioVideo", Key.DirectionCenter)
        awaitFocus("saved_0")
        press("saved_0", Key.DirectionDown, 21)
        awaitFocus("saved_21")
        restoration.emulateSavedInstanceStateRestore()
        awaitFocus("saved_21")
        composeRule.onNodeWithTag("saved_21").assertIsDisplayed()
        press("saved_21", Key.DirectionCenter)
        composeRule.runOnIdle { assertThat(actions).isEqualTo(1) }
    }

    @Test
    fun selectedLastOptionIsVisibleAndCanMoveWithoutFocusBeingReset() {
        var selected: Choice? = null
        setContent { _ ->
            var show by remember { mutableStateOf(false) }
            var value by remember { mutableStateOf(Choice.Twenty) }
            SettingsColumn {
                SettingListItem(Modifier.testTag("option_anchor"), "选项设置", "当前：${value.ordinal + 1}", { show = true })
            }
            if (show) {
                OptionDialog(
                    options = Choice.entries.toTypedArray(),
                    selectedOption = value,
                    onDismiss = { show = false },
                    onSelect = {
                        selected = it
                        value = it
                    },
                    getDisplayName = { "选项 ${it.ordinal + 1}" },
                )
            }
        }
        awaitFocus("settings_category_AudioVideo")
        press("settings_category_AudioVideo", Key.DirectionCenter)
        awaitFocus("option_anchor")
        press("option_anchor", Key.DirectionCenter)
        awaitTextFocus("选项 20")
        composeRule.onNodeWithText("选项 20").assertIsDisplayed()
        composeRule.onNodeWithText("选项 20").performKeyInput { pressKey(Key.DirectionUp) }
        awaitTextFocus("选项 19")
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.onNodeWithText("选项 19").assertIsFocused()
        composeRule.onNodeWithText("选项 19").performKeyInput { pressKey(Key.DirectionCenter) }
        awaitFocus("option_anchor")
        composeRule.runOnIdle { assertThat(selected).isEqualTo(Choice.Nineteen) }
    }

    @Test
    fun optionDialogBackDoesNotAlsoLeaveTheCategory() {
        setContent { _ ->
            var show by remember { mutableStateOf(false) }
            SettingsColumn {
                SettingListItem(Modifier.testTag("option_anchor"), "可选设置", "", { show = true })
            }
            if (show) {
                OptionDialog(
                    options = Choice.entries.toTypedArray(),
                    selectedOption = Choice.One,
                    onDismiss = { show = false },
                    onSelect = {},
                    getDisplayName = { "选项 ${it.ordinal + 1}" },
                )
            }
        }
        awaitFocus("settings_category_AudioVideo")
        press("settings_category_AudioVideo", Key.DirectionCenter)
        awaitFocus("option_anchor")
        repeat(3) {
            press("option_anchor", Key.DirectionCenter)
            awaitTextFocus("选项 1")
            pressBack()
            awaitFocus("option_anchor")
            composeRule.onNodeWithTag("settings_AudioVideo", useUnmergedTree = true).assertIsDisplayed()
        }
        pressBack()
        awaitFocus("settings_category_AudioVideo")
    }

    @Test
    fun deviceInformationKeepsItsRealCodecNavigationAction() {
        var opened = false
        setContent { _ -> InfoSetting(onOpenMediaCodec = { opened = true }) }
        awaitFocus("settings_category_AudioVideo")
        press("settings_category_AudioVideo", Key.DirectionDown, 4)
        awaitFocus("settings_category_Info")
        press("settings_category_Info", Key.DirectionCenter)
        awaitTextFocus("编解码信息")
        composeRule.onNodeWithText("编解码信息").performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(opened).isTrue() }
    }

    private enum class Choice {
        One,
        Two,
        Three,
        Four,
        Five,
        Six,
        Seven,
        Eight,
        Nine,
        Ten,
        Eleven,
        Twelve,
        Thirteen,
        Fourteen,
        Fifteen,
        Sixteen,
        Seventeen,
        Eighteen,
        Nineteen,
        Twenty,
    }
}
