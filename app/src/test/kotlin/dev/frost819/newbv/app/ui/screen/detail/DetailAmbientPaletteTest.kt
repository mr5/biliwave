package dev.frost819.newbv.app.ui.screen.detail

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 验证封面环境色随主色变化，并排除透明、白色标题和暗色留白。 */
class DetailAmbientPaletteTest {
    @Test
    fun `empty and neutral covers use dark neutral fallback`() {
        val empty = detailAmbientPalette(intArrayOf())
        val neutral = detailAmbientPalette(intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF888888.toInt()))

        assertThat(neutral).isEqualTo(empty)
        assertThat(empty.top).isEqualTo(Color(0xFF080A0B))
    }

    @Test
    fun `white lettering and transparent colors do not override saturated cover`() {
        val purple = 0xFF7700FF.toInt()
        val mixed = IntArray(100) { 0xFFFFFFFF.toInt() }.toList() + listOf(purple, 0x0000FF00)

        val accent = detailAmbientPalette(mixed.toIntArray()).accent
        assertThat(accent.red).isGreaterThan(accent.green)
        assertThat(accent.blue).isGreaterThan(accent.green)
    }

    @Test
    fun `purple cover produces purple field and pale pink primary action`() {
        val palette = detailAmbientPalette(intArrayOf(0xFF7700FF.toInt()))

        assertThat(palette.middle.blue).isGreaterThan(palette.middle.green)
        assertThat(palette.accent.red).isGreaterThan(palette.accent.green)
        assertThat(palette.accent.blue).isGreaterThan(palette.accent.green)
        assertThat(palette.accent.red).isGreaterThan(0.8f)
    }

    @Test
    fun `green cover produces a distinct mint action rather than fixed pink`() {
        val green = detailAmbientPalette(intArrayOf(0xFF00CC33.toInt()))
        val purple = detailAmbientPalette(intArrayOf(0xFF7700FF.toInt()))

        assertThat(green).isNotEqualTo(purple)
        assertThat(green.accent.green).isGreaterThan(green.accent.red)
    }

    @Test
    fun `mostly dark covers keep a subdued field rather than a vivid solid color`() {
        val purple = 0xFF7700FF.toInt()
        val darkCover = IntArray(100) { if (it < 3) purple else 0xFF080808.toInt() }

        assertThat(detailAmbientPalette(darkCover).middle.red)
            .isLessThan(detailAmbientPalette(intArrayOf(purple)).middle.red)
    }
}
