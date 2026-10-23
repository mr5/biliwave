package dev.frost819.newbv.core.theme

import androidx.compose.ui.text.font.FontWeight
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 视频卡片的文字层级与胶囊导航的紧凑排版约束。 */
class TypographyTest {
    @Test
    fun `video title is stronger and larger than creator metadata`() {
        assertThat(BVTypography.videoTitle.fontWeight).isEqualTo(FontWeight.SemiBold)
        assertThat(BVTypography.videoCreator.fontWeight).isEqualTo(FontWeight.Normal)
        assertThat(BVTypography.videoTitle.fontSize.value).isGreaterThan(BVTypography.videoCreator.fontSize.value)
        assertThat(BVTypography.videoTitle.lineHeight.value).isAtLeast(BVTypography.videoTitle.fontSize.value)
        assertThat(BVTypography.videoCreator.lineHeight.value).isAtLeast(BVTypography.videoCreator.fontSize.value)
    }

    @Test
    fun `navigation and cover statistics use compact semibold text`() {
        assertThat(BVTypography.navigation.fontWeight).isEqualTo(FontWeight.SemiBold)
        assertThat(BVTypography.videoStats.fontWeight).isEqualTo(FontWeight.SemiBold)
        assertThat(BVTypography.navigation.lineHeight.value).isLessThan(26f)
        assertThat(BVTypography.videoStats.fontSize.value).isAtLeast(BVTypography.videoCreator.fontSize.value)
    }
}
