package dev.frost819.newbv.app.ui.component.player.menu.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.MaterialTheme
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.settings.ValueEditor
import dev.frost819.newbv.app.ui.component.settings.ValueScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 播放器菜单的遥控器焦点和方向键行为测试。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class MenuRemoteFocusTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun radioMenu_rightKey_returnsToParent() {
        var returnedToParent = false

        composeRule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.fillMaxSize().width(400.dp)) {
                    RadioMenuList(
                        items = listOf("选项一", "选项二"),
                        selected = 0,
                        onSelectedChanged = {},
                        onFocusBackToParent = { returnedToParent = true },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("选项一").requestFocus()
        composeRule.onNodeWithText("选项一").performKeyInput {
            pressKey(Key.DirectionRight)
        }

        assertTrue(returnedToParent)
    }

    @Test
    fun checkBoxMenu_rightKey_returnsToParent_withoutChangingSelection() {
        var returnedToParent = false
        var selectedIndexes = listOf(0)

        composeRule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.fillMaxSize().width(400.dp)) {
                    CheckBoxMenuList(
                        items = listOf("选项一", "选项二"),
                        selected = selectedIndexes,
                        onSelectedChanged = { selectedIndexes = it },
                        onFocusBackToParent = { returnedToParent = true },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("选项一").requestFocus()
        composeRule.onNodeWithText("选项一").performKeyInput {
            pressKey(Key.DirectionRight)
        }

        assertTrue(returnedToParent)
        assertEquals(listOf(0), selectedIndexes)
    }

    @Test
    fun numericEditorHandlesKeysTouchAndConfirmationWithoutExtraChanges() {
        var value by mutableStateOf(0.70f)
        var confirmed = 0
        composeRule.setContent {
            MaterialTheme {
                ValueEditor(ValueScale.Opacity, value, { value = it }, { confirmed++ })
            }
        }
        val editor = composeRule.onNodeWithTag("value_editor")
        editor.requestFocus()
        editor.performKeyInput { repeat(3) { pressKey(Key.DirectionRight) } }
        composeRule.runOnIdle { assertEquals(0.73f, value) }
        editor.performKeyInput { repeat(3) { pressKey(Key.DirectionLeft) } }
        composeRule.runOnIdle { assertEquals(0.70f, value) }
        composeRule.onNodeWithContentDescription("减小").performTouchInput { click() }
        composeRule.runOnIdle { assertEquals(0.69f, value) }
        composeRule.onNodeWithContentDescription("增大").performTouchInput { click() }
        editor.performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle {
            assertEquals(0.70f, value)
            assertEquals(1, confirmed)
        }
    }

    @Test
    fun collapsedMenuIconHasVerticalInsetsAndPaddingIsClickable() {
        var clicks = 0
        composeRule.setContent {
            MaterialTheme {
                MenuListItem(
                    modifier = Modifier.testTag("collapsed_menu"),
                    text = "弹幕",
                    icon = TvIcons.Danmaku,
                    expanded = false,
                    selected = false,
                    onClick = { clicks++ },
                )
            }
        }
        val button = composeRule.onNodeWithTag("collapsed_menu")
        val target = button.fetchSemanticsNode().boundsInRoot
        val icon =
            composeRule
                .onNodeWithTag("menu_list_icon_弹幕", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        val density = composeRule.density.density
        assertThat(icon.center.x).isWithin(density).of(target.center.x)
        assertThat(icon.center.y).isWithin(density).of(target.center.y)
        assertThat((icon.top - target.top) / density).isAtLeast(6f)
        assertThat((target.bottom - icon.bottom) / density).isAtLeast(6f)
        button.performTouchInput { click(Offset(center.x, 8f * density)) }
        composeRule.runOnIdle { assertThat(clicks).isEqualTo(1) }
    }

    @Test
    fun emptyRadioMenu_exposesAnExplanationAndReturnAction() {
        var returnedToParent = false

        composeRule.setContent {
            MaterialTheme {
                RadioMenuList(
                    items = emptyList(),
                    onSelectedChanged = {},
                    onFocusBackToParent = { returnedToParent = true },
                )
            }
        }
        composeRule.onNodeWithText("暂无可用选项").assertIsDisplayed()
        composeRule.onNodeWithText("返回").requestFocus()
        composeRule.onNodeWithText("返回").performKeyInput { pressKey(Key.DirectionCenter) }

        assertTrue(returnedToParent)
    }
}
