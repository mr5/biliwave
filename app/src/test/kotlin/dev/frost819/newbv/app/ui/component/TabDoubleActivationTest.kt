package dev.frost819.newbv.app.ui.component

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 两次独立确认的窗口、标签隔离及离焦复位，避免刷新被单击/连按误触。 */
class TabDoubleActivationTest {
    @Test
    fun `single activation never refreshes and the matching second activation does`() {
        val gate = TabDoubleActivation<String>(300)
        assertThat(gate.activate("推荐", 100)).isFalse()
        assertThat(gate.activate("推荐", 300)).isTrue()
    }

    @Test
    fun `different tabs do not form a double activation`() {
        val gate = TabDoubleActivation<String>(300)
        assertThat(gate.activate("推荐", 100)).isFalse()
        assertThat(gate.activate("热门", 150)).isFalse()
        assertThat(gate.activate("热门", 200)).isTrue()
    }

    @Test
    fun `slow activations restart the window and the system timeout boundary is inclusive`() {
        val gate = TabDoubleActivation<String>(300)
        assertThat(gate.activate("推荐", 100)).isFalse()
        assertThat(gate.activate("推荐", 401)).isFalse()
        assertThat(gate.activate("推荐", 701)).isTrue()
    }

    @Test
    fun `refresh consumes the pair so a third activation does not refresh again`() {
        val gate = TabDoubleActivation<String>(300)
        assertThat(gate.activate("推荐", 100)).isFalse()
        assertThat(gate.activate("推荐", 150)).isTrue()
        assertThat(gate.activate("推荐", 200)).isFalse()
        assertThat(gate.activate("推荐", 250)).isTrue()
    }

    @Test
    fun `leaving focus discards a previous activation`() {
        val gate = TabDoubleActivation<String>(300)
        gate.activate("推荐", 100)
        gate.reset()
        assertThat(gate.activate("推荐", 150)).isFalse()
    }

    @Test
    fun `backwards time cannot complete a pair`() {
        val gate = TabDoubleActivation<String>(300)
        gate.activate("推荐", 200)
        assertThat(gate.activate("推荐", 100)).isFalse()
        assertThat(gate.activate("推荐", 150)).isTrue()
    }
}
