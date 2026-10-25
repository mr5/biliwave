package dev.frost819.newbv.app.ui.navigation

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.component.videocard.isPgc
import dev.frost819.newbv.biliapi.entity.user.Author
import dev.frost819.newbv.biliapi.entity.video.RelatedVideo
import dev.frost819.newbv.biliapi.http.util.toSmartDate
import org.junit.jupiter.api.Test

/**
 * [VideoCardData.isPgc] 与 [VideoCardData.fromRelatedVideo] 的单元测试。
 */
class VideoCardDataTest {
    @Test
    fun `isPgc is true only for positive epid`() {
        assertThat(videoCard(epid = null).isPgc).isFalse()
        assertThat(videoCard(epid = 0).isPgc).isFalse()
        assertThat(videoCard(epid = 123).isPgc).isTrue()
    }

    @Test
    fun `fromRelatedVideo keeps epid only when jumpToSeason`() {
        val pgc = VideoCardData.fromRelatedVideo(related(epid = 123, jumpToSeason = true))
        assertThat(pgc.epid).isEqualTo(123)
        assertThat(pgc.isPgc).isTrue()

        val ugc = VideoCardData.fromRelatedVideo(related(epid = 123, jumpToSeason = false))
        assertThat(ugc.epid).isNull()
        assertThat(ugc.cid).isEqualTo(999L)
    }

    @Test
    fun `existing video card calls keep avatar optional`() {
        assertThat(videoCard(epid = null).upAvatar).isNull()
    }

    @Test
    fun `related video preserves a real creator avatar`() {
        val source =
            related(epid = null, jumpToSeason = false).copy(
                author = Author(mid = 1L, name = "UP", face = "https://example.com/avatar.png"),
            )

        assertThat(VideoCardData.fromRelatedVideo(source).upAvatar).isEqualTo("https://example.com/avatar.png")
    }

    @Test
    fun `related video without creator avatar falls back gracefully`() {
        val source = related(epid = null, jumpToSeason = false).copy(author = Author(1L, "UP", ""))

        assertThat(VideoCardData.fromRelatedVideo(source).upAvatar).isNull()
    }

    @Test
    fun `related publication date reaches card and missing date stays absent`() {
        val source = related(epid = null, jumpToSeason = false)
        val timestamp = 1761907200L

        assertThat(VideoCardData.fromRelatedVideo(source.copy(pubdate = timestamp)).pubTime)
            .isEqualTo(timestamp.toSmartDate())
        assertThat(VideoCardData.fromRelatedVideo(source).pubTime).isNull()
    }

    private fun videoCard(epid: Int?): VideoCardData =
        VideoCardData(
            avid = 1L,
            title = "t",
            cover = "",
            upName = "",
            epid = epid,
        )

    private fun related(
        epid: Int?,
        jumpToSeason: Boolean,
    ): RelatedVideo =
        RelatedVideo(
            aid = 1L,
            cid = 999L,
            cover = "",
            title = "t",
            duration = 0,
            author = null,
            jumpToSeason = jumpToSeason,
            epid = epid,
            view = 0,
            danmaku = 0,
        )
}
