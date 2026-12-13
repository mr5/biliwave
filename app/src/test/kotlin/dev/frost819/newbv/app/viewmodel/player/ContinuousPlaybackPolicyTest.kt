package dev.frost819.newbv.app.viewmodel.player

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.app.ui.state.player.PlaybackSource
import dev.frost819.newbv.app.ui.state.player.PlayerUiState
import dev.frost819.newbv.biliapi.entity.video.Dimension
import dev.frost819.newbv.biliapi.entity.video.VideoPage
import org.junit.jupiter.api.Test

/** 真实目录定位和三来源开关的纯业务回归，不依赖播放器 / Android。 */
class ContinuousPlaybackPolicyTest {
    @Test
    fun `empty queue unknown video and first item have no predecessor`() {
        val state = PlayerUiState(aid = 1, cid = 11)
        val queue = listOf(VideoListItem(1, 11, title = "A"), VideoListItem(2, 22, title = "B"))
        assertThat(findNeighborPlayback(state, emptyList(), 1)).isNull()
        assertThat(findNeighborPlayback(state, queue, -1)).isNull()
        assertThat(findNeighborPlayback(state.copy(aid = 99, cid = 99), queue, 1)).isNull()
        assertThat(findNeighborPlayback(state.copy(aid = 2, cid = 22), queue, -1)?.video?.aid).isEqualTo(1L)
    }

    @Test
    fun `all eight switch combinations independently allow exactly their own source`() {
        (0..7).forEach { mask ->
            val options = ContinuousPlaybackOptions(mask and 1 != 0, mask and 2 != 0, mask and 4 != 0)
            assertThat(options.allows(ContinuousPlaybackKind.Episode)).isEqualTo(mask and 1 != 0)
            assertThat(options.allows(ContinuousPlaybackKind.Collection)).isEqualTo(mask and 2 != 0)
            assertThat(options.allows(ContinuousPlaybackKind.Recommendation)).isEqualTo(mask and 4 != 0)
        }
    }

    @Test
    fun `flattened same aid parts locate exact cid and do not repeat first part`() {
        val queue = listOf(item(1, 11), item(1, 12), item(1, 13))
        val state = PlayerUiState(aid = 1, cid = 12)
        assertThat(findNeighborPlayback(state, queue, 1)?.video?.cid).isEqualTo(13L)
        assertThat(findNeighborPlayback(state, queue, -1)?.video?.cid).isEqualTo(11L)
        assertThat(findNeighborPlayback(state, queue, 1)?.kind).isEqualTo(ContinuousPlaybackKind.Episode)
    }

    @Test
    fun `nested parent parts run before next collection video and last part transitions by collection switch kind`() {
        val parent = item(1, 11).copy(ugcPages = listOf(page(11), page(12), page(13)))
        val queue = listOf(parent, item(2, 21))
        val middle = findNeighborPlayback(PlayerUiState(aid = 1, cid = 12), queue, 1)
        assertThat(middle?.video?.cid).isEqualTo(13L)
        assertThat(middle?.kind).isEqualTo(ContinuousPlaybackKind.Episode)
        val last = findNeighborPlayback(PlayerUiState(aid = 1, cid = 13), queue, 1)
        assertThat(last?.video?.aid).isEqualTo(2L)
        assertThat(last?.kind).isEqualTo(ContinuousPlaybackKind.Collection)
        assertThat(findNeighborPlayback(PlayerUiState(aid = 2, cid = 21), queue, -1)?.video?.cid).isEqualTo(13L)
    }

    @Test
    fun `last queue item has no phantom successor and disabled episode does not jump to later collection item`() {
        val queue = listOf(item(1, 11), item(1, 12), item(2, 21))
        val next = findNeighborPlayback(PlayerUiState(aid = 1, cid = 11), queue, 1)
        val options = ContinuousPlaybackOptions(false, true, false)
        assertThat(next?.kind).isEqualTo(ContinuousPlaybackKind.Episode)
        assertThat(options.allows(requireNotNull(next).kind)).isFalse()
        assertThat(findNeighborPlayback(PlayerUiState(aid = 2, cid = 21), queue, 1)).isNull()
    }

