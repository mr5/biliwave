package dev.frost819.newbv.app.ui.screen.detail

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.video.Dimension
import dev.frost819.newbv.biliapi.entity.video.VideoPage
import org.junit.jupiter.api.Test

/** 覆盖单 P 历史时间、完成标记及 CID 归属，避免显示其他分 P 的历史。 */
class DetailPlaybackHistoryTest {
    private val page = VideoPage(2L, 1, "完整视频", 600, Dimension(1920, 1080))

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
