package dev.frost819.newbv.app.ui.component.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.bilisubtitle.entity.SubtitleItem
import dev.frost819.newbv.bilisubtitle.entity.Timestamp
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.data.datastore.SubtitleStyle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 视频时间轴与预览共用字形；空白字幕时间不显示调试占位。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class BottomSubtitleTest {
    @get:Rule val rule = createComposeRule()

    private fun layout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    @Test
    fun playbackAndPreviewUseTheSameBoldSizeAndGapsShowNoCaption() {
        val time = mutableStateOf(5_000L)
        val bold = mutableStateOf(false)
        val cue = SubtitleItem(Timestamp(0, 0, 0, 0), Timestamp(0, 0, 10, 0), "真实时间轴字幕")
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                Box {
                    BottomSubtitle(
                        subtitleData = listOf(cue),
                        currentTime = time.value,
                        fontSize = 30.sp,
                        opacity = 0.7f,
                        padding = 12.dp,
                        bold = bold.value,
                    )
                    SubtitleCueText("预览字幕", 30.sp, 0.7f, bold.value, Modifier.align(Alignment.TopCenter))
                }
            }
        }
        rule.onNodeWithText("真实时间轴字幕").assertIsDisplayed()
        assertThat(layout("真实时间轴字幕").layoutInput.style.fontWeight).isEqualTo(FontWeight.Normal)
        rule.runOnIdle { bold.value = true }
        assertThat(layout("真实时间轴字幕").layoutInput.style.fontWeight).isEqualTo(FontWeight.Bold)
        assertThat(layout("真实时间轴字幕").layoutInput.style).isEqualTo(layout("预览字幕").layoutInput.style)
        rule.runOnIdle { time.value = 15_000L }
        rule.onNodeWithText("真实时间轴字幕").assertDoesNotExist()
        rule.onNodeWithText("【DEBUG】无内容").assertDoesNotExist()
        rule.onNodeWithText("预览字幕").assertIsDisplayed()
    }

    @Test
    fun outlineDrawsGlyphStrokeWithoutABackgroundRectangleAndExposesCaptionOnlyOnce() {
        val style = mutableStateOf(SubtitleStyle.BlackWhite)
        val caption = "字幕 Mixed 0123\n边框文字"
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                Box(Modifier.fillMaxSize().background(Color(0xFF5CB8E6)), contentAlignment = Alignment.Center) {
                    SubtitleCueText(
                        text = caption,
                        fontSize = 32.sp,
                        opacity = 1f,
                        bold = false,
                        modifier = Modifier.testTag("rendered_caption"),
                        style = style.value,
                    )
                }
            }
        }
        val normal = rule.onNodeWithTag("rendered_caption").captureToImage().toPixelMap()
        val normalLayout = layout(caption)
        rule.runOnIdle { style.value = SubtitleStyle.Outline }
        rule
            .onAllNodes(
                androidx.compose.ui.test
                    .hasText(caption),
            ).assertCountEquals(1)
        val outlined = rule.onNodeWithTag("rendered_caption").captureToImage().toPixelMap()
        val outlinedLayout = layout(caption)
        assertThat(outlined.width).isEqualTo(normal.width)
        assertThat(outlined.height).isEqualTo(normal.height)
        assertThat(outlinedLayout.size).isEqualTo(normalLayout.size)
        assertThat(outlinedLayout.lineCount).isEqualTo(2)
        assertThat(outlinedLayout.didOverflowHeight).isFalse()
        assertThat(outlinedLayout.didOverflowWidth).isFalse()
        // 真正截图像素：原样式存在黑底；描边样式大部分透明且字形边缘确有黑色墨迹。
        assertThat(normal.fraction { it.red < 0.15f && it.green < 0.15f && it.blue < 0.15f }).isGreaterThan(0.5f)
        assertThat(outlined.fraction { it.green > 0.6f && it.blue > 0.7f && it.red < 0.5f }).isGreaterThan(0.5f)
        val blackOutline = outlined.fraction { it.red < 0.2f && it.green < 0.2f && it.blue < 0.2f }
        assertThat(blackOutline).isGreaterThan(0f)
        assertThat(blackOutline).isLessThan(0.15f)
        assertThat(outlined.fraction { it.red > 0.9f && it.green > 0.9f && it.blue > 0.9f }).isGreaterThan(0.02f)
        rule.runOnIdle { style.value = SubtitleStyle.BlackWhite }
        val restored = rule.onNodeWithTag("rendered_caption").captureToImage().toPixelMap()
        assertThat(restored.fraction { it.red < 0.15f && it.green < 0.15f && it.blue < 0.15f }).isGreaterThan(0.5f)
    }

    @Test
    fun outlinePlaybackAndPreviewShareBoldMultilineLayoutAndRespectActualVideoTiming() {
        val time = mutableStateOf(5_000L)
        val caption = "边框 Mixed\n0123 字幕"
        val cue = SubtitleItem(Timestamp(0, 0, 0, 0), Timestamp(0, 0, 10, 0), caption)
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                Box(Modifier.width(400.dp)) {
                    BottomSubtitle(
                        subtitleData = listOf(cue),
                        currentTime = time.value,
                        fontSize = 48.sp,
                        opacity = 0.8f,
                        padding = 24.dp,
                        bold = true,
                        style = SubtitleStyle.Outline,
                    )
                    SubtitleCueText(
                        text = "设置 Mixed\n0123 字幕",
                        fontSize = 48.sp,
                        opacity = 0.8f,
                        bold = true,
                        modifier = Modifier.align(Alignment.TopCenter),
                        style = SubtitleStyle.Outline,
                    )
                }
            }
        }
        val videoLayout = layout(caption)
        assertThat(videoLayout.layoutInput.style).isEqualTo(layout("设置 Mixed\n0123 字幕").layoutInput.style)
        assertThat(videoLayout.layoutInput.style.fontWeight).isEqualTo(FontWeight.Bold)
        assertThat(videoLayout.didOverflowHeight).isFalse()
        assertThat(videoLayout.didOverflowWidth).isFalse()
        rule.runOnIdle { time.value = 15_000L }
        rule.onNodeWithText(caption).assertDoesNotExist()
        rule.onNodeWithText("设置 Mixed\n0123 字幕").assertIsDisplayed()
    }

    private fun PixelMap.fraction(predicate: (Color) -> Boolean): Float {
        var matching = 0
        for (y in 0 until height) for (x in 0 until width) if (predicate(this[x, y])) matching++
        return matching.toFloat() / (width * height)
    }
}