    @Test
    fun `pgc episodes with different aid remain episodes and preserve real ep and season`() {
        val queue = listOf(item(10, 100).copy(epid = 501, seasonId = 7), item(20, 200).copy(epid = 502, seasonId = 7))
        val state = PlayerUiState(aid = 10, cid = 100, epid = 501, seasonId = 7, playbackSource = PlaybackSource.Pgc)
        val next = findNeighborPlayback(state, queue, 1)
        assertThat(next?.kind).isEqualTo(ContinuousPlaybackKind.Episode)
        assertThat(next?.video?.epid).isEqualTo(502)
        assertThat(next?.video?.seasonId).isEqualTo(7)
    }

    @Test
    fun `pgc current ep identity resolves duplicate aid and does not cross unrelated season`() {
        val queue =
            listOf(
                item(10, 100).copy(epid = 501, seasonId = 7),
                item(10, 200).copy(epid = 502, seasonId = 7),
                item(20, 300).copy(epid = 601, seasonId = 8),
            )
        val state = PlayerUiState(aid = 10, cid = 200, epid = 502, seasonId = 7, playbackSource = PlaybackSource.Pgc)
        assertThat(findNeighborPlayback(state, queue, -1)?.video?.epid).isEqualTo(501)
        assertThat(findNeighborPlayback(state, queue, 1)).isNull()
    }

    @Test
    fun `course ep identity wins over duplicate aid and never crosses course or ugc boundaries`() {
        val queue =
            listOf(
                item(10, 100).copy(courseSeasonId = 7, courseEpisodeId = 701),
                item(10, 200).copy(courseSeasonId = 7, courseEpisodeId = 702),
                item(20, 300).copy(courseSeasonId = 8, courseEpisodeId = 801),
                item(30, 400),
            )
        val state =
            PlayerUiState(
                aid = 10,
                cid = 200,
                playbackSource = PlaybackSource.Course,
                courseSeasonId = 7,
                courseEpisodeId = 702,
            )
        assertThat(findNeighborPlayback(state, queue, -1)?.video?.courseEpisodeId).isEqualTo(701L)
        assertThat(findNeighborPlayback(state, queue, 1)).isNull()
    }

    @Test
    fun `automatic path refuses unknown part location while manual unique-parent fallback is retained`() {
        val queue = listOf(item(1, 11), item(2, 21))
        val state = PlayerUiState(aid = 1, cid = 99)
        assertThat(findNeighborPlayback(state, queue, 1, allowParentFallback = false)).isNull()
        assertThat(findNeighborPlayback(state, queue, 1)?.video?.aid).isEqualTo(2L)
    }

    @Test
    fun `resource identity distinguishes ugc cid pgc ep and course ep for old asynchronous work`() {
        val original = PlayerUiState(aid = 1, cid = 11)
        assertThat(original.resourceIdentity()).isNotEqualTo(original.copy(cid = 12).resourceIdentity())
        assertThat(original.resourceIdentity()).isNotEqualTo(original.copy(epid = 20).resourceIdentity())
        assertThat(
            original
                .copy(
                    playbackSource = PlaybackSource.Course,
                    courseSeasonId = 1,
                    courseEpisodeId = 2,
                ).resourceIdentity(),
        ).isNotEqualTo(
            original
                .copy(
                    playbackSource = PlaybackSource.Course,
                    courseSeasonId = 1,
                    courseEpisodeId = 3,
                ).resourceIdentity(),
        )
    }

    private fun item(
        aid: Long,
        cid: Long,
    ) = VideoListItem(aid, cid, title = "$aid-$cid")

    private fun page(cid: Long) = VideoPage(cid, cid.toInt(), "P$cid", 1, Dimension(1920, 1080))
}
