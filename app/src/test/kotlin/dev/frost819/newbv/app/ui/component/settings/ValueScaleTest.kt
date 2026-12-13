package dev.frost819.newbv.app.ui.component.settings

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class ValueScaleTest {
    @Test
    fun `ticks round trip and accelerate within bounds`() {
        for (scale in ValueScale.entries) {
            for (tick in scale.ticks) assertThat(scale.tick(scale.value(tick))).isEqualTo(tick)
            assertThat(scale.move(scale.ticks.first, -1, 10)).isEqualTo(scale.ticks.first)
            assertThat(scale.move(scale.ticks.last, 1, 10)).isEqualTo(scale.ticks.last)
        }
        assertThat(ValueScale.Opacity.move(70, 1, 5)).isEqualTo(75)
        assertThat(ValueScale.Opacity.label(0.7f + 0.01f + 0.01f + 0.01f)).isEqualTo("73%")
        assertThat(ValueScale.Font.tick(1.7499999f)).isEqualTo(175)
        assertThat(ValueScale.Speed.label(1.1f)).isEqualTo("1.1×")
    }
}
