package dev.frost819.newbv.app.ui.component

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 验证单调时钟窗口、回顶重置及旧页面失效后的首次返回。 */
class DoublePressExitStateTest {
    @Test
    fun `first press never exits even when monotonic clock starts at zero`() {
        val state = DoublePressExitState(3000)
        assertThat(state.press(0)).isFalse()
        assertThat(state.press(1)).isTrue()
    }

    @Test
    fun `expired window starts a fresh pair`() {
        val state = DoublePressExitState(3000)
        assertThat(state.press(10)).isFalse()
        assertThat(state.press(3010)).isFalse()
        assertThat(state.press(3011)).isTrue()
    }

    @Test
    fun `scroll or page reset discards previously armed exit`() {
        val state = DoublePressExitState(3000)
        assertThat(state.press(10)).isFalse()
        state.reset()
        assertThat(state.press(20)).isFalse()
        assertThat(state.press(21)).isTrue()
    }

    @Test
    fun `exit consumes the pair and backwards time starts fresh`() {
        val state = DoublePressExitState(3000)
        assertThat(state.press(10)).isFalse()
        assertThat(state.press(5)).isFalse()
        assertThat(state.press(6)).isTrue()
        assertThat(state.press(7)).isFalse()
    }

    @Test
    fun `latest page identity invalidates timer without waiting for composition`() {
        val state = DoublePressExitState(3000)
        state.updateContext("old-page")
        assertThat(state.press(10)).isFalse()
        state.updateContext("new-page")
        assertThat(state.press(11)).isFalse()
        state.updateContext("new-page")
        assertThat(state.press(12)).isTrue()
    }
}
