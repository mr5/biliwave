package dev.frost819.newbv.player

import android.media.MediaDrm
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.WidevineInit
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

@Suppress("DEPRECATION")
class WidevineTracksTest {
    @Test
    fun reportsOnlyKnownDeviceLevelsAndReleasesTheInstance() {
        val drm = mockk<MediaDrm>(relaxed = true)
        for ((property, expected) in mapOf("L1" to 1, "L2" to 2, "L3" to 3, "unknown" to 0)) {
            every { drm.getPropertyString("securityLevel") } returns property
            assertThat(readWidevineLevel { drm }).isEqualTo(expected)
        }
        every { drm.getPropertyString("securityLevel") } throws IllegalStateException()
        assertThat(readWidevineLevel { drm }).isEqualTo(0)
        verify(exactly = 5) { drm.release() }
        assertThat(readWidevineLevel { throw IllegalStateException() }).isEqualTo(0)
    }

    @Test
    fun clearAndIndependentlyEncryptedTracksStayDistinct() {
        val video = WidevineInit.from("video")
        val audio = WidevineInit.from("audio")
        assertThat(WidevineTracks.from(null, null)).isNull()
        assertThat(WidevineTracks.from(video, null)).isEqualTo(WidevineTracks(video, null))
        assertThat(WidevineTracks.from(null, audio)).isEqualTo(WidevineTracks(null, audio))
        assertThat(WidevineTracks.from(video, audio)).isEqualTo(WidevineTracks(video, audio))
    }
}
