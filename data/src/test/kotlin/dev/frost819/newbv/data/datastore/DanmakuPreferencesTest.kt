package dev.frost819.newbv.data.datastore

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class DanmakuPreferencesTest {
    @Test
    fun `finite custom values survive and corrupt values use valid defaults`() {
        assertThat(DanmakuPreferences.scale(1.63f)).isEqualTo(1.63f)
        assertThat(DanmakuPreferences.scale(Float.NaN)).isEqualTo(1.75f)
        assertThat(DanmakuPreferences.opacity(Float.POSITIVE_INFINITY)).isEqualTo(0.7f)
        assertThat(DanmakuPreferences.area(Float.NEGATIVE_INFINITY)).isEqualTo(0.5f)
        assertThat(DanmakuPreferences.speed(Float.NaN)).isEqualTo(1f)
        assertThat(DanmakuPreferences.scale(10f)).isEqualTo(4f)
        assertThat(DanmakuPreferences.opacity(-1f)).isEqualTo(0f)
        assertThat(DanmakuPreferences.area(0f)).isEqualTo(0.1f)
        assertThat(DanmakuPreferences.speed(20f)).isEqualTo(5f)
    }

    @Test
    fun `blocking one fixed type removes All without losing the other real types`() {
        val filtered = DanmakuPreferences.withType(listOf(DanmakuType.All), DanmakuType.Top, false)
        assertThat(filtered).containsExactly(DanmakuType.Rolling, DanmakuType.Bottom)
        assertThat(DanmakuPreferences.withType(filtered, DanmakuType.Top, true))
            .containsExactlyElementsIn(DanmakuType.entries)
    }

    @Test
    fun `explicit empty filters and duplicate custom selection remain valid`() {
        assertThat(DanmakuPreferences.types(emptyList())).isEmpty()
        assertThat(DanmakuPreferences.types(listOf(DanmakuType.Top, DanmakuType.Top)))
            .containsExactly(DanmakuType.Top)
        assertThat(DanmakuPreferences.withType(DanmakuType.entries, DanmakuType.All, false)).isEmpty()
    }
}
