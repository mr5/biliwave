package dev.frost819.newbv.app.util

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.DashAudio
import dev.frost819.newbv.biliapi.entity.DashVideo
import dev.frost819.newbv.biliapi.entity.PlayData
import dev.frost819.newbv.data.datastore.VideoCodec
import org.junit.jupiter.api.Test

/** 真正按轨道帧率过滤；已知帧率边界、分数、未知 / 试看及编码元数据同步回归。 */
class FrameRateFilterTest {
    private fun track(
        rate: String,
        quality: Int = 80,
        codecId: Int = 7,
        codec: String = "avc1.640028",
    ) = DashVideo(
        quality,
        "https://test/$quality-$codecId-$rate",
        1_000_000,
        codecId,
        1920,
        1080,
        rate,
        emptyList(),
        codec,
    )

    private fun data(vararg tracks: DashVideo) = PlayData(tracks.toList(), emptyList())

    @Test
    fun decimalAndFractionFrameRatesAreParsedWithoutRoundingClassBoundaries() {
        assertThat(parseFrameRate("60")).isEqualTo(60.0)
        assertThat(parseFrameRate(" 29.97 ")).isEqualTo(29.97)
        assertThat(parseFrameRate(" 60000 / 1001 ")).isWithin(0.00001).of(59.94005994)
        assertThat(parseFrameRate("30000/1001")).isWithin(0.00001).of(29.97002997)
    }

    @Test
    fun invalidOrMissingFrameRateIsUnknownAndRetained() {
        val invalid = listOf("", "unknown", "NaN", "Infinity", "0", "-30", "30/0", "0/1", "-30/-1", "30/1/2")
        invalid.forEach {
            assertThat(parseFrameRate(it)).isNull()
            assertThat(FrameRateFilter(above30 = true).accepts(it)).isTrue()
        }
    }

    @Test
    fun disabledFiltersKeepTheExactOriginalDataAndAllCodecMetadata() {
        val source = data(track("120"), track("")).copy(codec = mapOf(80 to listOf("avc1", "hev1")))
        assertThat(FrameRateFilter().applyTo(source)).isSameInstanceAs(source)
    }

    @Test
    fun aboveSixtyKeepsSixtyAndFractionalSixtyButRemovesOnlyHigherRates() {
        val rates = listOf("30", "60", "60000/1001", "60.001", "120")
        val filtered = FrameRateFilter(above60 = true).applyTo(data(*rates.map { track(it) }.toTypedArray()))
        assertThat(filtered.dashVideos.map { it.frameRate }).containsExactly("30", "60", "60000/1001").inOrder()
    }

    @Test
    fun aboveThirtyTakesPriorityAndKeepsThirtyAndFractionalThirty() {
        val rates = listOf("24", "30", "30000/1001", "30.001", "60")
        val filtered =
            FrameRateFilter(
                above60 = true,
                above30 = true,
            ).applyTo(data(*rates.map { track(it) }.toTypedArray()))
        assertThat(filtered.dashVideos.map { it.frameRate }).containsExactly("24", "30", "30000/1001").inOrder()
    }

    @Test
    fun unknownDurlPreviewSurvivesWithAudioPermissionAndLegacyCodecMetadata() {
        val preview = track("", codecId = 80, codec = "").copy(width = 0, height = 0)
        val audio = DashAudio("audio", 64_000, 30216, emptyList())
        val source = data(preview).copy(dashAudios = listOf(audio), needPay = true, codec = mapOf(80 to listOf("avc1")))
        val filtered = FrameRateFilter(above30 = true).applyTo(source)
        assertThat(filtered.dashVideos).containsExactly(preview)
        assertThat(filtered.dashAudios).containsExactly(audio)
        assertThat(filtered.needPay).isTrue()
        assertThat(filtered.codec).isEqualTo(source.codec)
    }

    @Test
    fun removedTracksCannotRemainAsQualityOrCodecMenuOptions() {
        val retained = track("30", codecId = 12, codec = "hev1.1.6.L120.90")
        val source =
            data(track("90"), retained, track("120", quality = 120)).copy(
                codec = mapOf(80 to listOf("avc1.640028", "hev1.1.6.L120.90"), 120 to listOf("avc1.640034")),
            )
        val filtered = FrameRateFilter(above30 = true).applyTo(source)
        assertThat(filtered.dashVideos).containsExactly(retained)
        assertThat(filtered.codec.keys).containsExactly(80)
        assertThat(collectCodecs(filtered, 80)).containsExactly(VideoCodec.HEVC)
        assertThat(collectCodecs(filtered, 120)).isEmpty()
    }

    @Test
    fun allKnownTracksCanBeFilteredWithoutChangingAudioOrFakingAnotherVideo() {
        val source = data(track("90"), track("120", quality = 120)).copy(needPay = true)
        val filtered = FrameRateFilter(above60 = true).applyTo(source)
        assertThat(filtered.dashVideos).isEmpty()
        assertThat(filtered.codec).isEmpty()
        assertThat(filtered.needPay).isTrue()
    }
}
