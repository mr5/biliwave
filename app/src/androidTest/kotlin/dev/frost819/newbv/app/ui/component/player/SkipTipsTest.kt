package dev.frost819.newbv.app.ui.component.player

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.MaterialTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 连播提示独立于播放控件显示剩余时间、加载状态，并在取消后消失。 */
@RunWith(AndroidJUnit4::class)
class SkipTipsTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun automaticNextShowsRemainingSecondsThenLoadingAndHidesOnCancel() {
        val remaining = mutableStateOf(5)
        val visible = mutableStateOf(true)
        rule.setContent {
            MaterialTheme {
                SkipTips(
                    showBackToStart = false,
                    showSkipToNextEp = visible.value,
                    showPreviewTip = false,
                    playNextCountdownSeconds = remaining.value,
                )
            }
        }
        rule.onNodeWithText("5 秒后自动播放下一个视频").assertIsDisplayed()
        rule.runOnIdle { remaining.value = 4 }
        rule.onNodeWithText("4 秒后自动播放下一个视频").assertIsDisplayed()
        rule.onNodeWithText("5 秒后自动播放下一个视频").assertDoesNotExist()
        rule.runOnIdle { remaining.value = 0 }
        rule.onNodeWithText("正在加载下一个视频…").assertIsDisplayed()
        rule.runOnIdle { visible.value = false }
        rule.onNodeWithText("正在加载下一个视频…").assertDoesNotExist()
    }
}
