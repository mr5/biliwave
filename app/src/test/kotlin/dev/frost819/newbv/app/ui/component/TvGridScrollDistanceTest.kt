package dev.frost819.newbv.app.ui.component

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 定轴滚动保持正常卡片位置，同时容纳高卡片及超出视口的内容。 */
class TvGridScrollDistanceTest {
    @Test
    fun `ordinary cards keep the requested pivot`() {
        assertThat(tvGridScrollDistance(400f, 100f, 600f, 0.3f)).isWithin(0.001f).of(220f)
    }

    @Test
    fun `a card already at the pivot does not move`() {
        assertThat(tvGridScrollDistance(180f, 100f, 600f, 0.3f)).isWithin(0.001f).of(0f)
    }

    @Test
    fun `tall cards move above the pivot to keep the bottom visible`() {
        assertThat(tvGridScrollDistance(300f, 500f, 600f, 0.3f)).isWithin(0.001f).of(200f)
    }

    @Test
    fun `an item filling the viewport aligns to its top`() {
        assertThat(tvGridScrollDistance(120f, 600f, 600f, 0.3f)).isWithin(0.001f).of(120f)
    }

    @Test
    fun `an oversized item aligns to the top instead of hiding its heading`() {
        assertThat(tvGridScrollDistance(120f, 800f, 600f, 0.3f)).isWithin(0.001f).of(120f)
    }

    @Test
    fun `scrolling back up produces the correct negative distance`() {
        assertThat(tvGridScrollDistance(20f, 100f, 600f, 0.3f)).isWithin(0.001f).of(-160f)
    }

    @Test
    fun `invalid pivot fractions stay inside the viewport`() {
        assertThat(tvGridScrollDistance(200f, 100f, 600f, -1f)).isWithin(0.001f).of(200f)
        assertThat(tvGridScrollDistance(200f, 100f, 600f, 2f)).isWithin(0.001f).of(-300f)
    }
}
