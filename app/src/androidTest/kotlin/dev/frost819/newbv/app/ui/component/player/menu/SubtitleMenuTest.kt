package dev.frost819.newbv.app.ui.component.player.menu

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.state.player.PlayerUiState
import dev.frost819.newbv.app.viewmodel.player.VideoPlayerMenuNavItem
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.data.datastore.SubtitleStyle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 字幕浮层新增粗体仍通过真实 MenuController 回调，保持轨道与原有数值菜单可达。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SubtitleMenuTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun remoteToggleUpdatesTheRealBoldCallbackWithoutLosingTheOriginalSubtitleActions() {
        val state = mutableStateOf(PlayerUiState())
        val changes = mutableListOf<Boolean>()
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                MenuController(
                    show = true,
                    uiState = state.value,
                    selectedMenu = VideoPlayerMenuNavItem.ClosedCaption,
                    onAspectRatioChange = {},
                    onAudioChange = {},
                    onDanmakuSwitchChange = {},
                    onDanmakuSizeChange = {},
                    onDanmakuOpacityChange = {},
                    onDanmakuSpeedFactorChange = {},
                    onDanmakuAreaChange = {},
                    onSubtitleChange = {},
                    onSubtitleSizeChange = {},
                    onSubtitleBackgroundOpacityChange = {},
                    onSubtitleBottomPadding = {},
                    onSubtitleBoldChange = { enabled ->
                        changes += enabled
                        state.value = state.value.copy(subtitleState = state.value.subtitleState.copy(bold = enabled))
                    },
                )
            }
        }
        rule.waitUntil(5_000) {
            rule.onAllNodes(hasText("字幕轨道") and isFocused()).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("字幕轨道").performKeyInput { repeat(2) { pressKey(Key.DirectionDown) } }
        rule
            .onNodeWithText("粗体")
            .assertIsFocused()
            .assertIsNotSelected()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        rule
            .onNodeWithText("粗体")
            .assertIsFocused()
            .assertIsSelected()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        rule
            .onNodeWithText("粗体")
            .assertIsFocused()
            .assertIsNotSelected()
            .performKeyInput { repeat(3) { pressKey(Key.DirectionDown) } }
        rule
            .onNodeWithText("底部间距")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        rule
            .onNodeWithText("字幕背景不透明度")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        rule
            .onNodeWithText("大小")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        rule.onNodeWithText("粗体").performKeyInput { repeat(2) { pressKey(Key.DirectionUp) } }
        rule.onNodeWithText("字幕轨道").assertIsFocused()
        rule.runOnIdle { assertThat(changes).containsExactly(true, false).inOrder() }
    }

    @Test
    fun styleSubmenuSelectsCurrentValueAndBackRestoresTheStyleEntry() {
        val state = mutableStateOf(PlayerUiState())
        val changes = mutableListOf<SubtitleStyle>()
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                MenuController(
                    show = true,
                    uiState = state.value,
                    selectedMenu = VideoPlayerMenuNavItem.ClosedCaption,
                    onAspectRatioChange = {},
                    onAudioChange = {},
                    onDanmakuSwitchChange = {},
                    onDanmakuSizeChange = {},
                    onDanmakuOpacityChange = {},
                    onDanmakuSpeedFactorChange = {},
                    onDanmakuAreaChange = {},
                    onSubtitleChange = {},
                    onSubtitleSizeChange = {},
                    onSubtitleBackgroundOpacityChange = {},
                    onSubtitleBottomPadding = {},
                    onSubtitleStyleChange = { style ->
                        changes += style
                        state.value = state.value.copy(subtitleState = state.value.subtitleState.copy(style = style))
                    },
                )
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("字幕轨道") and isFocused()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("字幕轨道").performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithText("样式").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("黑底白字") and isFocused()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasText("黑底白字") and isFocused()).assertIsSelected().performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNode(hasText("边框文字") and isFocused()).assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNode(hasText("边框文字") and isFocused()).assertIsSelected()
        pressBack()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("样式") and isFocused()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("样式").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("边框文字") and isFocused()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasText("边框文字") and isFocused()).assertIsSelected()
        rule.runOnIdle {
            assertThat(changes).containsExactly(SubtitleStyle.Outline)
            assertThat(state.value.subtitleState.opacity).isEqualTo(0.4f)
            assertThat(state.value.subtitleId).isEqualTo(-1L)
        }
    }
}
