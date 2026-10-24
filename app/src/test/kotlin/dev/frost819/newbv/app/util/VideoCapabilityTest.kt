package dev.frost819.newbv.app.util

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.DashVideo
import dev.frost819.newbv.biliapi.entity.PlayData
import dev.frost819.newbv.data.datastore.Resolution
import dev.frost819.newbv.data.datastore.VideoCodec
import org.junit.jupiter.api.Test

/** 原方向能力判断回归：模拟横屏 4K 可解、竖向高度受限的电视编解码器。 */
class VideoCapabilityTest {
    private fun profile(
        width: Int,
        height: Int,
        frameRate: Float? = 30f,
    ) = VideoDecodeProfile(VideoCodec.HEVC, width, height, frameRate, "hev1.1.6.L153.90")

    private fun supportsTvSize(profile: VideoDecodeProfile): Boolean =
        supportsNativeVideoSize(
            profile = profile,
            widthAlignment = 16,
            heightAlignment = 16,
            isSizeSupported = { width, height -> width <= 4096 && height <= 2304 },
            areSizeAndRateSupported = { width, height, rate -> width <= 4096 && height <= 2304 && rate <= 60 },
        )

    @Test
    fun `portrait 4k is rejected while landscape 4k and portrait 1080 remain supported`() {
        listOf(30f, 60f).forEach { rate ->
            assertThat(supportsTvSize(profile(2160, 3840, rate))).isFalse()
            assertThat(supportsTvSize(profile(3840, 2160, rate))).isTrue()
            assertThat(supportsTvSize(profile(1080, 1920, rate))).isTrue()
        }
    }

    @Test
    fun `highest available skips portrait 4k rejected by native caps but retains landscape 4k`() {
        fun track(
            quality: Int,
            width: Int,
            height: Int,
        ) = DashVideo(
            quality = quality,
            baseUrl = "https://example.com/$quality.m4s",
            bandwidth = 1_000_000,
            codecId = 12,
            width = width,
            height = height,
            frameRate = "30",
            backUrl = emptyList(),
            codecs = "hev1.1.6.L153.90",
        )
        val capability =
            object : VideoCapabilityProvider {
                override fun isDecodable(profile: VideoDecodeProfile): Boolean =
                    combineVideoCapabilityChecks(media3 = { true }, native = { supportsTvSize(profile) })
            }

        fun pick(
            width: Int,
            height: Int,
        ) = pickDecodableProfile(
            data =
                PlayData(
                    dashVideos = listOf(track(120, width, height), track(80, 1080, 1920)),
                    dashAudios = emptyList(),
                    codec = emptyMap(),
                ),
            requestedQualityId = Resolution.HighestAvailable.code,
            preferredCodec = VideoCodec.HEVC,
            capabilityProvider = capability,
        )

        assertThat(pick(2160, 3840)).isEqualTo(PlaybackCandidate(80, VideoCodec.HEVC))
        assertThat(pick(3840, 2160)).isEqualTo(PlaybackCandidate(120, VideoCodec.HEVC))
    }

    @Test
    fun `size rejection is not washed out by a vendor rate query that would throw`() {
        var queriedRate = false
        val supported =
            supportsNativeVideoSize(
                profile = profile(2160, 3840),
                widthAlignment = 16,
                heightAlignment = 16,
                isSizeSupported = { _, height -> height <= 2304 },
                areSizeAndRateSupported = { _, _, _ ->
                    queriedRate = true
                    error("vendor rate query rejects out of range size")
                },
            )

        assertThat(supported).isFalse()
        assertThat(queriedRate).isFalse()
    }

    @Test
    fun `alignment pads each axis independently and never swaps portrait dimensions`() {
        val checkedSizes = mutableListOf<Pair<Int, Int>>()
        var checkedRate = 0.0
        assertThat(
            supportsNativeVideoSize(
                profile = profile(1079, 1919, 30.01f),
                widthAlignment = 16,
                heightAlignment = 32,
                isSizeSupported = { width, height -> checkedSizes.add(width to height) },
                areSizeAndRateSupported = { width, height, rate ->
                    checkedSizes.add(width to height)
                    checkedRate = rate
                    true
                },
            ),
        ).isTrue()
        assertThat(checkedSizes).containsExactly(1088 to 1920, 1088 to 1920).inOrder()
        assertThat(checkedRate).isEqualTo(30.0)
    }

    @Test
    fun `supported size with unsupported frame rate is rejected`() {
        assertThat(supportsTvSize(profile(3840, 2160, 120f))).isFalse()
    }

    @Test
    fun `unknown frame rate still rejects unsupported size without consulting rate query`() {
        listOf(null, 0f, -1f, Float.NaN, Float.POSITIVE_INFINITY).forEach { rate ->
            assertThat(supportsTvSize(profile(2160, 3840, rate))).isFalse()
            assertThat(
                supportsNativeVideoSize(
                    profile = profile(1080, 1920, rate),
                    widthAlignment = 16,
                    heightAlignment = 16,
                    isSizeSupported = { _, _ -> true },
                    areSizeAndRateSupported = { _, _, _ -> error("unknown rate must not be queried") },
                ),
            ).isTrue()
        }
    }

    @Test
    fun `unknown dimensions preserve existing policy without calling native capability APIs`() {
        listOf(0 to 1920, 1080 to 0, -1 to -1).forEach { (width, height) ->
            assertThat(
                supportsNativeVideoSize(
                    profile = profile(width, height),
                    widthAlignment = 16,
                    heightAlignment = 16,
                    isSizeSupported = { _, _ -> error("unknown size must not be queried") },
                    areSizeAndRateSupported = { _, _, _ -> error("unknown size must not be queried") },
                ),
            ).isTrue()
        }
    }

    @Test
    fun `dimension alignment cannot overflow into an accepted negative size`() {
        assertThat(supportsTvSize(profile(Int.MAX_VALUE, 2160))).isFalse()
    }

    @Test
    fun `media3 assumed support cannot override a native size rejection`() {
        assertThat(combineVideoCapabilityChecks(media3 = { true }, native = { false })).isFalse()
    }

    @Test
    fun `either known rejection wins over the other capability query failing`() {
        assertThat(combineVideoCapabilityChecks(media3 = { false }, native = { error("unavailable") })).isFalse()
        assertThat(combineVideoCapabilityChecks(media3 = { error("unavailable") }, native = { false })).isFalse()
    }

    @Test
    fun `missing capability information retains fail open behavior`() {
        assertThat(combineVideoCapabilityChecks(media3 = { true }, native = { error("unavailable") })).isTrue()
        assertThat(combineVideoCapabilityChecks(media3 = { error("unavailable") }, native = { true })).isTrue()
    }
}
