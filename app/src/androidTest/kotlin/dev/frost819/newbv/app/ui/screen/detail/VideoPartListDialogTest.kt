package dev.frost819.newbv.app.ui.screen.detail

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.MaterialTheme
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.video.Dimension
import dev.frost819.newbv.biliapi.entity.video.VideoPage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 验证五列分 P 弹窗的当前项定位、遥控器切集和返回关闭。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class VideoPartListDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val pages =
        (1..164).map { index ->
            VideoPage(index.toLong(), index, "课程第${index}节", 90, Dimension(1920, 1080))
        }
    private var selectedCid = 0L
    private var dismissed = false

    private fun setContent(currentCid: Long) {
        composeRule.setContent {
            MaterialTheme {
                VideoPartListDialog(
                    pages = pages,
                    currentCid = currentCid,
                    lastPlayedCid = currentCid,
                    lastPlayedTime = 30,
                    onDismiss = { dismissed = true },
                    onSelect = { selectedCid = it.cid },
                )
            }
        }
    }

    private fun awaitFocused(title: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(title).fetchSemanticsNodes().any { node ->
                SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
            }
        }
        composeRule.onNodeWithText(title).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun five_column_grid_supports_horizontal_remote_selection() {
        setContent(currentCid = 1)
        awaitFocused("P1 课程第1节")
        composeRule
            .onNodeWithText("P1 课程第1节")
            .assertIsSelected()
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule
            .onNodeWithText("P2 课程第2节")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(selectedCid).isEqualTo(2L) }
    }

    @Test
    fun grid_opens_at_current_part_near_end_of_164_parts() {
        setContent(currentCid = 164)
        awaitFocused("P164 课程第164节")

        composeRule
            .onNodeWithText("P164 课程第164节")
            .assertIsSelected()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(selectedCid).isEqualTo(164L) }
    }

    @Test
    fun back_closes_dialog_without_selecting_another_part() {
        setContent(currentCid = 1)
        awaitFocused("P1 课程第1节")

        pressBack()
        composeRule.runOnIdle {
            assertThat(dismissed).isTrue()
            assertThat(selectedCid).isEqualTo(0L)
        }
    }
}
