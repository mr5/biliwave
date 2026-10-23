package dev.frost819.newbv.app.viewmodel.live

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.screen.live.LiveAreaListViewModel
import dev.frost819.newbv.biliapi.http.entity.live.AreaLiveListResult
import dev.frost819.newbv.biliapi.http.entity.live.LiveRoomItem
import dev.frost819.newbv.biliapi.repositories.LiveRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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

/** 独立直播分区页的真实分页与刷新隔离，避免旧响应混入新第一页。 */
class LiveAreaListViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<LiveRepository>()
    private lateinit var model: LiveAreaListViewModel

    private fun room(id: Int) = LiveRoomItem(id, id.toLong(), "直播$id", "主播$id", 100)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        model.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    private fun createModel(): LiveAreaListViewModel =
        LiveAreaListViewModel(
            repository,
            SavedStateHandle(mapOf("parentAreaId" to 10, "areaId" to 9, "title" to "策略")),
        ).also { model = it }

    @Test
    fun `refresh discards old in flight next page`() =
        runTest(dispatcher) {
            val oldPage = CompletableDeferred<AreaLiveListResult>()
            coEvery { repository.getAreaLiveList(10, 9, 1, any()) } returnsMany
                listOf(
                    AreaLiveListResult(listOf(room(1)), true),
                    AreaLiveListResult(listOf(room(10)), false),
                )
            coEvery { repository.getAreaLiveList(10, 9, 2, any()) } coAnswers {
                withContext(NonCancellable) { oldPage.await() }
            }
            createModel()
            runCurrent()
            model.loadMore()
            runCurrent()
            model.loadFirstPage()
            runCurrent()
            oldPage.complete(AreaLiveListResult(listOf(room(2)), true))
            advanceUntilIdle()
            assertThat(
                model.uiState.value.items
                    .map { it.roomId },
            ).containsExactly(10L)
            assertThat(model.uiState.value.hasMore).isFalse()
        }

    @Test
    fun `duplicate page retains server hasMore and advances to the real last page`() =
        runTest(dispatcher) {
            coEvery { repository.getAreaLiveList(10, 9, 1, any()) } returns AreaLiveListResult(listOf(room(1)), true)
            coEvery { repository.getAreaLiveList(10, 9, 2, any()) } returns AreaLiveListResult(listOf(room(1)), true)
            coEvery { repository.getAreaLiveList(10, 9, 3, any()) } returns AreaLiveListResult(listOf(room(2)), false)
            createModel()
            advanceUntilIdle()
            model.loadMore()
            advanceUntilIdle()
            assertThat(model.uiState.value.hasMore).isTrue()
            model.loadMore()
            advanceUntilIdle()
            assertThat(
                model.uiState.value.items
                    .map { it.roomId },
            ).containsExactly(1L, 2L).inOrder()
            assertThat(model.uiState.value.hasMore).isFalse()
        }

    @Test
    fun `failed next page preserves cards and retries that page`() =
        runTest(dispatcher) {
            coEvery { repository.getAreaLiveList(10, 9, 1, any()) } returns AreaLiveListResult(listOf(room(1)), true)
            coEvery { repository.getAreaLiveList(10, 9, 2, any()) } throws IOException("offline")
            createModel()
            advanceUntilIdle()
            model.loadMore()
            advanceUntilIdle()
            assertThat(
                model.uiState.value.items
                    .map { it.roomId },
            ).containsExactly(1L)
            assertThat(model.uiState.value.isError).isTrue()
            coEvery { repository.getAreaLiveList(10, 9, 2, any()) } returns AreaLiveListResult(listOf(room(2)), false)
            model.loadMore()
            advanceUntilIdle()
            assertThat(
                model.uiState.value.items
                    .map { it.roomId },
            ).containsExactly(1L, 2L).inOrder()
            assertThat(model.uiState.value.isError).isFalse()
            coVerify(exactly = 2) { repository.getAreaLiveList(10, 9, 2, any()) }
        }
}
