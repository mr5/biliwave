package dev.frost819.newbv.app.ui.component.player

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.MaterialTheme
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.data.VideoSharedState
import dev.frost819.newbv.app.ui.state.VideoInteractionAction
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 使用假状态验证播放器互动反馈，不调用用户账号接口。 */
@RunWith(AndroidJUnit4::class)
class VideoInteractionDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun selectedIconsChangeShapeWhileFocusedAndRestoreOnCancellation() {
        val state = mutableStateOf(VideoSharedState(aid = 1L))
        composeRule.setContent {
            MaterialTheme {
                VideoInteractionDialog(state.value, {}, {}, {}, {}, {})
            }
        }
        for (label in listOf("点赞", "投币", "收藏")) {
            composeRule.runOnIdle { state.value = VideoSharedState(aid = 1L) }
            val button = composeRule.onNodeWithTag("player_action_$label")
            button.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            button.assertIsFocused().assertIsNotSelected()
            val before = composeRule.onNodeWithTag("player_action_icon_$label", true).captureToImage().toPixelMap()
            composeRule.runOnIdle { state.value = VideoSharedState(1L, liked = true, coined = true, favorited = true) }
            button.assertIsFocused().assertIsSelected()
            val after = composeRule.onNodeWithTag("player_action_icon_$label", true).captureToImage().toPixelMap()
            assertThat(
                (0 until before.width).any { x ->
                    (0 until before.height).any { y -> before[x, y] != after[x, y] }
                },
            ).isTrue()
            composeRule.runOnIdle { state.value = VideoSharedState(aid = 1L) }
            button.assertIsFocused().assertIsNotSelected()
        }
    }

    @Test
    fun pendingCoinKeepsFocusAndBlocksAllMutationCallbacksUntilComplete() {
        val pending = mutableStateOf<VideoInteractionAction?>(VideoInteractionAction.Coin)
        var calls = 0
        composeRule.setContent {
            MaterialTheme {
                VideoInteractionDialog(
                    VideoSharedState(1L),
                    { calls++ },
                    { calls++ },
                    { calls++ },
                    { calls++ },
                    {},
                    pending.value,
                )
            }
        }
        val coin = composeRule.onNodeWithTag("player_action_投币")
        coin.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        composeRule.onNodeWithTag("player_action_progress_投币", true).assertIsDisplayed()
        composeRule.onNodeWithText("处理中…").assertIsDisplayed()
        for (label in listOf("点赞", "投币", "收藏")) {
            composeRule.onNodeWithTag("player_action_$label").performClick()
        }
        assertThat(calls).isEqualTo(0)
        // 点击其他按钮允许转移焦点；重新聚焦后，完成请求不能让焦点丢失。
        coin.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        coin.assertIsFocused()
        composeRule.runOnIdle { pending.value = null }
        coin.assertIsFocused().performClick()
        assertThat(calls).isEqualTo(0)
        composeRule.onNodeWithTag("coin_confirm").performClick()
        assertThat(calls).isEqualTo(1)
    }
}
