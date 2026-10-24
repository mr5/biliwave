package dev.frost819.newbv.app.ui.component.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.Text
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.BiliWaveDesign
import dev.frost819.newbv.core.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 标准组件必须在遥控器焦点、持久选择、禁用与深浅主题中维持清晰一致的状态。 */
@RunWith(AndroidJUnit4::class)
class BiliControlsTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun choiceKeepsRealPaddingAndDoesNotConfuseFocusWithSelection() {
        val selected = mutableStateOf(false)
        composeRule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, reduceMotion = true) {
                Column(Modifier.padding(20.dp)) {
                    BiliChoiceChip(selected.value, { selected.value = !selected.value }, Modifier.testTag("choice")) {
                        Text("学习", Modifier.testTag("label"))
                    }
                }
            }
        }
        val choice = composeRule.onNodeWithTag("choice")
        choice.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        choice.assertIsFocused().assertIsNotSelected().assertHeightIsAtLeast(BiliWaveDesign.ControlHeight)
        val bounds = choice.fetchSemanticsNode().boundsInRoot
        val label = composeRule.onNodeWithTag("label", true).fetchSemanticsNode().boundsInRoot
        assertThat(label.left - bounds.left).isAtLeast(16f)
        assertThat(bounds.right - label.right).isAtLeast(16f)
        val originalWidth = bounds.width

        fun assertCenteredAndStable() {
            val chipBounds = choice.fetchSemanticsNode().boundsInRoot
            val textBounds = composeRule.onNodeWithTag("label", true).fetchSemanticsNode().boundsInRoot
            assertThat(kotlin.math.abs(chipBounds.center.x - textBounds.center.x)).isLessThan(1f)
            assertThat(chipBounds.width).isEqualTo(originalWidth)
        }
        assertCenteredAndStable()
        choice.performClick().assertIsSelected().assertIsFocused()
        assertCenteredAndStable()
        choice.performClick().assertIsNotSelected().assertIsFocused()
        assertCenteredAndStable()
    }

    @Test fun disabledControlsCannotMutateThroughSemanticOrTouchCallbacks() {
        var clicks = 0
        composeRule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BiliButton({ clicks++ }, Modifier.testTag("button"), enabled = false) { Text("保存中") }
                    BiliChoiceChip(false, { clicks++ }, Modifier.testTag("choice"), enabled = false) { Text("分类") }
                    BiliIconButton({ clicks++ }, Modifier.testTag("icon"), enabled = false) { Text("+") }
                }
            }
        }
        for (tag in listOf("button", "choice", "icon")) {
            composeRule.onNodeWithTag(tag).assertIsNotEnabled().performClick()
        }
        assertThat(clicks).isEqualTo(0)
    }

    @Test fun iconActionHasPredictableSizeAndExecutesFirstClickOnce() {
        var clicks = 0
        composeRule.setContent { BVTheme { BiliIconButton({ clicks++ }, Modifier.testTag("icon")) { Text("+") } } }
        composeRule.onNodeWithTag("icon").assertWidthIsEqualTo(BiliWaveDesign.IconControlSize).performClick()
        assertThat(clicks).isEqualTo(1)
    }

    @Test fun focusHasReadableInverseColorsInBothThemes() {
        val mode = mutableStateOf(ThemeMode.Dark)
        composeRule.setContent {
            BVTheme(themeMode = mode.value, reduceMotion = true) {
                Column(Modifier.padding(20.dp)) { BiliButton({}, Modifier.testTag("button")) { Text("确认") } }
            }
        }
        for (theme in listOf(ThemeMode.Dark, ThemeMode.Light)) {
            composeRule.runOnIdle { mode.value = theme }
            val button = composeRule.onNodeWithTag("button")
            button.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            val pixels = button.captureToImage().toPixelMap()
            val sample = pixels[pixels.width / 2, 4]
            assertThat(sample.red > 0.8f && sample.green > 0.8f && sample.blue > 0.8f)
                .isEqualTo(theme == ThemeMode.Dark)
            assertThat(sample.alpha).isEqualTo(Color.White.alpha)
        }
    }
}
