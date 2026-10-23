package dev.frost819.newbv.app.ui.component.player

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 简介面板的真实遥控路径，以及缺少媒体元信息时的显示边界。 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class PlayerInfoSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var action = ""
    private var dismissCount = 0

    private fun setContent(
        show: Boolean = true,
        durationMillis: Long = 307_000,
        qualityBadge: String = "HD",
        hasSubtitles: Boolean = true,
        hasEpisodes: Boolean = true,
    ) {
        composeRule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                PlayerInfoSheet(
                    show = show,
                    title = "Python 多分 P 教程",
                    authorName = "黑马程序员",
                    description = "当前视频的真实简介",
                    cover = "",
                    durationMillis = durationMillis,
                    qualityBadge = qualityBadge,
                    hasSubtitles = hasSubtitles,
                    hasEpisodes = hasEpisodes,
                    onShowEpisodes = { action = "episodes" },
                    onOpenFullDetail = { action = "detail" },
                    onFromStart = { action = "restart" },
                    onDismiss = {
                        dismissCount++
                        action = "dismiss"
                    },
                )
            }
        }
    }

    private fun awaitFocus(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().any { node ->
                SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
            }
        }
        composeRule.onNodeWithText(text).assertIsFocused()
    }

    @Test
    fun shows_current_media_and_remote_down_opens_full_detail() {
        setContent()
        awaitFocus("简介")
        composeRule.onNodeWithText("黑马程序员").assertIsDisplayed()
        composeRule.onNodeWithText("当前视频的真实简介").assertIsDisplayed()
        composeRule.onNodeWithText("5分钟7秒").assertIsDisplayed()
        composeRule.onNodeWithText("HD").assertIsDisplayed()
        composeRule.onNodeWithText("CC").assertIsDisplayed()
        composeRule.onNodeWithText("简介").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("更多").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(action).isEqualTo("detail") }
    }

    @Test
    fun restart_and_back_are_reachable_without_leaving_the_player() {
        setContent()
        awaitFocus("简介")
        composeRule.onNodeWithText("简介").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("更多").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithText("从头开始").assertIsFocused()
        val target = composeRule.onNodeWithTag("player_info_action_从头开始").fetchSemanticsNode().boundsInRoot
        val content =
            composeRule
                .onNodeWithTag("player_info_action_content_从头开始", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        assertThat(content.center.x).isWithin(composeRule.density.density).of(target.center.x)
        assertThat(content.center.y).isWithin(composeRule.density.density).of(target.center.y)
        composeRule.onNodeWithText("从头开始").performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(action).isEqualTo("restart") }
        composeRule.onNodeWithText("从头开始").performKeyInput { pressKey(Key.Back) }
        composeRule.runOnIdle { assertThat(action).isEqualTo("dismiss") }
    }

    @Test
    fun moving_right_to_episode_tab_switches_without_extra_confirmation() {
        setContent()
        awaitFocus("简介")
        composeRule.onNodeWithText("简介").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.runOnIdle { assertThat(action).isEqualTo("episodes") }
    }

    @Test
    fun unknown_duration_quality_and_subtitles_are_not_fabricated() {
        setContent(durationMillis = 0, qualityBadge = "", hasSubtitles = false, hasEpisodes = false)
        awaitFocus("简介")
        composeRule.onNodeWithText("HD").assertDoesNotExist()
        composeRule.onNodeWithText("CC").assertDoesNotExist()
        composeRule.onNodeWithText("0分钟0秒").assertDoesNotExist()
        composeRule.onNodeWithText("选集").assertDoesNotExist()
    }

    @Test
    fun hidden_sheet_does_not_claim_focus() {
        setContent(show = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player-info-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertThat(action).isEmpty() }
    }

    @Test
    fun system_back_dismisses_the_sheet_before_the_player_route() {
        setContent()
        awaitFocus("简介")
        pressBack()
        composeRule.runOnIdle {
            assertThat(action).isEqualTo("dismiss")
            assertThat(dismissCount).isEqualTo(1)
        }
    }
}
