package dev.frost819.newbv.app.performance

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.MaterialTheme
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.core.focus.focusedBorder
import dev.frost819.newbv.core.focus.focusedScale
import dev.frost819.newbv.core.theme.LocalReduceMotion
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 验证共享焦点优化保留缩放/呼吸效果，并服从减少运动偏好。 */
@RunWith(AndroidJUnit4::class)
class FocusVisualRegressionTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun reducedMotionChangesScaleWithoutIntermediateFrames() {
        rule.mainClock.autoAdvance = false
        val card = FocusRequester()
        val other = FocusRequester()
        rule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalReduceMotion provides true) {
                    Row(Modifier.background(Color.Black).testTag("root")) {
                        Box(
                            Modifier
                                .focusRequester(card)
                                .focusedScale(0.8f)
                                .size(100.dp)
                                .background(Color.Red)
                                .testTag("card")
                                .focusable(),
                        )
                        Box(Modifier.focusRequester(other).size(100.dp).focusable())
                    }
                }
            }
        }
        rule.runOnIdle { card.requestFocus() }
        rule.mainClock.advanceTimeByFrame()
        val focusedWidth = renderedRedWidth()
        assertThat(focusedWidth).isGreaterThan(0)
        rule.runOnIdle { other.requestFocus() }
        rule.mainClock.advanceTimeByFrame()
        // 图层缩放不改变布局尺寸；直接检查实际红色内容像素，而非语义布局宽度。
        assertThat(renderedRedWidth().toFloat()).isWithin(2f).of(focusedWidth * 0.8f)
    }

    @Test
    fun reducedMotionKeepsTheFocusedBorderOpaque() {
        val red = focusedBorderRed(reduceMotion = true)
        assertThat(red).isGreaterThan(0.95f)
    }

    @Test
    fun animatedBorderStillBreathesWhenMotionIsEnabled() {
        val red = focusedBorderRed(reduceMotion = false)
        assertThat(red).isLessThan(0.9f)
        assertThat(red).isGreaterThan(0.1f)
    }

    private fun renderedRedWidth(): Int {
        val image = rule.onNodeWithTag("root").captureToImage().toPixelMap()
        return (0 until image.width).count { x ->
            val color = image[x, image.height / 2]
            color.red > 0.9f && color.green < 0.1f && color.blue < 0.1f
        }
    }

    private fun focusedBorderRed(reduceMotion: Boolean): Float {
        rule.mainClock.autoAdvance = false
        val card = FocusRequester()
        rule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
                    Box(
                        Modifier
                            .size(100.dp)
                            .background(Color.Black)
                            .focusRequester(card)
                            .focusedBorder(animate = true, color = Color.Red, width = 4.dp)
                            .testTag("border")
                            .focusable(),
                    )
                }
            }
        }
        rule.runOnIdle { card.requestFocus() }
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(500)
        val image = rule.onNodeWithTag("border").captureToImage().toPixelMap()
        return image[1, image.height / 2].red
    }
}
