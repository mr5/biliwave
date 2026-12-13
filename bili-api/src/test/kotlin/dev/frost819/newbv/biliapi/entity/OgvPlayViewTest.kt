package dev.frost819.newbv.biliapi.entity

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.http.entity.video.OgvPlayView
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class OgvPlayViewTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun parse(
        info: String,
        protectedMovie: Boolean = true,
    ) = json.decodeFromString<OgvPlayView>("""{"arc":{"is_drm":$protectedMovie},"video_info":{$info}}""").playData()

    @Test
    fun separateTrackMetadataAndBackups() {
        val data =
            parse(
                """
                "drm_type":"widevine","drm_tech_type":2,
                "dash":{
                  "video":[{"id":112,"codecid":7,"base_url":"v","backup_url":["v2"],"widevine_pssh":"v-init"}],
                  "audio":[{"id":30280,"base_url":"a","widevine_pssh":"a-init"}]
                }
                """.trimIndent(),
            )
        assertThat(
            data.dashVideos
                .single()
                .widevine
                ?.encoded,
        ).isEqualTo("v-init")
        assertThat(
            data.dashAudios
                .single()
                .widevine
                ?.encoded,
        ).isEqualTo("a-init")
        assertThat(data.dashVideos.single().backUrl).containsExactly("v2")
        assertThat(data.toString()).doesNotContain("v-init")
        assertThat(data.needPay).isFalse()
    }

    @Test
    fun unencryptedPreviewForProtectedMovie() {
        val data = parse(""""quality":32,"is_preview":1,"durl":[{"url":"sample","backup_url":["other"]}]""")
        assertThat(data.needPay).isTrue()
        assertThat(data.dashVideos.single().widevine).isNull()
        assertThat(data.dashVideos.single().backUrl).containsExactly("other")
        assertThat(data.dashAudios).isEmpty()
    }

    @Test
    fun unprotectedMovieKeepsHighQualityAndOptionalAudio() {
        val data =
            parse(
                """
                "dash":{
                  "video":[{"id":120,"base_url":"video","codecs":"hev1","width":3840,"height":2160}],
                  "audio":[{"id":30280,"base_url":"audio"}],
                  "dolby":{"audio":[{"id":30250,"base_url":"dolby"}]},
                  "flac":{"audio":{"id":30251,"base_url":"flac"}}
                }
                """.trimIndent(),
                protectedMovie = false,
            )
        assertThat(data.dashVideos.single().widevine).isNull()
        assertThat(data.dashVideos.single().quality).isEqualTo(120)
        assertThat(data.dolby?.baseUrl).isEqualTo("dolby")
        assertThat(data.flac?.baseUrl).isEqualTo("flac")
        assertThat(data.needPay).isFalse()
    }

    @Test
    fun protectedMovieNeverFallsBackToClearPlayback() {
        assertThrows<IllegalStateException> { parse(""""drm_type":"fairplay","durl":[{"url":"sample"}]""") }
        assertThrows<IllegalStateException> { parse(""""dash":{"video":[{"id":80,"base_url":"v"}]}""") }
        assertThrows<IllegalStateException> { parse(""""durl":[{"url":"v"}]""") }
        assertThrows<IllegalStateException> { parse("") }
    }
}
