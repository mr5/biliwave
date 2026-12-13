package dev.frost819.newbv.app.ui.state.player

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class PlayerUiStateTest {
    @Test
    fun `isPgc is false when epid is null`() {
        assertThat(PlayerUiState(epid = null).isPgc).isFalse()
    }

    @Test
    fun `isPgc is false when epid is zero`() {
        assertThat(PlayerUiState(epid = 0).isPgc).isFalse()
    }

    @Test
    fun `isPgc is true when epid is positive`() {
        assertThat(PlayerUiState(epid = 12345).isPgc).isTrue()
    }

    @Test
    fun `invalid episode and course ids do not route to PGC`() {
        assertThat(PlayerUiState(epid = -1).isPgc).isFalse()
        assertThat(PlayerUiState(epid = 1, playbackSource = PlaybackSource.Course).isPgc).isFalse()
    }
}
