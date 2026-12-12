package dev.frost819.newbv.core.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 系统字体和主题排版保持一致。 */
class LocalUiFontsTest {
    @Test
    fun `card roles inherit the theme instead of forcing generic sans serif`() {
        listOf(BVTypography.navigation, BVTypography.videoTitle, BVTypography.videoCreator, BVTypography.videoStats)
            .forEach { assertThat(it.fontFamily).isNull() }
    }

    @Test
    fun `all tv and common roles receive the selected family without changing their size`() {
        val family = FontFamily.Cursive
        val tv = BVTypography.tvWithFontFamily(family)
        val common = BVTypography.commonWithFontFamily(family)
        val styles =
            listOf(
                tv.displaySmall,
                tv.displayMedium,
                tv.displayLarge,
                tv.headlineSmall,
                tv.headlineMedium,
                tv.headlineLarge,
                tv.titleSmall,
                tv.titleMedium,
                tv.titleLarge,
                tv.bodySmall,
                tv.bodyMedium,
                tv.bodyLarge,
                tv.labelSmall,
                tv.labelMedium,
                tv.labelLarge,
                common.displaySmall,
                common.displayMedium,
                common.displayLarge,
                common.headlineSmall,
                common.headlineMedium,
                common.headlineLarge,
                common.titleSmall,
                common.titleMedium,
                common.titleLarge,
                common.bodySmall,
                common.bodyMedium,
                common.bodyLarge,
                common.labelSmall,
                common.labelMedium,
                common.labelLarge,
            )
        styles.forEach {
            assertThat(it.fontFamily).isEqualTo(family)
            assertThat(it.fontSynthesis).isEqualTo(FontSynthesis.None)
        }
        assertThat(tv.titleLarge.fontSize).isEqualTo(BVTypography.tv.titleLarge.fontSize)
        assertThat(common.bodyLarge.lineHeight).isEqualTo(BVTypography.common.bodyLarge.lineHeight)
    }
}
