package dev.frost819.newbv.app.viewmodel.player

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.data.VideoInfoRepository
import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.biliapi.entity.video.RelatedVideo
import dev.frost819.newbv.biliapi.entity.video.VideoDetail
import dev.frost819.newbv.biliapi.repositories.VideoDetailRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class VideoListViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var videoInfoRepository: VideoInfoRepository
    private lateinit var videoDetailRepository: VideoDetailRepository
    private lateinit var viewModel: VideoListViewModel

    private val sampleVideoList =
        listOf(
            VideoListItem(aid = 100, cid = 1001, title = "第一集"),
            VideoListItem(aid = 200, cid = 2001, title = "第二集"),
            VideoListItem(aid = 300, cid = 3001, title = "第三集"),
        )

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        videoDetailRepository = mockk()
        videoInfoRepository = VideoInfoRepository(videoDetailRepository)
        viewModel = VideoListViewModel(videoInfoRepository)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state is empty`() {
        val state = viewModel.videoListState.value
        assertThat(state.videoList).isEmpty()
        assertThat(state.relatedFor(1)).isEmpty()
    }

    @Test
    fun `videoListState syncs when repository updates`() =
        runTest(testDispatcher) {
            videoInfoRepository.updateVideoList(sampleVideoList)
            advanceUntilIdle()

            val state = viewModel.videoListState.value
            assertThat(state.videoList).hasSize(3)
            assertThat(state.videoList[0].title).isEqualTo("第一集")
        }

    @Test
    fun `related results follow the playing aid and accept empty updates`() =
        runTest(testDispatcher) {
            val related = mockk<RelatedVideo>()

            fun publish(
                id: Long,
                videos: List<RelatedVideo>,
            ) {
                val detail = mockk<VideoDetail>(relaxed = true)
                every { detail.aid } returns id
                every { detail.relatedVideos } returns videos
                videoInfoRepository.updateVideoDetail(detail)
                advanceUntilIdle()
            }

            publish(10, listOf(related))
            assertThat(viewModel.videoListState.value.relatedFor(10)).containsExactly(related)
            assertThat(viewModel.videoListState.value.relatedFor(20)).isEmpty()
            publish(20, emptyList())
            assertThat(viewModel.videoListState.value.relatedFor(10)).isEmpty()
            publish(30, listOf(related))
            assertThat(viewModel.videoListState.value.relatedFor(30)).containsExactly(related)
            publish(30, emptyList())
            assertThat(viewModel.videoListState.value.relatedFor(30)).isEmpty()
        }

    @Test
    fun `empty video list clears the old queue`() =
        runTest(testDispatcher) {
            videoInfoRepository.updateVideoList(sampleVideoList)
            advanceUntilIdle()
            videoInfoRepository.updateVideoList(emptyList())
            advanceUntilIdle()
            assertThat(viewModel.videoListState.value.videoList).isEmpty()
        }
}
