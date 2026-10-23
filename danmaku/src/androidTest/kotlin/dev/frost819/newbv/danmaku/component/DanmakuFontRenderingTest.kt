package dev.frost819.newbv.danmaku.component

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.kuaishou.akdanmaku.DanmakuConfig
import com.kuaishou.akdanmaku.data.DanmakuItem
import com.kuaishou.akdanmaku.data.DanmakuItemData
import com.kuaishou.akdanmaku.render.SimpleRenderer
import com.kuaishou.akdanmaku.ui.DanmakuDisplayer
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.LocalUiFontFamily
import dev.frost819.newbv.core.theme.UiNativeTypefaces
import dev.frost819.newbv.core.theme.rememberUiNativeTypefaces
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

/** 用 Android 原生 TextPaint / Canvas 验证主题字形、真实度量及切换后的高度缓存。 */
@RunWith(AndroidJUnit4::class)
class DanmakuFontRenderingTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun canvasBridgeReusesBothExactThemeTypefaceInstances() {
        var native: UiNativeTypefaces? = null
        var regular: Typeface? = null
        var semibold: Typeface? = null
        composeRule.setContent {
            BVTheme {
                native = rememberUiNativeTypefaces()
                val resolver = LocalFontFamilyResolver.current
                val family = LocalUiFontFamily.current
                if (family == FontFamily.SansSerif) {
                    regular = Typeface.DEFAULT
                    semibold = Typeface.DEFAULT_BOLD
                } else {
                    regular =
                        resolver
                            .resolve(
                                family,
                                FontWeight.Normal,
                                fontSynthesis = FontSynthesis.None,
                            ).value as Typeface
                    semibold =
                        resolver
                            .resolve(
                                family,
                                FontWeight.SemiBold,
                                fontSynthesis = FontSynthesis.None,
                            ).value as Typeface
                }
            }
        }
        composeRule.runOnIdle {
            assertThat(requireNotNull(native).regular).isSameInstanceAs(regular)
            assertThat(requireNotNull(native).semibold).isSameInstanceAs(semibold)
        }
    }

    @Test
    fun bothThemeWeightsMeasureAndDrawTheSameMixedTextWithTheSameTypeface() {
        var native: UiNativeTypefaces? = null
        composeRule.setContent { BVTheme { native = rememberUiNativeTypefaces() } }
        composeRule.runOnIdle {
            val typefaces = requireNotNull(native)
            val renderer = SimpleRenderer()
            renderer.updateTypefaces(typefaces.regular, typefaces.semibold)
            val item = mixedItem()
            listOf(false, true, false).forEach { bold ->
                val config = DanmakuConfig(bold = bold, textSizeScale = 1.75f)
                val typeface = if (bold) typefaces.semibold else typefaces.regular
                assertMeasuredAndDrawnFrame(renderer, item, config, typeface)
            }
        }
    }

    @Test
    fun heightCacheSeparatesDifferentNativeMetricsAtTheSameSizeAndAfterFontSwitch() {
        composeRule.setContent {}
        composeRule.runOnIdle {
            val config = DanmakuConfig(bold = false, textSizeScale = 2.8f)
            val candidates =
                listOf("sans-serif", "serif", "monospace", "cursive")
                    .map { Typeface.create(it, Typeface.NORMAL) }
            val regular = candidates.first()
            val regularHeight = expectedHeight(regular, config)
            val other = candidates.first { expectedHeight(it, config) != regularHeight }
            val renderer = SimpleRenderer()
            val item = mixedItem()

            renderer.updateTypefaces(regular, other)
            assertMeasuredAndDrawnFrame(renderer, item, config, regular)
            assertMeasuredAndDrawnFrame(renderer, item, config.copy(bold = true), other)
            assertMeasuredAndDrawnFrame(renderer, item, config, regular)

            renderer.updateTypefaces(other, regular)
            assertMeasuredAndDrawnFrame(renderer, item, config, other)
            assertMeasuredAndDrawnFrame(renderer, item, config.copy(bold = true), regular)
        }
    }

    private fun assertMeasuredAndDrawnFrame(
        renderer: SimpleRenderer,
        item: DanmakuItem,
        config: DanmakuConfig,
        typeface: Typeface,
    ) {
        val paint = expectedPaint(typeface, config)
        val size = renderer.measure(item, displayer, config)
        assertThat(size.width).isEqualTo(paint.measureText(item.data.content).roundToInt() + 6)
        assertThat(size.height).isEqualTo(expectedHeight(typeface, config))

        val actual = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        renderer.draw(item, Canvas(actual), displayer, config)
        val expected = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        val stroke =
            TextPaint(paint).apply {
                color = Color.BLACK
                strokeWidth = 3f
                style = Paint.Style.FILL_AND_STROKE
            }
        Canvas(expected).apply {
            val baseline = 3f - paint.ascent()
            drawText(item.data.content, 3f, baseline, stroke)
            drawText(item.data.content, 3f, baseline, paint)
        }
        assertThat(actual.sameAs(expected)).isTrue()
        actual.recycle()
        expected.recycle()
    }

    private fun expectedHeight(
        typeface: Typeface,
        config: DanmakuConfig,
    ): Int {
        val metrics = expectedPaint(typeface, config).fontMetrics
        return (metrics.descent - metrics.ascent + metrics.leading).roundToInt() + 6
    }

    private fun expectedPaint(
        typeface: Typeface,
        config: DanmakuConfig,
    ) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = 25f * (displayer.density - 0.6f) * config.textSizeScale
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private fun mixedItem() =
        DanmakuItem(
            DanmakuItemData(
                danmakuId = 1,
                position = 0,
                content = "弹幕 推荐 Python BV1qW4y1a7fU",
                mode = DanmakuItemData.DANMAKU_MODE_ROLLING,
                textSize = 25,
                textColor = Color.WHITE,
            ),
        )

    private val displayer =
        object : DanmakuDisplayer {
            override var height = 1080
            override var width = 1920
            override val margin = 4
            override val allMarginTop = 0f
            override val density = 2f
            override val scaleDensity = 2f
            override val densityDpi = 320
        }
}
