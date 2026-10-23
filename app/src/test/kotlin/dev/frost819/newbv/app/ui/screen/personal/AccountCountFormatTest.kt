package dev.frost819.newbv.app.ui.screen.personal

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 验证真实账户计数格式与未加载、错误数据的占位。 */
class AccountCountFormatTest {
    @Test
    fun `real counts use grouped integers and zero remains zero`() {
        assertThat(formatAccountCount(1828f)).isEqualTo("1,828")
        assertThat(formatAccountCount(130)).isEqualTo("130")
        assertThat(formatAccountCount(0)).isEqualTo("0")
        assertThat(formatAccountCount(1828.5f)).isEqualTo("1,828")
    }

    @Test
    fun `missing or invalid API data shows ellipsis rather than invented zero`() {
        assertThat(formatAccountCount(null)).isEqualTo("…")
        assertThat(formatAccountCount(-1)).isEqualTo("…")
        assertThat(formatAccountCount(Float.NaN)).isEqualTo("…")
    }
}
