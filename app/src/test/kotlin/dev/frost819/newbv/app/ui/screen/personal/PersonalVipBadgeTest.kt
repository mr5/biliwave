package dev.frost819.newbv.app.ui.screen.personal

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.data.AccountUiState
import org.junit.jupiter.api.Test

/** 验证紧凑徽章只改年度会员显示文字，不改账户原始权益信息。 */
class PersonalVipBadgeTest {
    @Test
    fun `annual vip displays compact label while account data stays intact`() {
        val account = AccountUiState(vipLabel = "年度大会员")

        assertThat(personalVipBadgeLabel(account.vipLabel.orEmpty())).isEqualTo("大会员")
        assertThat(account.vipLabel).isEqualTo("年度大会员")
    }

    @Test
    fun `other and unavailable labels remain unchanged`() {
        assertThat(personalVipBadgeLabel("大会员")).isEqualTo("大会员")
        assertThat(personalVipBadgeLabel("十年大会员")).isEqualTo("十年大会员")
        assertThat(personalVipBadgeLabel("")).isEmpty()
    }
}
