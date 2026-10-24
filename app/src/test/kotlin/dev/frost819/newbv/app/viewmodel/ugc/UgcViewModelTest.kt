package dev.frost819.newbv.app.viewmodel.ugc

import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.ugc.UgcItem
import dev.frost819.newbv.biliapi.entity.ugc.UgcTypeV2
import dev.frost819.newbv.biliapi.entity.ugc.region.UgcFeedData
import dev.frost819.newbv.biliapi.entity.ugc.region.UgcFeedPage
import dev.frost819.newbv.biliapi.repositories.UgcRepository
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
 * [UgcViewModel] 的单元测试。
 *
 * 验证分区数据加载、切换分区、刷新、超时/错误处理。
 * 使用 MockK mock [UgcRepository]，用 answers + callCount 区分多次调用。
 */
class UgcViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private lateinit var ugcRepository: UgcRepository
    private lateinit var viewModel: UgcViewModel

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        ugcRepository = mockk()
    }

    @AfterEach
    fun tearDown() {
        if (::viewModel.isInitialized) viewModel.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    private fun fakeUgcItem(aid: Long) =
        UgcItem(
            aid = aid,
            bvid = "BV$aid",
            title = "视频 $aid",
            cover = "https://example.com/cover$aid.jpg",
            author = "UP$aid",
            authorMid = aid,
            play = 1000,
            danmaku = 100,
            duration = 600,
        )

    private fun fakeFeedData(
        items: List<UgcItem>,
        hasNext: Boolean,
        nextPage: Int,
    ) = UgcFeedData(
        hasNext = hasNext,
        nextPage = UgcFeedPage(nextPage),
        items = items,
    )

    @Test
    fun `init loads first page`() =
        runTest(testDispatcher) {
            val items = listOf(fakeUgcItem(1), fakeUgcItem(2))
            coEvery { ugcRepository.getRegionFeedRcmd(any(), any()) } returns
                fakeFeedData(items, hasNext = true, nextPage = 2)
            viewModel = UgcViewModel(ugcRepository)

            advanceUntilIdle()

            assertThat(viewModel.uiState.value.items).hasSize(2)
            assertThat(viewModel.uiState.value.loading).isFalse()
            assertThat(viewModel.uiState.value.hasMore).isTrue()
            assertThat(viewModel.uiState.value.error).isFalse()
        }

    @Test
    fun `loadMore appends items and stops when hasNext is false`() =
        runTest(testDispatcher) {
            var callCount = 0
            coEvery { ugcRepository.getRegionFeedRcmd(any(), any()) } answers {
                callCount++
                if (callCount == 1) {
                    fakeFeedData(listOf(fakeUgcItem(1), fakeUgcItem(2)), hasNext = true, nextPage = 2)
                } else {
                    fakeFeedData(listOf(fakeUgcItem(3), fakeUgcItem(4)), hasNext = false, nextPage = 3)
                }
            }
            viewModel = UgcViewModel(ugcRepository)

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
                ugcRepository.getRegionFeedRcmd(UgcTypeV2.Douga, any())
            } returns fakeFeedData(listOf(fakeUgcItem(1)), hasNext = true, nextPage = 2)
            coEvery {
                ugcRepository.getRegionFeedRcmd(UgcTypeV2.Music, any())
            } returns fakeFeedData(listOf(fakeUgcItem(100)), hasNext = false, nextPage = 2)
            viewModel = UgcViewModel(ugcRepository)

            advanceUntilIdle()
            viewModel.switchType(UgcTypeV2.Music)
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.items).hasSize(1)
            assertThat(
                viewModel.uiState.value.items[0]
                    .aid,
            ).isEqualTo(100)
            assertThat(viewModel.uiState.value.hasMore).isFalse()
        }

    @Test
    fun `error sets error flag and preserves existing items`() =
        runTest(testDispatcher) {
            var callCount = 0
            coEvery { ugcRepository.getRegionFeedRcmd(any(), any()) } answers {
                callCount++
                if (callCount == 1) {
                    fakeFeedData(listOf(fakeUgcItem(1)), hasNext = true, nextPage = 2)
                } else {
                    throw IOException("network error")
                }
            }
            viewModel = UgcViewModel(ugcRepository)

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
            coEvery { ugcRepository.getRegionFeedRcmd(any(), any()) } answers {
                callCount++
                if (callCount == 1) {
                    fakeFeedData(listOf(fakeUgcItem(1)), hasNext = true, nextPage = 2)
                } else {
                    fakeFeedData(listOf(fakeUgcItem(99)), hasNext = false, nextPage = 2)
                }
            }
            viewModel = UgcViewModel(ugcRepository)

            advanceUntilIdle()
            assertThat(viewModel.uiState.value.items).hasSize(1)
            assertThat(
                viewModel.uiState.value.items[0]
                    .aid,
            ).isEqualTo(1)

            viewModel.refresh()
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.items).hasSize(1)
            assertThat(
                viewModel.uiState.value.items[0]
                    .aid,
            ).isEqualTo(99)
        }

    @Test
    fun `loadMore is no-op when hasMore is false`() =
        runTest(testDispatcher) {
            var callCount = 0
            coEvery { ugcRepository.getRegionFeedRcmd(any(), any()) } answers {
                callCount++
                fakeFeedData(listOf(fakeUgcItem(callCount.toLong())), hasNext = false, nextPage = 2)
            }
            viewModel = UgcViewModel(ugcRepository)

            advanceUntilIdle()
            assertThat(viewModel.uiState.value.items).hasSize(1)
            assertThat(viewModel.uiState.value.hasMore).isFalse()

            viewModel.loadMore()
            advanceUntilIdle()

            assertThat(callCount).isEqualTo(1)
            assertThat(viewModel.uiState.value.items).hasSize(1)
        }

    @Test
    fun `switchType to same type with existing items is no-op`() =
        runTest(testDispatcher) {
            coEvery { ugcRepository.getRegionFeedRcmd(any(), any()) } returns
                fakeFeedData(listOf(fakeUgcItem(1)), hasNext = true, nextPage = 2)
            viewModel = UgcViewModel(ugcRepository)
            advanceUntilIdle()

            viewModel.switchType(UgcTypeV2.Douga)
            advanceUntilIdle()

            coVerify(exactly = 1) { ugcRepository.getRegionFeedRcmd(any(), any()) }
        }

    @Test
    fun `switchType to different type loads new data`() =
        runTest(testDispatcher) {
            coEvery { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Douga, any()) } returns
                fakeFeedData(listOf(fakeUgcItem(1)), hasNext = true, nextPage = 2)
            coEvery { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Game, any()) } returns
                fakeFeedData(listOf(fakeUgcItem(100), fakeUgcItem(101)), hasNext = false, nextPage = 2)
            viewModel = UgcViewModel(ugcRepository)
            advanceUntilIdle()

            viewModel.switchType(UgcTypeV2.Game)
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.items).hasSize(2)
            assertThat(
                viewModel.uiState.value.items[0]
                    .aid,
            ).isEqualTo(100)
        }

    @Test
    fun `init error on first load sets error with empty items`() =
        runTest(testDispatcher) {
            coEvery { ugcRepository.getRegionFeedRcmd(any(), any()) } throws IOException("init error")
            viewModel = UgcViewModel(ugcRepository)
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.items).isEmpty()
            assertThat(viewModel.uiState.value.error).isTrue()
            assertThat(viewModel.uiState.value.loading).isFalse()
        }

    @Test
    fun `refresh clears error on reload`() =
        runTest(testDispatcher) {
            var callCount = 0
            coEvery { ugcRepository.getRegionFeedRcmd(any(), any()) } answers {
                callCount++
                if (callCount == 1) throw IOException("error")
                fakeFeedData(listOf(fakeUgcItem(99)), hasNext = false, nextPage = 2)
            }
            viewModel = UgcViewModel(ugcRepository)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.error).isTrue()

            viewModel.refresh()
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.error).isFalse()
            assertThat(
                viewModel.uiState.value.items[0]
                    .aid,
            ).isEqualTo(99)
        }

    @Test
    fun `loadMore appends to existing items`() =
        runTest(testDispatcher) {
            var callCount = 0
            coEvery { ugcRepository.getRegionFeedRcmd(any(), any()) } answers {
                callCount++
                if (callCount == 1) {
                    fakeFeedData(listOf(fakeUgcItem(1), fakeUgcItem(2)), hasNext = true, nextPage = 2)
                } else {
                    fakeFeedData(listOf(fakeUgcItem(3)), hasNext = false, nextPage = 3)
                }
            }
            viewModel = UgcViewModel(ugcRepository)
            advanceUntilIdle()

            viewModel.loadMore()
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.items).hasSize(3)
            assertThat(
                viewModel.uiState.value.items[2]
                    .aid,
            ).isEqualTo(3)
        }

    @Test
    fun `user refresh returns failure then retries the same region first page with empty success`() =
        runTest(testDispatcher) {
            coEvery { ugcRepository.getRegionFeedRcmd(any(), any()) } returns
                fakeFeedData(listOf(fakeUgcItem(1)), true, 2)
            viewModel = UgcViewModel(ugcRepository)
            advanceUntilIdle()
            coEvery { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Music, any()) } throws IOException("offline")
            assertThat(viewModel.refreshForUser(UgcTypeV2.Music)).isFalse()
            coEvery { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Music, any()) } returns
                fakeFeedData(emptyList(), false, 2)
            assertThat(viewModel.refreshForUser(UgcTypeV2.Music)).isTrue()
            assertThat(viewModel.uiState.value.items).isEmpty()
            assertThat(viewModel.uiState.value.error).isFalse()
            coVerify(exactly = 2) { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Music, UgcFeedPage()) }
        }

    @Test
    fun `user region refresh isolates an uncancellable old first page`() =
        runTest(testDispatcher) {
            val old = CompletableDeferred<UgcFeedData>()
            coEvery { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Douga, any()) } coAnswers {
                withContext(NonCancellable) { old.await() }
            }
            coEvery { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Music, any()) } returns
                fakeFeedData(listOf(fakeUgcItem(100)), false, 2)
            viewModel = UgcViewModel(ugcRepository)
            try {
                runCurrent()
                assertThat(viewModel.refreshForUser(UgcTypeV2.Music)).isTrue()
                old.complete(fakeFeedData(listOf(fakeUgcItem(999)), true, 99))
                advanceUntilIdle()
                assertThat(
                    viewModel.uiState.value.items
                        .map { it.aid },
                ).containsExactly(100L)
                assertThat(viewModel.uiState.value.loading).isFalse()
            } finally {
                old.complete(fakeFeedData(emptyList(), false, 2))
            }
        }

    @Test
    fun `user region refresh is awaitable and cancellation is not a successful refresh`() =
        runTest(testDispatcher) {
            coEvery { ugcRepository.getRegionFeedRcmd(any(), any()) } returns fakeFeedData(emptyList(), false, 2)
            viewModel = UgcViewModel(ugcRepository)
            advanceUntilIdle()
            val response = CompletableDeferred<UgcFeedData>()
            coEvery { ugcRepository.getRegionFeedRcmd(any(), any()) } coAnswers { response.await() }
            val refresh = async { viewModel.refreshForUser() }
            runCurrent()
            assertThat(refresh.isCompleted).isFalse()
            refresh.cancel()
            runCurrent()
            assertThat(refresh.isCancelled).isTrue()
            assertThat(viewModel.uiState.value.loading).isFalse()
            assertThat(viewModel.uiState.value.error).isFalse()
        }

    @Test
    fun `switch publishes selected region and clears old items before request starts`() =
        runTest(testDispatcher) {
            coEvery { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Douga, any()) } returns
                fakeFeedData(listOf(fakeUgcItem(1)), false, 2)
            val music = CompletableDeferred<UgcFeedData>()
            coEvery { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Music, any()) } coAnswers { music.await() }
            viewModel = UgcViewModel(ugcRepository)
            runCurrent()

            viewModel.switchType(UgcTypeV2.Music)

            // No scheduler advance or response is needed for the visual selection.
            assertThat(viewModel.uiState.value.type).isEqualTo(UgcTypeV2.Music)
            assertThat(viewModel.uiState.value.items).isEmpty()
            assertThat(viewModel.uiState.value.loading).isTrue()
            coVerify(exactly = 0) { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Music, any()) }
            runCurrent()
            viewModel.switchType(UgcTypeV2.Music)
            runCurrent()
            coVerify(exactly = 1) { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Music, any()) }
            music.complete(fakeFeedData(listOf(fakeUgcItem(100)), false, 2))
            advanceUntilIdle()
            assertThat(
                viewModel.uiState.value.items
                    .map { it.aid },
            ).containsExactly(100L)
        }

    @Test
    fun `return to cached region restores its own items and next page without first page request`() =
        runTest(testDispatcher) {
            coEvery { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Douga, UgcFeedPage()) } returns
                fakeFeedData(listOf(fakeUgcItem(1)), true, 7)
            coEvery { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Douga, UgcFeedPage(7)) } returns
                fakeFeedData(listOf(fakeUgcItem(2)), false, 8)
            coEvery { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Game, any()) } returns
                fakeFeedData(listOf(fakeUgcItem(100)), false, 2)
            viewModel = UgcViewModel(ugcRepository)
            advanceUntilIdle()
            viewModel.switchType(UgcTypeV2.Game)
            advanceUntilIdle()

            viewModel.switchType(UgcTypeV2.Douga)

            assertThat(viewModel.uiState.value.type).isEqualTo(UgcTypeV2.Douga)
            assertThat(
                viewModel.uiState.value.items
                    .map { it.aid },
            ).containsExactly(1L)
            assertThat(viewModel.uiState.value.loading).isFalse()
            viewModel.loadMore()
            advanceUntilIdle()
            assertThat(
                viewModel.uiState.value.items
                    .map { it.aid },
            ).containsExactly(1L, 2L).inOrder()
            coVerify(exactly = 1) { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Douga, UgcFeedPage()) }
            coVerify(exactly = 1) { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Douga, UgcFeedPage(7)) }
        }

    @Test
    fun `category cache evicts oldest inactive region and retains empty successful region`() =
        runTest(testDispatcher) {
            coEvery { ugcRepository.getRegionFeedRcmd(any(), any()) } returns fakeFeedData(emptyList(), false, 2)
            viewModel = UgcViewModel(ugcRepository)
            advanceUntilIdle()
            listOf(UgcTypeV2.Game, UgcTypeV2.Music, UgcTypeV2.Dance).forEach {
                viewModel.switchType(it)
                advanceUntilIdle()
            }

            viewModel.switchType(UgcTypeV2.Music)
            assertThat(viewModel.uiState.value.loading).isFalse()
            advanceUntilIdle()
            coVerify(exactly = 1) { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Music, any()) }
            viewModel.switchType(UgcTypeV2.Douga)
            assertThat(viewModel.uiState.value.loading).isTrue()
            advanceUntilIdle()
            coVerify(exactly = 2) { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Douga, UgcFeedPage()) }
        }

    @Test
    fun `rapid region switches reject uncancellable response and preserve cached current data`() =
        runTest(testDispatcher) {
            val obsolete = CompletableDeferred<UgcFeedData>()
            coEvery { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Douga, any()) } returns
                fakeFeedData(listOf(fakeUgcItem(1)), false, 2)
            coEvery { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Game, any()) } coAnswers {
                withContext(NonCancellable) { obsolete.await() }
            }
            coEvery { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Music, any()) } returns
                fakeFeedData(listOf(fakeUgcItem(100)), false, 2)
            viewModel = UgcViewModel(ugcRepository)
            advanceUntilIdle()
            try {
                viewModel.switchType(UgcTypeV2.Game)
                runCurrent()
                viewModel.switchType(UgcTypeV2.Music)
                runCurrent()
                viewModel.switchType(UgcTypeV2.Douga)
                obsolete.complete(fakeFeedData(listOf(fakeUgcItem(999)), true, 99))
                advanceUntilIdle()
                assertThat(viewModel.uiState.value.type).isEqualTo(UgcTypeV2.Douga)
                assertThat(
                    viewModel.uiState.value.items
                        .map { it.aid },
                ).containsExactly(1L)
                assertThat(viewModel.uiState.value.loading).isFalse()
                coVerify(exactly = 1) { ugcRepository.getRegionFeedRcmd(UgcTypeV2.Douga, any()) }
            } finally {
                obsolete.complete(fakeFeedData(emptyList(), false, 2))
            }
        }
}
