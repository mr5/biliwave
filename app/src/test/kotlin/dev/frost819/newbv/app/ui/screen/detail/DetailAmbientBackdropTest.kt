package dev.frost819.newbv.app.ui.screen.detail

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** 普通封面低频场的空间色彩、暗角、固定资源上界及近黑回退。 */
class DetailAmbientBackdropTest {
    private val count = DETAIL_BACKDROP_WIDTH * DETAIL_BACKDROP_HEIGHT

    private fun red(color: Int) = (color ushr 16) and 255

    private fun green(color: Int) = (color ushr 8) and 255

    private fun blue(color: Int) = color and 255

    private fun brightness(color: Int) = red(color) + green(color) + blue(color)

    @Test
    fun `opposite cover regions keep different real hues instead of becoming one dominant color`() {
        val source =
            IntArray(count) {
                if (it % DETAIL_BACKDROP_WIDTH <
                    DETAIL_BACKDROP_WIDTH / 2
                ) {
                    0xFFFF2020.toInt()
                } else {
                    0xFF2020FF.toInt()
                }
            }
        val output = requireNotNull(detailAmbientBackdrop(source))
        val left = output[5 * DETAIL_BACKDROP_WIDTH + 6]
        val right = output[5 * DETAIL_BACKDROP_WIDTH + 25]
        assertThat(red(left)).isGreaterThan(blue(left))
        assertThat(blue(right)).isGreaterThan(red(right))
    }

    @Test
    fun `radial shade preserves upper center and darkens every corner without dimming action colors`() {
        val source = IntArray(count) { 0xFF7700FF.toInt() }
        val before = detailAmbientPalette(source)
        val output = requireNotNull(detailAmbientBackdrop(source))
        val center = brightness(output[3 * DETAIL_BACKDROP_WIDTH + 16])
        for (index in listOf(0, DETAIL_BACKDROP_WIDTH - 1, count - DETAIL_BACKDROP_WIDTH, count - 1)) {
            assertThat(brightness(output[index])).isLessThan(center)
        }
        assertThat(detailAmbientPalette(source)).isEqualTo(before)
        assertThat(before.accent.red).isGreaterThan(0.8f)
    }

    @Test
    fun `source lettering detail is removed before the tiny bitmap is expanded`() {
        val source =
            IntArray(count) {
                if ((it / DETAIL_BACKDROP_WIDTH + it % DETAIL_BACKDROP_WIDTH) % 2 ==
                    0
                ) {
                    0xFFFFFFFF.toInt()
                } else {
                    0xFF6600FF.toInt()
                }
            }
        val output = requireNotNull(detailAmbientBackdrop(source))
        val center = 5 * DETAIL_BACKDROP_WIDTH + 15
        assertThat(abs(brightness(output[center]) - brightness(output[center + 1]))).isLessThan(12)
        assertThat(source[center]).isNotEqualTo(source[center + 1])
    }

    @Test
    fun `transparent neutral and almost black covers keep the existing near black fallback`() {
        for (color in listOf(0x007700FF, 0xFFFFFFFF.toInt(), 0xFF888888.toInt(), 0xFF020002.toInt())) {
            assertThat(detailAmbientBackdrop(IntArray(count) { color })).isNull()
        }
    }

    @Test
    fun `processing owns only the fixed sample size and never mutates source pixels`() {
        val source = IntArray(count) { 0xFF7700FF.toInt() }
        val copy = source.copyOf()
        val output = requireNotNull(detailAmbientBackdrop(source))
        assertThat(output).hasLength(count)
        assertThat(source.asList()).containsExactlyElementsIn(copy.asList()).inOrder()
        assertThat(output.all { (it ushr 24) == 255 }).isTrue()
        assertThat(detailAmbientBackdrop(IntArray(count + 1))).isNull()
        assertThat(detailAmbientBackdrop(intArrayOf())).isNull()
    }
}
