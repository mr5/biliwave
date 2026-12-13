package dev.frost819.newbv.app.data

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.user.Author
import dev.frost819.newbv.biliapi.entity.video.Dimension
import dev.frost819.newbv.biliapi.entity.video.RelatedVideo
import dev.frost819.newbv.biliapi.entity.video.UserActions
import dev.frost819.newbv.biliapi.entity.video.VideoDetail
import dev.frost819.newbv.biliapi.entity.video.VideoPage
import dev.frost819.newbv.biliapi.entity.video.season.Episode
import dev.frost819.newbv.biliapi.entity.video.season.SeasonDetail
import dev.frost819.newbv.biliapi.repositories.VideoDetailRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Date

/**
 * [VideoInfoRepository] 的单元测试。
 *
 * 验证 StateFlow 传播：视频列表、详情、相关视频、历史进度的更新与重置。
 */
class VideoInfoRepositoryTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var videoDetailRepository: VideoDetailRepository
    private lateinit var repository: VideoInfoRepository

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        videoDetailRepository = mockk()
        repository = VideoInfoRepository(videoDetailRepository)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun fakeVideoDetail(
        relatedVideos: List<RelatedVideo> = emptyList(),
        history: VideoDetail.History = VideoDetail.History(0, 0),
    ): VideoDetail =
        VideoDetail(
            bvid = "BV1xx",
            aid = 1L,
            cid = 10L,
            cover = "",
            title = "test",
            publishDate = Date(),
            description = "",
            stat = VideoDetail.Stat(0, 0, 0, 0, 0, 0, 0, 0),
            author = Author(0, "", ""),
            pages = emptyList(),
            ugcSeason = null,
            relatedVideos = relatedVideos,
            redirectToEp = false,
            epid = null,
            argueTip = null,
            tags = emptyList(),
            userActions = UserActions(),
            history = history,
        )

    private fun fakeRelatedVideo(aid: Long = 1L): RelatedVideo =
        RelatedVideo(
            aid = aid,
            cid = 10L,
            cover = "",
            title = "related",
            duration = 60,
            author = null,
            jumpToSeason = false,
            epid = null,
            view = 0,
            danmaku = 0,
        )

    // ── initial state ────────────────────────────────────────────────

    @Test
    fun `initial state has empty videoList`() {
        assertThat(repository.videoList.value).isEmpty()
    }

    @Test
    fun `initial state has null videoDetail`() {
        assertThat(repository.videoDetail.value).isNull()
    }

    @Test
    fun `initial state has empty relatedVideos`() {
        assertThat(repository.relatedVideos.value).isEmpty()
    }

    @Test
    fun `initial state has null videoSharedState`() {
        assertThat(repository.videoSharedState.value).isNull()
    }

    // ── updateVideoList ──────────────────────────────────────────────

    @Test
    fun `updateVideoList propagates to StateFlow`() =
        runTest(testDispatcher) {
            val items =
                listOf(
                    VideoListItem(aid = 1, cid = 10, title = "视频1"),
                    VideoListItem(aid = 2, cid = 20, title = "视频2"),
                )

            repository.updateVideoList(items)
            advanceUntilIdle()

            assertThat(repository.videoList.value).hasSize(2)
            assertThat(repository.videoList.value[0].title).isEqualTo("视频1")
        }

    @Test
    fun `videoList StateFlow emits on update`() =
        runTest(testDispatcher) {
            repository.videoList.test {
                assertThat(awaitItem()).isEmpty()

                val items = listOf(VideoListItem(aid = 1, cid = 10, title = "视频1"))
                repository.updateVideoList(items)
                advanceUntilIdle()

                val emitted = awaitItem()
                assertThat(emitted).hasSize(1)
                assertThat(emitted[0].aid).isEqualTo(1)
            }
        }

    // ── updateVideoDetail ────────────────────────────────────────────

    @Test
    fun `updateVideoDetail sets videoDetail`() =
        runTest(testDispatcher) {
            val detail = fakeVideoDetail()

            repository.updateVideoDetail(detail)
            advanceUntilIdle()

            assertThat(repository.videoDetail.value).isEqualTo(detail)
        }

    @Test
    fun `updateVideoDetail sets relatedVideos from detail`() =
        runTest(testDispatcher) {
            val related = listOf(fakeRelatedVideo(1), fakeRelatedVideo(2))
            val detail = fakeVideoDetail(relatedVideos = related)

            repository.updateVideoDetail(detail)
            advanceUntilIdle()

            assertThat(repository.relatedVideos.value).hasSize(2)
            assertThat(repository.relatedVideos.value[0].aid).isEqualTo(1)
        }

    @Test
    fun `updateVideoDetail sets lastPlayedCid and lastPlayedTime in sharedState`() =
        runTest(testDispatcher) {
            val detail = fakeVideoDetail(history = VideoDetail.History(progress = 300, lastPlayedCid = 999L))

            repository.updateVideoDetail(detail)
            advanceUntilIdle()

            val shared = repository.videoSharedState.value
            assertThat(shared?.lastPlayedCid).isEqualTo(999L)
            assertThat(shared?.lastPlayedTime).isEqualTo(300)
        }

    @Test
    fun `videoDetail StateFlow emits on updateVideoDetail`() =
        runTest(testDispatcher) {
            repository.videoDetail.test {
                assertThat(awaitItem()).isNull()

                val detail = fakeVideoDetail()
                repository.updateVideoDetail(detail)
                advanceUntilIdle()

                assertThat(awaitItem()).isEqualTo(detail)
            }
        }

    // ── loadVideoDetail ──────────────────────────────────────────────

    @Test
    fun `loadVideoDetail success updates all state`() =
        runTest(testDispatcher) {
            val related = listOf(fakeRelatedVideo(10))
            val detail = fakeVideoDetail(relatedVideos = related, history = VideoDetail.History(500, 50L))
            coEvery { videoDetailRepository.getVideoDetail(any(), any(), any()) } returns detail

            repository.loadVideoDetail(aid = 1L, preferApiType = ApiType.Web)
            advanceUntilIdle()

            assertThat(repository.videoDetail.value).isEqualTo(detail)
            assertThat(repository.relatedVideos.value).hasSize(1)
            assertThat(repository.videoSharedState.value?.lastPlayedCid).isEqualTo(50L)
            assertThat(repository.videoSharedState.value?.lastPlayedTime).isEqualTo(500)
        }

    @Test
    fun `loadVideoDetail preserves its original failure and leaves state unchanged`() =
        runTest(testDispatcher) {
            coEvery { videoDetailRepository.getVideoDetail(any(), any(), any()) } throws
                RuntimeException("network error")

            val error = runCatching { repository.loadVideoDetail(1L, ApiType.Web) }.exceptionOrNull()
            assertThat(error).hasMessageThat().isEqualTo("network error")
            assertThat(repository.videoDetail.value).isNull()
            assertThat(repository.relatedVideos.value).isEmpty()
        }

    @Test
    fun `loadVideoDetail uses ApiType Web by default`() =
        runTest(testDispatcher) {
            val detail = fakeVideoDetail()
            coEvery { videoDetailRepository.getVideoDetail(any(), any(), any()) } returns detail

            repository.loadVideoDetail(aid = 1L, preferApiType = ApiType.Web)
            advanceUntilIdle()

            coVerify { videoDetailRepository.getVideoDetail(1L, ApiType.Web, "") }
        }

    // ── updateUgcPages ───────────────────────────────────────────────

    @Test
    fun `page completion deduplicates aids and rejects a delayed replacement`() =
        runTest(testDispatcher) {
            val delayed = CompletableDeferred<List<VideoPage>>()
            val first = VideoPage(11, 1, "P1", 1, Dimension(16, 9))
            val pages = listOf(first, first.copy(cid = 12, index = 2))
            val item = VideoListItem(1, 11, title = "A")
            val known = VideoListItem(2, 21, title = "B", ugcPages = pages)
            repository.updateVideoList(listOf(item, item, known))
            coEvery { videoDetailRepository.getUgcPages(1, ApiType.Web) } coAnswers { delayed.await() }
            val pending = launch { repository.updateUgcPages(ApiType.Web) }
            runCurrent()
            repository.updateVideoList(listOf(known))
            delayed.complete(pages)
            pending.join()
            coVerify(exactly = 1) { videoDetailRepository.getUgcPages(any(), any()) }
            assertThat(repository.videoList.value).containsExactly(known)
        }

    @Test
    fun `updateUgcPages adds pages to videos with multiple pages`() =
        runTest(testDispatcher) {
            val items = listOf(VideoListItem(aid = 1, cid = 10, title = "视频1"))
            repository.updateVideoList(items)
            advanceUntilIdle()

            val pages =
                listOf(
                    VideoPage(cid = 10L, index = 1, title = "P1", duration = 60, dimension = Dimension(1920, 1080)),
                    VideoPage(cid = 20L, index = 2, title = "P2", duration = 120, dimension = Dimension(1920, 1080)),
                )
            coEvery { videoDetailRepository.getUgcPages(any(), any()) } returns pages

            repository.updateUgcPages(preferApiType = ApiType.Web)
            advanceUntilIdle()

            val updated = repository.videoList.value
            assertThat(updated[0].ugcPages).isNotNull()
            assertThat(updated[0].ugcPages).hasSize(2)
        }

    @Test
    fun `updateUgcPages does not modify single-page videos`() =
        runTest(testDispatcher) {
            val items = listOf(VideoListItem(aid = 1, cid = 10, title = "视频1"))
            repository.updateVideoList(items)
            advanceUntilIdle()

            val singlePage =
                listOf(
                    VideoPage(cid = 10L, index = 1, title = "P1", duration = 60, dimension = Dimension(1920, 1080)),
                )
            coEvery { videoDetailRepository.getUgcPages(any(), any()) } returns singlePage

            repository.updateUgcPages(preferApiType = ApiType.Web)
            advanceUntilIdle()

            assertThat(repository.videoList.value[0].ugcPages).isNull()
        }

    @Test
    fun `updateUgcPages failure leaves item unchanged`() =
        runTest(testDispatcher) {
            val items = listOf(VideoListItem(aid = 1, cid = 10, title = "视频1"))
            repository.updateVideoList(items)
            advanceUntilIdle()

            coEvery { videoDetailRepository.getUgcPages(any(), any()) } throws RuntimeException("error")

            repository.updateUgcPages(preferApiType = ApiType.Web)
            advanceUntilIdle()

            assertThat(repository.videoList.value[0].ugcPages).isNull()
            assertThat(repository.videoList.value[0].title).isEqualTo("视频1")
        }

    // ── updateHistory ────────────────────────────────────────────────

    @Test
    fun `updateHistory sets lastPlayedCid and lastPlayedTime in sharedState`() =
        runTest(testDispatcher) {
            repository.updateHistory(aid = 1L, progress = 600, lastPlayedCid = 200L)
            advanceUntilIdle()

            assertThat(repository.videoSharedState.value?.lastPlayedCid).isEqualTo(200L)
            assertThat(repository.videoSharedState.value?.lastPlayedTime).isEqualTo(600)
        }

    @Test
    fun `updateHistory with negative progress sets negative value`() =
        runTest(testDispatcher) {
            repository.updateHistory(aid = 1L, progress = -1, lastPlayedCid = 0L)
            advanceUntilIdle()

            assertThat(repository.videoSharedState.value?.lastPlayedTime).isEqualTo(-1)
        }

    @Test
    fun `videoSharedState emits lastPlayedCid on updateHistory`() =
        runTest(testDispatcher) {
            repository.videoSharedState.test {
                assertThat(awaitItem()).isNull()

                repository.updateHistory(aid = 1L, progress = 100, lastPlayedCid = 42L)
                advanceUntilIdle()

                val shared = awaitItem()
                assertThat(shared?.lastPlayedCid).isEqualTo(42L)
            }
        }

    @Test
    fun `late history from previous video cannot overwrite current detail identity or progress`() =
        runTest(testDispatcher) {
            val current = fakeVideoDetail(history = VideoDetail.History(lastPlayedCid = 10L, progress = 23))
            repository.updateVideoDetail(current)
            repository.updateHistory(aid = 99L, progress = 600, lastPlayedCid = 999L)
            assertThat(repository.videoSharedState.value?.aid).isEqualTo(current.aid)
            assertThat(repository.videoSharedState.value?.lastPlayedCid).isEqualTo(10L)
            assertThat(repository.videoSharedState.value?.lastPlayedTime).isEqualTo(23)
            repository.updateHistory(aid = current.aid, progress = 42, lastPlayedCid = 10L)
            assertThat(repository.videoSharedState.value?.lastPlayedTime).isEqualTo(42)
        }

    // ── reset ────────────────────────────────────────────────────────

    @Test
    fun `reset clears all state`() =
        runTest(testDispatcher) {
            val items = listOf(VideoListItem(aid = 1, cid = 10, title = "视频1"))
            repository.updateVideoList(items)
            repository.updateVideoDetail(fakeVideoDetail())
            repository.updateHistory(aid = 1L, progress = 100, lastPlayedCid = 50L)
            advanceUntilIdle()

            assertThat(repository.videoList.value).isNotEmpty()
            assertThat(repository.videoDetail.value).isNotNull()

            repository.reset()
            advanceUntilIdle()

            assertThat(repository.videoList.value).isEmpty()
            assertThat(repository.videoDetail.value).isNull()
            assertThat(repository.relatedVideos.value).isEmpty()
            assertThat(repository.videoSharedState.value).isNull()
        }

    @Test
    fun `known CID recommendation uses its real identity without another detail request`() =
        runTest(testDispatcher) {
            val related = fakeRelatedVideo(20).copy(cid = 222, cover = "known-cover")
            val result = repository.resolveRelatedPlayback(related, ApiType.Web)
            assertThat(result.target.aid).isEqualTo(20L)
            assertThat(result.target.cid).isEqualTo(222L)
            assertThat(result.target.cover).isEqualTo("known-cover")
            assertThat(result.queue).containsExactly(result.target)
            coVerify(exactly = 0) { videoDetailRepository.getVideoDetail(any(), any(), any()) }
            coVerify(exactly = 0) { videoDetailRepository.getPgcVideoDetail(any(), any(), any()) }
        }

    @Test
    fun `unknown CID recommendation resolves real first part without publishing into the active session`() =
        runTest(testDispatcher) {
            val current = fakeVideoDetail(listOf(fakeRelatedVideo(20)))
            val currentQueue = listOf(VideoListItem(1, 10, title = "当前"))
            repository.updateVideoDetail(current)
            repository.updateVideoList(currentQueue)
            val pages =
                listOf(
                    VideoPage(222, 1, "P1", 60, Dimension(1920, 1080)),
                    VideoPage(333, 2, "P2", 60, Dimension(1920, 1080)),
                )
            val target = fakeVideoDetail().copy(aid = 20, cid = 0, title = "真实推荐", cover = "real-cover", pages = pages)
            coEvery { videoDetailRepository.getVideoDetail(20, ApiType.App, "") } returns target
            val result = repository.resolveRelatedPlayback(fakeRelatedVideo(20).copy(cid = 0), ApiType.App)
            assertThat(
                result.target,
            ).isEqualTo(VideoListItem(20, 222, title = "真实推荐", cover = "real-cover", ugcPages = pages))
            assertThat(repository.videoDetail.value).isEqualTo(current)
            assertThat(repository.videoList.value).isEqualTo(currentQueue)
            assertThat(repository.videoSharedState.value?.aid).isEqualTo(1L)
            coVerify(exactly = 1) { videoDetailRepository.getVideoDetail(20, ApiType.App, "") }
        }

    @Test
    fun `PGC recommendation resolves the requested EP and preserves the real season queue`() =
        runTest(testDispatcher) {
            val detail =
                SeasonDetail(
                    title = "真实季",
                    styles = emptyList(),
                    cover = "season-cover",
                    description = "简介",
                    subType = 2,
                    seasonId = 91,
                    userStatus = SeasonDetail.UserStatus(false, false),
                    publish = SeasonDetail.Publish(true, ""),
                    newEpDesc = "",
                    episodes =
                        listOf(
                            Episode(51, 11, "BV11", 111, 51, "1", "第一集", "", 100, null),
                            Episode(52, 22, "BV22", 222, 52, "2", "第二集", "ep-cover", 100, null),
                        ),
                )
            coEvery { videoDetailRepository.getPgcVideoDetail(52, null, ApiType.Web) } returns detail
            val related = fakeRelatedVideo(0).copy(cid = 0, jumpToSeason = true, epid = 52)
            val result = repository.resolveRelatedPlayback(related, ApiType.Web)
            assertThat(
                result.target,
            ).isEqualTo(VideoListItem(22, 222, 52, 91, "第二集", cover = "ep-cover", pgcSubType = 2))
            assertThat(result.queue.map { it.epid }).containsExactly(51, 52).inOrder()
            assertThat(result.queue.first().cover).isEqualTo("season-cover")
            assertThat(result.queue.first().pgcSubType).isEqualTo(2)
            assertThat(repository.videoDetail.value).isNull()
            assertThat(repository.videoList.value).isEmpty()
            coVerify(exactly = 0) { videoDetailRepository.getVideoDetail(any(), any(), any()) }
            coEvery { videoDetailRepository.getVideoDetail(20, ApiType.Web, "") } returns
                fakeVideoDetail().copy(aid = 20, cid = 0, redirectToEp = true, epid = 52)
            val redirected = repository.resolveRelatedPlayback(fakeRelatedVideo(20).copy(cid = 0), ApiType.Web)
            assertThat(redirected).isEqualTo(result)
            coVerify(exactly = 2) { videoDetailRepository.getPgcVideoDetail(52, null, ApiType.Web) }
        }

    @Test
    fun `malformed or mismatched recommendation fails visibly instead of guessing a playback identity`() =
        runTest(testDispatcher) {
            val missingEp =
                runCatching {
                    repository.resolveRelatedPlayback(
                        fakeRelatedVideo().copy(jumpToSeason = true, epid = null),
                        ApiType.Web,
                    )
                }
            assertThat(missingEp.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
            coEvery { videoDetailRepository.getVideoDetail(20, ApiType.Web, "") } returns
                fakeVideoDetail().copy(aid = 30)
            val wrongAid =
                runCatching {
                    repository.resolveRelatedPlayback(fakeRelatedVideo(20).copy(cid = 0), ApiType.Web)
                }
            assertThat(wrongAid.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
            coEvery { videoDetailRepository.getVideoDetail(20, ApiType.Web, "") } returns
                fakeVideoDetail().copy(aid = 20, cid = 0)
            val noCid =
                runCatching {
                    repository.resolveRelatedPlayback(fakeRelatedVideo(20).copy(cid = 0), ApiType.Web)
                }
            assertThat(noCid.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
            assertThat(repository.videoList.value).isEmpty()
        }

    @Test
    fun `late UGC detail cannot overwrite a newer directly published detail`() =
        runTest(testDispatcher) {
            val delayed = CompletableDeferred<VideoDetail>()
            coEvery { videoDetailRepository.getVideoDetail(1, ApiType.Web, "") } coAnswers { delayed.await() }
            val oldRequest = launch { repository.loadVideoDetail(1, ApiType.Web) }
            runCurrent()
            val newer = fakeVideoDetail(listOf(fakeRelatedVideo(30))).copy(aid = 20, cid = 200)
            repository.updateVideoDetail(newer)
            delayed.complete(fakeVideoDetail(listOf(fakeRelatedVideo(2))))
            oldRequest.join()
            assertThat(repository.videoDetail.value).isEqualTo(newer)
            assertThat(repository.relatedVideos.value.map { it.aid }).containsExactly(30L)
            assertThat(repository.videoSharedState.value?.aid).isEqualTo(20L)
        }

    @Test
    fun `late UGC detail cannot repopulate course metadata after source switch`() =
        runTest(testDispatcher) {
            val delayed = CompletableDeferred<VideoDetail>()
            coEvery { videoDetailRepository.getVideoDetail(1, ApiType.Web, "") } coAnswers { delayed.await() }
            val oldRequest = launch { repository.loadVideoDetail(1, ApiType.Web) }
            runCurrent()
            val course = VideoListItem(20, 200, title = "课程", courseSeasonId = 61, courseEpisodeId = 790)
            repository.updateCourseVideoList(listOf(course))
            delayed.complete(fakeVideoDetail(listOf(fakeRelatedVideo(2))))
            oldRequest.join()
            assertThat(repository.videoDetail.value).isNull()
            assertThat(repository.relatedVideos.value).isEmpty()
            assertThat(repository.videoSharedState.value).isNull()
            assertThat(repository.videoList.value).containsExactly(course)
        }

    @Test
    fun `reset invalidates a previously started detail request`() =
        runTest(testDispatcher) {
            val delayed = CompletableDeferred<VideoDetail>()
            coEvery { videoDetailRepository.getVideoDetail(1, ApiType.Web, "") } coAnswers { delayed.await() }
            val oldRequest = launch { repository.loadVideoDetail(1, ApiType.Web) }
            runCurrent()
            repository.reset()
            delayed.complete(fakeVideoDetail(listOf(fakeRelatedVideo(2))))
            oldRequest.join()
            assertThat(repository.videoDetail.value).isNull()
            assertThat(repository.relatedVideos.value).isEmpty()
            assertThat(repository.videoSharedState.value).isNull()
        }

    @Test
    fun `statistics refresh updates counters without resetting acknowledged actions or history`() =
        runTest(testDispatcher) {
            val detail = fakeVideoDetail(history = VideoDetail.History(23, 10))
            repository.updateVideoDetail(detail)
            repository.updateVideoActionState(1L, liked = true, coined = true, favorited = true)
            val updated = detail.stat.copy(like = 21, coin = 10, favorite = 12)
            coEvery { videoDetailRepository.getVideoStatistics(1L) } returns updated
            repository.refreshVideoStatistics(1L)
            coVerify(exactly = 1) { videoDetailRepository.getVideoStatistics(1L) }
            assertThat(repository.videoDetail.value?.stat).isEqualTo(updated)
            val state = repository.videoSharedState.value!!
            assertThat(state.statistics).isEqualTo(updated)
            assertThat(state.liked && state.coined && state.favorited).isTrue()
            assertThat(state.lastPlayedTime).isEqualTo(23)
            repository.updateVideoActionState(1L, liked = false)
            assertThat(repository.videoSharedState.value?.statistics).isEqualTo(updated)
        }

    @Test
    fun `failed statistics refresh keeps successful action and original counters`() =
        runTest(testDispatcher) {
            val detail = fakeVideoDetail()
            repository.updateVideoDetail(detail)
            repository.updateVideoActionState(1L, liked = true)
            coEvery { videoDetailRepository.getVideoStatistics(1L) } throws IllegalStateException("offline")
            repository.refreshVideoStatistics(1L)
            assertThat(repository.videoDetail.value?.stat).isEqualTo(detail.stat)
            assertThat(repository.videoSharedState.value?.liked).isTrue()
        }

    @Test
    fun `out of order statistics never roll back latest request`() =
        runTest(testDispatcher) {
            val detail = fakeVideoDetail()
            repository.updateVideoDetail(detail)
            val delayed = CompletableDeferred<VideoDetail.Stat>()
            coEvery { videoDetailRepository.getVideoStatistics(1L) } coAnswers { delayed.await() }
            val first = launch { repository.refreshVideoStatistics(1L) }
            runCurrent()
            val latest = detail.stat.copy(like = 20)
            coEvery { videoDetailRepository.getVideoStatistics(1L) } returns latest
            repository.refreshVideoStatistics(1L)
            delayed.complete(detail.stat.copy(like = 10))
            first.join()
            assertThat(repository.videoDetail.value?.stat).isEqualTo(latest)
        }

    @Test
    fun `statistics cannot overwrite a video reopened after navigation`() =
        runTest(testDispatcher) {
            val detail = fakeVideoDetail()
            repository.updateVideoDetail(detail)
            val delayed = CompletableDeferred<VideoDetail.Stat>()
            coEvery { videoDetailRepository.getVideoStatistics(1L) } coAnswers { delayed.await() }
            val first = launch { repository.refreshVideoStatistics(1L) }
            runCurrent()
            repository.updateVideoDetail(detail.copy(aid = 2L))
            repository.updateVideoDetail(detail)
            delayed.complete(detail.stat.copy(like = 100))
            first.join()
            assertThat(repository.videoDetail.value?.stat).isEqualTo(detail.stat)
        }
}
