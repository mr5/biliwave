package dev.frost819.newbv.app.ui.screen.detail

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.util.Locale

/** 粉丝文案使用真实长整型统计，缺资料与真实零值保持不同。 */
class DetailAuthorSubtitleTest {
    @Test
    fun `unknown and invalid counts show the generic author role`() {
        assertThat(detailAuthorSubtitle(null, Locale.CHINA)).isEqualTo("UP 主")
        assertThat(detailAuthorSubtitle(-1, Locale.CHINA)).isEqualTo("UP 主")
    }

    @Test
    fun `real zero and small counts are not treated as unknown`() {
        assertThat(detailAuthorSubtitle(0, Locale.CHINA)).isEqualTo("0粉丝")
        assertThat(detailAuthorSubtitle(1234, Locale.CHINA)).isEqualTo("1234粉丝")
    }

    @Test
    fun `large counts use the server value without narrowing to Int or copying reference numbers`() {
        assertThat(detailAuthorSubtitle(5_026_000, Locale.CHINA)).isEqualTo("502.6万粉丝")
        assertThat(detailAuthorSubtitle(3_000_000_000, Locale.CHINA)).isEqualTo("300000.0万粉丝")
    }
}
