package dev.frost819.newbv.app.ui.screen.detail

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.user.Author
import dev.frost819.newbv.biliapi.entity.video.Dimension
import dev.frost819.newbv.biliapi.entity.video.UserActions
import dev.frost819.newbv.biliapi.entity.video.VideoDetail
import dev.frost819.newbv.biliapi.entity.video.VideoPage
import org.junit.jupiter.api.Test
import java.util.Date

/** 覆盖单 P 历史时间、完成标记及 CID 归属，避免显示其他分 P 的历史。 */
class DetailPlaybackHistoryTest {
    private val page = VideoPage(2L, 1, "完整视频", 600, Dimension(1920, 1080))

    private fun detail(
        cid: Long = 2L,
        pages: List<VideoPage> = listOf(page),
    ) = VideoDetail(
        bvid = "BVfixture",
        aid = 1L,
        cid = cid,
        cover = "",
        title = "视频",
        publishDate = Date(0),
        description = "",
        stat = VideoDetail.Stat(0, 0, 0, 0, 0, 0, 0, 0),
        author = Author(1L, "作者", ""),
        pages = pages,
        ugcSeason = null,
        relatedVideos = emptyList(),
        redirectToEp = false,
        epid = null,
        argueTip = null,
        tags = emptyList(),
        userActions = UserActions(),
        history = VideoDetail.History(0, 0),
    )

    @Test
    fun `foreign history CID cannot route a new video with the previous videos page`() {
        assertThat(resolveDetailPlaybackCid(detail(), 27399621235L)).isEqualTo(2L)
        assertThat(resolveDetailPlaybackCid(detail(cid = 999L), 27399621235L)).isEqualTo(2L)
    }

    @Test
    fun `valid history resumes its actual part while missing pages retain only current default CID`() {
        val multi = detail(pages = listOf(page, page.copy(cid = 3L, index = 2)))
        assertThat(resolveDetailPlaybackCid(multi, 3L)).isEqualTo(3L)
        assertThat(resolveDetailPlaybackCid(detail(pages = emptyList()), 999L)).isEqualTo(2L)
        assertThat(resolveDetailPlaybackCid(detail(cid = 0L, pages = emptyList()), 999L)).isEqualTo(0L)
    }

    @Test
    fun `matching progress is formatted from seconds`() {
        assertThat(singlePartHistoryLabel(listOf(page), 2L, 125)).isEqualTo("上次看到 02:05")
        assertThat(singlePartHistoryLabel(listOf(page), 2L, 3_725)).isEqualTo("上次看到 01:02:05")
    }

    @Test
    fun `completed history keeps the finished marker rather than a negative time`() {
        assertThat(singlePartHistoryLabel(listOf(page), 2L, -1)).isEqualTo("已看完")
    }

    @Test
    fun `zero progress and another cid do not display a history label`() {
        assertThat(singlePartHistoryLabel(listOf(page), 2L, 0)).isNull()
        assertThat(singlePartHistoryLabel(listOf(page), 3L, 125)).isNull()
        assertThat(singlePartHistoryLabel(listOf(page), 0L, -1)).isNull()
    }

    @Test
    fun `multi part and missing pages keep history in the existing part list`() {
        assertThat(singlePartHistoryLabel(emptyList(), 2L, 125)).isNull()
        assertThat(singlePartHistoryLabel(listOf(page, page.copy(cid = 3L)), 2L, 125)).isNull()
    }
}
