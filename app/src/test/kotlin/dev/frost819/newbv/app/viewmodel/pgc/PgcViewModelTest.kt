package dev.frost819.newbv.app.viewmodel.pgc

import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.CarouselData
import dev.frost819.newbv.biliapi.entity.pgc.PgcFeedData
import dev.frost819.newbv.biliapi.entity.pgc.PgcItem
import dev.frost819.newbv.biliapi.entity.pgc.PgcType
import dev.frost819.newbv.biliapi.http.SeasonIndexType
import dev.frost819.newbv.biliapi.repositories.PgcRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException

/**
 * [PgcViewModel] 的单元测试。
 *
 * 验证分区数据加载、轮播图加载、切换分区、刷新、超时/错误处理。
 * 使用 MockK mock [PgcRepository]，用 answers + callCount 区分多次调用。
 */
class PgcViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private lateinit var pgcRepository: PgcRepository
    private lateinit var viewModel: PgcViewModel

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        pgcRepository = mockk()
    }

    @AfterEach
    fun tearDown() {
        if (::viewModel.isInitialized) viewModel.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    private fun fakePgcItem(seasonId: Int) =
        PgcItem(
            cover = "https://example.com/cover$seasonId.jpg",
            title = "番剧 $seasonId",
            subTitle = "副标题 $seasonId",
            seasonId = seasonId,
            episodeId = seasonId * 100,
            seasonType = SeasonIndexType.Anime,
            rating = "9.0",
        )

    private fun fakeFeedData(
        items: List<PgcItem>,
        hasNext: Boolean,
        cursor: Int,
    ) = PgcFeedData(
        hasNext = hasNext,
        cursor = cursor,
        items = items,
    )

    private fun fakeCarouselData() =
        CarouselData(
            items =
                listOf(
                    CarouselData.CarouselItem(
                        cover = "https://example.com/banner.jpg",
                        title = "轮播标题",
                        seasonId = 1,
                        episodeId = 100,
                    ),
                ),
        )

    @Test
    fun emptyFirstPageFetchesOnlyOneExtraPage() =
        runTest(testDispatcher) {
            val rank = PgcFeedData.FeedRank("", "电影榜", "", listOf(fakePgcItem(1)))
            coEvery { pgcRepository.getCarousel(any()) } returns fakeCarouselData()
            coEvery { pgcRepository.getFeed(any(), 0) } returns
                fakeFeedData(emptyList(), hasNext = true, cursor = 1)
            coEvery { pgcRepository.getFeed(any(), 1) } returns
                fakeFeedData(emptyList(), hasNext = true, cursor = 2).copy(ranks = listOf(rank))
            viewModel = PgcViewModel(pgcRepository)
            advanceUntilIdle()
            coVerify(exactly = 2) { pgcRepository.getFeed(any(), any()) }
            assertThat(viewModel.uiState.value.ranks).containsExactly(rank)
            assertThat(viewModel.uiState.value.hasMore).isTrue()
            assertThat(viewModel.uiState.value.loading).isFalse()
        }

    @Test
    fun `init loads first page with carousel`() =
        runTest(testDispatcher) {
            val items = listOf(fakePgcItem(1), fakePgcItem(2))
            coEvery { pgcRepository.getFeed(any(), any()) } returns
                fakeFeedData(items, hasNext = true, cursor = 1)
            coEvery { pgcRepository.getCarousel(any()) } returns fakeCarouselData()
            viewModel = PgcViewModel(pgcRepository)

            advanceUntilIdle()

            assertThat(viewModel.uiState.value.items).hasSize(2)
            assertThat(viewModel.uiState.value.loading).isFalse()
            assertThat(viewModel.uiState.value.hasMore).isTrue()
            assertThat(viewModel.uiState.value.error).isFalse()
            assertThat(viewModel.uiState.value.carouselItems).hasSize(1)
            assertThat(viewModel.uiState.value.carouselLoading).isFalse()
        }

    @Test
    fun `cinema anime cinema switches request separate feeds and carousels without reusing anime items`() =
        runTest(testDispatcher) {
            coEvery { pgcRepository.getFeed(PgcType.Anime, 0) } returns
                fakeFeedData(listOf(fakePgcItem(1)), hasNext = false, cursor = 1)
            coEvery { pgcRepository.getFeed(PgcType.Movie, 0) } returns
                fakeFeedData(listOf(fakePgcItem(100)), hasNext = false, cursor = 1)
            coEvery { pgcRepository.getCarousel(any()) } answers {
                fakeCarouselData().copy(
                    items = fakeCarouselData().items.map { it.copy(title = firstArg<PgcType>().name) },
                )
            }
            viewModel = PgcViewModel(pgcRepository)
            advanceUntilIdle()

            listOf(PgcType.Movie, PgcType.Anime, PgcType.Movie).forEach { type ->
                viewModel.switchType(type)
                advanceUntilIdle()
                assertThat(viewModel.uiState.value.type).isEqualTo(type)
                assertThat(
                    viewModel.uiState.value.items
                        .map { it.seasonId },
                ).containsExactly(if (type == PgcType.Movie) 100 else 1)
                assertThat(
                    viewModel.uiState.value.carouselItems
                        .map { it.title },
                ).containsExactly(type.name)
            }
            coVerify(exactly = 2) { pgcRepository.getFeed(PgcType.Movie, 0) }
            coVerify(exactly = 2) { pgcRepository.getFeed(PgcType.Anime, 0) }
            coVerify(exactly = 2) { pgcRepository.getCarousel(PgcType.Movie) }
            coVerify(exactly = 2) { pgcRepository.getCarousel(PgcType.Anime) }
        }

    @Test
    fun `loadMore appends items and stops when hasNext is false`() =
        runTest(testDispatcher) {
            var callCount = 0
            coEvery { pgcRepository.getFeed(any(), any()) } answers {
                callCount++
                if (callCount == 1) {
                    fakeFeedData(listOf(fakePgcItem(1), fakePgcItem(2)), hasNext = true, cursor = 1)
                } else {
                    fakeFeedData(listOf(fakePgcItem(3), fakePgcItem(4)), hasNext = false, cursor = 2)
                }
            }
            coEvery { pgcRepository.getCarousel(any()) } returns fakeCarouselData()
            viewModel = PgcViewModel(pgcRepository)

            advanceUntilIdle()
            viewModel.loadMore()
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.items).hasSize(4)
            assertThat(viewModel.uiState.value.hasMore).isFalse()
        }

    @Test
    fun `switchType clears and loads new region`() =
        runTest(testDispatcher) {
            coEvery {
                pgcRepository.getFeed(PgcType.Anime, any())
            } returns fakeFeedData(listOf(fakePgcItem(1)), hasNext = true, cursor = 1)
            coEvery {
                pgcRepository.getFeed(PgcType.Movie, any())
            } returns fakeFeedData(listOf(fakePgcItem(100)), hasNext = false, cursor = 1)
            coEvery { pgcRepository.getCarousel(any()) } returns fakeCarouselData()
            viewModel = PgcViewModel(pgcRepository)

            advanceUntilIdle()
            viewModel.switchType(PgcType.Movie)
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.items).hasSize(1)
            assertThat(
                viewModel.uiState.value.items[0]
                    .seasonId,
            ).isEqualTo(100)
            assertThat(viewModel.uiState.value.hasMore).isFalse()
        }

    @Test
    fun `error sets error flag and preserves existing items`() =
        runTest(testDispatcher) {
            var callCount = 0
            coEvery { pgcRepository.getFeed(any(), any()) } answers {
                callCount++
                if (callCount == 1) {
                    fakeFeedData(listOf(fakePgcItem(1)), hasNext = true, cursor = 1)
                } else {
                    throw IOException("network error")
                }
            }
            coEvery { pgcRepository.getCarousel(any()) } returns fakeCarouselData()
            viewModel = PgcViewModel(pgcRepository)

            advanceUntilIdle()
            assertThat(viewModel.uiState.value.items).hasSize(1)

            viewModel.loadMore()
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.items).hasSize(1)
            assertThat(viewModel.uiState.value.error).isTrue()
            assertThat(viewModel.uiState.value.loading).isFalse()
        }

    @Test
    fun `refresh clears items and reloads`() =
        runTest(testDispatcher) {
            var callCount = 0
            coEvery { pgcRepository.getFeed(any(), any()) } answers {
                callCount++
                if (callCount == 1) {
                    fakeFeedData(listOf(fakePgcItem(1)), hasNext = true, cursor = 1)
                } else {
                    fakeFeedData(listOf(fakePgcItem(99)), hasNext = false, cursor = 1)
                }
            }
            coEvery { pgcRepository.getCarousel(any()) } returns fakeCarouselData()
            viewModel = PgcViewModel(pgcRepository)

            advanceUntilIdle()
            assertThat(viewModel.uiState.value.items).hasSize(1)
            assertThat(
                viewModel.uiState.value.items[0]
                    .seasonId,
            ).isEqualTo(1)

            viewModel.refresh()
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.items).hasSize(1)
            assertThat(
                viewModel.uiState.value.items[0]
                    .seasonId,
            ).isEqualTo(99)
        }

    @Test
    fun `loadMore is no-op when hasMore is false`() =
        runTest(testDispatcher) {
            var callCount = 0
            coEvery { pgcRepository.getFeed(any(), any()) } answers {
                callCount++
                fakeFeedData(listOf(fakePgcItem(callCount)), hasNext = false, cursor = 1)
            }
            coEvery { pgcRepository.getCarousel(any()) } returns fakeCarouselData()
            viewModel = PgcViewModel(pgcRepository)

            advanceUntilIdle()
            assertThat(viewModel.uiState.value.items).hasSize(1)
            assertThat(viewModel.uiState.value.hasMore).isFalse()

            viewModel.loadMore()
            advanceUntilIdle()

            assertThat(callCount).isEqualTo(1)
            assertThat(viewModel.uiState.value.items).hasSize(1)
        }

    @Test
    fun `carousel load failure does not block feed`() =
        runTest(testDispatcher) {
            coEvery { pgcRepository.getFeed(any(), any()) } returns
                fakeFeedData(listOf(fakePgcItem(1)), hasNext = true, cursor = 1)
            coEvery { pgcRepository.getCarousel(any()) } throws IOException("carousel error")
            viewModel = PgcViewModel(pgcRepository)

            advanceUntilIdle()

            assertThat(viewModel.uiState.value.items).hasSize(1)
            assertThat(viewModel.uiState.value.carouselItems).isEmpty()
            assertThat(viewModel.uiState.value.carouselLoading).isFalse()
        }

    @Test
    fun `switchType to same type with existing items is no-op`() =
        runTest(testDispatcher) {
            coEvery { pgcRepository.getFeed(any(), any()) } returns
                fakeFeedData(listOf(fakePgcItem(1)), hasNext = true, cursor = 1)
            coEvery { pgcRepository.getCarousel(any()) } returns fakeCarouselData()
            viewModel = PgcViewModel(pgcRepository)
            advanceUntilIdle()

            viewModel.switchType(PgcType.Anime)
            advanceUntilIdle()

            coVerify(exactly = 1) { pgcRepository.getFeed(any(), any()) }
        }

    @Test
    fun `init error on first load sets error with empty items`() =
        runTest(testDispatcher) {
            coEvery { pgcRepository.getFeed(any(), any()) } throws IOException("init error")
            coEvery { pgcRepository.getCarousel(any()) } returns fakeCarouselData()
            viewModel = PgcViewModel(pgcRepository)
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.items).isEmpty()
            assertThat(viewModel.uiState.value.error).isTrue()
            assertThat(viewModel.uiState.value.loading).isFalse()
        }

    @Test
    fun `refresh reloads carousel and feed`() =
        runTest(testDispatcher) {
            var feedCallCount = 0
            coEvery { pgcRepository.getFeed(any(), any()) } answers {
                feedCallCount++
                if (feedCallCount == 1) {
                    fakeFeedData(listOf(fakePgcItem(1)), hasNext = true, cursor = 1)
                } else {
                    fakeFeedData(listOf(fakePgcItem(99)), hasNext = false, cursor = 1)
                }
            }
            var carouselCallCount = 0
            coEvery { pgcRepository.getCarousel(any()) } answers {
                carouselCallCount++
                fakeCarouselData()
            }
            viewModel = PgcViewModel(pgcRepository)
            advanceUntilIdle()

            viewModel.refresh()
            advanceUntilIdle()

            assertThat(feedCallCount).isEqualTo(2)
            assertThat(carouselCallCount).isAtLeast(2)
            assertThat(
                viewModel.uiState.value.items[0]
                    .seasonId,
            ).isEqualTo(99)
        }

    @Test
    fun `loadMore appends to existing items`() =
        runTest(testDispatcher) {
            var callCount = 0
            coEvery { pgcRepository.getFeed(any(), any()) } answers {
                callCount++
                if (callCount == 1) {
                    fakeFeedData(listOf(fakePgcItem(1), fakePgcItem(2)), hasNext = true, cursor = 1)
                } else {
                    fakeFeedData(listOf(fakePgcItem(3)), hasNext = false, cursor = 2)
                }
            }
            coEvery { pgcRepository.getCarousel(any()) } returns fakeCarouselData()
            viewModel = PgcViewModel(pgcRepository)
            advanceUntilIdle()

            viewModel.loadMore()
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.items).hasSize(3)
            assertThat(
                viewModel.uiState.value.items[2]
                    .seasonId,
            ).isEqualTo(3)
        }

    @Test
    fun `carousel success sets carousel items`() =
        runTest(testDispatcher) {
            coEvery { pgcRepository.getFeed(any(), any()) } returns
                fakeFeedData(listOf(fakePgcItem(1)), hasNext = true, cursor = 1)
            val carouselData =
                CarouselData(
                    items =
                        listOf(
                            CarouselData.CarouselItem(cover = "c1", title = "B1", seasonId = 10, episodeId = 100),
                            CarouselData.CarouselItem(cover = "c2", title = "B2", seasonId = 20, episodeId = 200),
                        ),
                )
            coEvery { pgcRepository.getCarousel(any()) } returns carouselData
            viewModel = PgcViewModel(pgcRepository)
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.carouselItems).hasSize(2)
            assertThat(
                viewModel.uiState.value.carouselItems[0]
                    .title,
            ).isEqualTo("B1")
        }

    @Test
    fun `late old region feed and carousel cannot replace new region`() =
        runTest(testDispatcher) {
            val release = CompletableDeferred<Unit>()
            coEvery { pgcRepository.getFeed(PgcType.Anime, any()) } coAnswers {
                withContext(NonCancellable) { release.await() }
                fakeFeedData(listOf(fakePgcItem(1)), hasNext = true, cursor = 99)
            }
            coEvery { pgcRepository.getFeed(PgcType.Movie, any()) } returns
                fakeFeedData(listOf(fakePgcItem(2)), hasNext = false, cursor = 2)
            coEvery { pgcRepository.getCarousel(PgcType.Anime) } coAnswers {
                withContext(NonCancellable) { release.await() }
                fakeCarouselData()
            }
            coEvery { pgcRepository.getCarousel(PgcType.Movie) } returns CarouselData(emptyList())
            viewModel = PgcViewModel(pgcRepository)
            runCurrent()
            viewModel.switchType(PgcType.Movie)
            runCurrent()
            release.complete(Unit)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.type).isEqualTo(PgcType.Movie)
            assertThat(
                viewModel.uiState.value.items
                    .map { it.seasonId },
            ).containsExactly(2)
            assertThat(viewModel.uiState.value.carouselItems).isEmpty()
            assertThat(viewModel.uiState.value.loading).isFalse()
            assertThat(viewModel.uiState.value.carouselLoading).isFalse()
        }

    @Test
    fun `feed rank groups survive later page without ranks and refresh clears them`() =
        runTest(testDispatcher) {
            val rank = PgcFeedData.FeedRank("cover", "真实榜单", "副标题", listOf(fakePgcItem(3)))
            coEvery { pgcRepository.getFeed(any(), 0) } returns
                PgcFeedData(true, 1, listOf(fakePgcItem(1)), listOf(rank))
            coEvery { pgcRepository.getFeed(any(), 1) } returns
                PgcFeedData(false, 2, listOf(fakePgcItem(2)))
            coEvery { pgcRepository.getCarousel(any()) } returns fakeCarouselData()
            viewModel = PgcViewModel(pgcRepository)
            advanceUntilIdle()
            viewModel.loadMore()
            viewModel.loadMore()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.ranks).containsExactly(rank)
            coVerify(exactly = 1) { pgcRepository.getFeed(any(), 1) }
            coEvery { pgcRepository.getFeed(any(), 0) } returns PgcFeedData(false, 1)
            viewModel.refresh()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.ranks).isEmpty()
        }

    @Test
    fun `rank pagination merges new ids and updates same id while empty page retains previous groups`() =
        runTest(testDispatcher) {
            val rankA = PgcFeedData.FeedRank("a", "榜A", "", listOf(fakePgcItem(10)), rankId = 101)
            val rankB = PgcFeedData.FeedRank("b", "榜B", "", listOf(fakePgcItem(20)), rankId = 202)
            val updatedA = rankA.copy(items = listOf(fakePgcItem(11)))
            coEvery { pgcRepository.getCarousel(any()) } returns fakeCarouselData()
            coEvery { pgcRepository.getFeed(any(), 0) } returns PgcFeedData(true, 1, ranks = listOf(rankA))
            coEvery { pgcRepository.getFeed(any(), 1) } returns PgcFeedData(true, 2, ranks = listOf(rankB))
            coEvery { pgcRepository.getFeed(any(), 2) } returns PgcFeedData(true, 3)
            coEvery { pgcRepository.getFeed(any(), 3) } returns PgcFeedData(false, 4, ranks = listOf(updatedA))
            viewModel = PgcViewModel(pgcRepository)
            advanceUntilIdle()
            viewModel.loadMore()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.ranks).containsExactly(rankA, rankB).inOrder()
            viewModel.loadMore()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.ranks).containsExactly(rankA, rankB).inOrder()
            viewModel.loadMore()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.ranks).containsExactly(updatedA, rankB).inOrder()
        }

    @Test
    fun `same region preserves successfully loaded rank-only and empty feed while explicit refresh reloads`() =
        runTest(testDispatcher) {
            val rank = PgcFeedData.FeedRank("cover", "真实榜单", "", listOf(fakePgcItem(1)), rankId = 1)
            coEvery { pgcRepository.getCarousel(any()) } returns fakeCarouselData()
            coEvery { pgcRepository.getFeed(any(), 0) } returns PgcFeedData(false, 1, ranks = listOf(rank))
            viewModel = PgcViewModel(pgcRepository)
            advanceUntilIdle()
            viewModel.switchType(PgcType.Anime)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.ranks).containsExactly(rank)
            coVerify(exactly = 1) { pgcRepository.getFeed(any(), 0) }
            coEvery { pgcRepository.getFeed(any(), 0) } returns PgcFeedData(false, 1)
            viewModel.refresh()
            advanceUntilIdle()
            viewModel.switchType(PgcType.Anime)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.items).isEmpty()
            assertThat(viewModel.uiState.value.ranks).isEmpty()
            assertThat(viewModel.uiState.value.hasMore).isFalse()
            coVerify(exactly = 2) { pgcRepository.getFeed(any(), 0) }
        }

    @Test
    fun `user PGC refresh awaits carousel and reports its failure despite successful feed`() =
        runTest(testDispatcher) {
            coEvery { pgcRepository.getFeed(any(), any()) } returns fakeFeedData(emptyList(), false, 1)
            coEvery { pgcRepository.getCarousel(any()) } returns CarouselData(emptyList())
            viewModel = PgcViewModel(pgcRepository)
            advanceUntilIdle()
            val carousel = CompletableDeferred<CarouselData>()
            coEvery { pgcRepository.getCarousel(PgcType.Movie) } coAnswers { carousel.await() }
            coEvery { pgcRepository.getFeed(PgcType.Movie, 0) } returns
                fakeFeedData(listOf(fakePgcItem(100)), false, 1)
            val refresh = async { viewModel.refreshForUser(PgcType.Movie) }
            runCurrent()
            assertThat(refresh.isCompleted).isFalse()
            assertThat(
                viewModel.uiState.value.items
                    .map { it.seasonId },
            ).containsExactly(100)
            carousel.completeExceptionally(IOException("carousel offline"))
            assertThat(refresh.await()).isFalse()
            assertThat(viewModel.uiState.value.type).isEqualTo(PgcType.Movie)
            assertThat(viewModel.uiState.value.loading).isFalse()
            assertThat(viewModel.uiState.value.carouselLoading).isFalse()
        }

    @Test
    fun `user PGC refresh treats both empty responses as real success`() =
        runTest(testDispatcher) {
            coEvery { pgcRepository.getFeed(any(), any()) } returns fakeFeedData(emptyList(), false, 1)
            coEvery { pgcRepository.getCarousel(any()) } returns CarouselData(emptyList())
            viewModel = PgcViewModel(pgcRepository)
            advanceUntilIdle()
            assertThat(viewModel.refreshForUser(PgcType.Movie)).isTrue()
            assertThat(viewModel.uiState.value.type).isEqualTo(PgcType.Movie)
            assertThat(viewModel.uiState.value.items).isEmpty()
            coVerify(exactly = 1) { pgcRepository.getFeed(PgcType.Movie, 0) }
            coVerify(exactly = 1) { pgcRepository.getCarousel(PgcType.Movie) }
        }

    @Test
    fun `cancelled user PGC refresh cancels both requests and clears current loading`() =
        runTest(testDispatcher) {
            coEvery { pgcRepository.getFeed(any(), any()) } returns fakeFeedData(emptyList(), false, 1)
            coEvery { pgcRepository.getCarousel(any()) } returns CarouselData(emptyList())
            viewModel = PgcViewModel(pgcRepository)
            advanceUntilIdle()
            val feed = CompletableDeferred<PgcFeedData>()
            val carousel = CompletableDeferred<CarouselData>()
            coEvery { pgcRepository.getFeed(any(), any()) } coAnswers { feed.await() }
            coEvery { pgcRepository.getCarousel(any()) } coAnswers { carousel.await() }
            val refresh = async { viewModel.refreshForUser() }
            runCurrent()
            assertThat(refresh.isCompleted).isFalse()
            refresh.cancel()
            runCurrent()
            assertThat(refresh.isCancelled).isTrue()
            assertThat(viewModel.uiState.value.loading).isFalse()
            assertThat(viewModel.uiState.value.carouselLoading).isFalse()
            assertThat(viewModel.uiState.value.error).isFalse()
        }
}
