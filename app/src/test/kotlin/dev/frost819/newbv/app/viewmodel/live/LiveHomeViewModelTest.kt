package dev.frost819.newbv.app.viewmodel.live

import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.data.AccountRepositoryImpl
import dev.frost819.newbv.app.data.AccountUiState
import dev.frost819.newbv.biliapi.http.entity.live.AreaLiveListResult
import dev.frost819.newbv.biliapi.http.entity.live.FollowLiveResponse
import dev.frost819.newbv.biliapi.http.entity.live.FollowLiveRoom
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaChild
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaEntrance
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaParent
import dev.frost819.newbv.biliapi.http.entity.live.LiveRecommendResponse
import dev.frost819.newbv.biliapi.http.entity.live.LiveRoomItem
import dev.frost819.newbv.biliapi.repositories.LiveRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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

/** 验证直播分区真实筛选、分页去重与过时响应隔离。 */
class LiveHomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<LiveRepository>()
    private lateinit var model: LiveHomeViewModel
    private val account = MutableStateFlow(AccountUiState(isLogin = true, uid = 1L))
    private val accountRepository = mockk<AccountRepositoryImpl>()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.getFollowLive() } returns FollowLiveResponse()
        coEvery { repository.getLiveAreaList() } returns
            listOf(
                LiveAreaParent(10, "游戏", listOf(LiveAreaChild(id = "9", name = "策略", hotStatus = 1))),
                LiveAreaParent(20, "知识"),
            )
        coEvery { repository.getLiveRecommend() } returns LiveRecommendResponse(list = listOf(room(1)))
        coEvery { repository.getRecommendedLiveAreas() } returns recommendedAreas()
        coEvery { repository.getAreaLiveList(1, 145, 1, any()) } returns AreaLiveListResult(listOf(room(1)), false)
        every { accountRepository.uiState } returns account
        model = LiveHomeViewModel(repository, accountRepository)
    }

    @AfterEach
    fun tearDown() {
        model.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    private fun room(id: Int) = LiveRoomItem(id, id.toLong(), "直播$id", "主播$id", 100)

    private fun recommendedAreas() =
        listOf(
            LiveAreaEntrance(1, "颜值", 145, 1),
            LiveAreaEntrance(2, "策略", 9, 10),
        )

    @Test
    fun `guest skips follow API and public live refresh remains successful then login loads follows`() =
        runTest(dispatcher) {
            model.viewModelScope.cancel()
            io.mockk.clearMocks(repository, answers = false)
            account.value = AccountUiState()
            model = LiveHomeViewModel(repository, accountRepository)
            advanceUntilIdle()
            assertThat(model.uiState.value.followLoginRequired).isTrue()
            assertThat(model.uiState.value.followError).isFalse()
            assertThat(model.refreshForUser()).isTrue()
            coVerify(exactly = 0) { repository.getFollowLive() }
            coEvery { repository.getFollowLive() } returns
                FollowLiveResponse(
                    rooms = listOf(FollowLiveRoom(roomId = 7L, liveStatus = 1)),
                )
            account.value = AccountUiState(isLogin = true, uid = 7L)
            advanceUntilIdle()
            assertThat(model.uiState.value.followLoginRequired).isFalse()
            assertThat(
                model.uiState.value.followItems
                    .map { it.roomId },
            ).containsExactly(7L)
            coVerify(exactly = 1) { repository.getFollowLive() }
        }

    @Test
    fun `logout clears follows and ignores late success from previous account`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            val response = CompletableDeferred<FollowLiveResponse>()
            coEvery { repository.getFollowLive() } coAnswers { withContext(NonCancellable) { response.await() } }
            model.loadFollowLive()
            runCurrent()
            account.value = AccountUiState()
            runCurrent()
            response.complete(FollowLiveResponse(rooms = listOf(FollowLiveRoom(roomId = 9L, liveStatus = 1))))
            advanceUntilIdle()
            assertThat(model.uiState.value.followLoginRequired).isTrue()
            assertThat(model.uiState.value.followLoading).isFalse()
            assertThat(model.uiState.value.followError).isFalse()
            assertThat(model.uiState.value.followItems).isEmpty()
        }

    @Test
    fun `recommended child resolves server parent while retaining recommended tab`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            coEvery { repository.getAreaLiveList(10, 9, 1, any()) } returns AreaLiveListResult(listOf(room(9)), false)
            model.selectArea(0, 9)
            advanceUntilIdle()
            assertThat(model.uiState.value.selectedParentAreaId).isEqualTo(0)
            assertThat(model.uiState.value.selectedAreaId).isEqualTo(9)
            assertThat(
                model.uiState.value.recommendItems
                    .map { it.roomId },
            ).containsExactly(9L)
            coVerify(exactly = 1) { repository.getAreaLiveList(10, 9, 1, any()) }
        }

    @Test
    fun `area pagination preserves loaded cards and removes duplicate rooms`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            coEvery { repository.getAreaLiveList(10, 0, 1, any()) } returns AreaLiveListResult(listOf(room(2)), true)
            coEvery { repository.getAreaLiveList(10, 0, 2, any()) } returns
                AreaLiveListResult(listOf(room(2), room(3)), false)
            model.selectArea(10, 0)
            advanceUntilIdle()
            model.loadMoreRecommend()
            advanceUntilIdle()
            assertThat(
                model.uiState.value.recommendItems
                    .map { it.roomId },
            ).containsExactly(2L, 3L).inOrder()
            assertThat(model.uiState.value.recommendHasMore).isFalse()
            model.loadMoreRecommend()
            coVerify(exactly = 0) { repository.getAreaLiveList(10, 0, 3, any()) }
        }

    @Test
    fun `late response from previous category cannot replace current category`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            val oldResponse = CompletableDeferred<AreaLiveListResult>()
            coEvery { repository.getAreaLiveList(10, 0, 1, any()) } coAnswers {
                withContext(NonCancellable) { oldResponse.await() }
            }
            coEvery { repository.getAreaLiveList(20, 0, 1, any()) } returns AreaLiveListResult(listOf(room(20)), false)
            model.selectArea(10, 0)
            runCurrent()
            model.selectArea(20, 0)
            runCurrent()
            oldResponse.complete(AreaLiveListResult(listOf(room(10)), true))
            advanceUntilIdle()
            assertThat(model.uiState.value.selectedParentAreaId).isEqualTo(20)
            assertThat(
                model.uiState.value.recommendItems
                    .map { it.roomId },
            ).containsExactly(20L)
        }

    @Test
    fun `request failure is reported and refresh retries the same category`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            coEvery { repository.getAreaLiveList(20, 0, 1, any()) } throws IOException("offline")
            model.selectArea(20, 0)
            advanceUntilIdle()
            assertThat(model.uiState.value.recommendError).isTrue()
            coEvery { repository.getAreaLiveList(20, 0, 1, any()) } returns AreaLiveListResult(emptyList(), false)
            model.loadRecommend()
            advanceUntilIdle()
            assertThat(model.uiState.value.recommendError).isFalse()
            assertThat(model.uiState.value.recommendHasMore).isFalse()
            assertThat(model.uiState.value.selectedParentAreaId).isEqualTo(20)
        }

    @Test
    fun `duplicate only area page does not pretend to be the server end`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            coEvery { repository.getAreaLiveList(10, 0, 1, any()) } returns AreaLiveListResult(listOf(room(2)), true)
            coEvery { repository.getAreaLiveList(10, 0, 2, any()) } returns AreaLiveListResult(listOf(room(2)), true)
            coEvery { repository.getAreaLiveList(10, 0, 3, any()) } returns AreaLiveListResult(listOf(room(3)), false)
            model.selectArea(10, 0)
            advanceUntilIdle()
            model.loadMoreRecommend()
            advanceUntilIdle()
            assertThat(model.uiState.value.recommendHasMore).isTrue()
            model.loadMoreRecommend()
            advanceUntilIdle()
            assertThat(
                model.uiState.value.recommendItems
                    .map { it.roomId },
            ).containsExactly(2L, 3L).inOrder()
            assertThat(model.uiState.value.recommendHasMore).isFalse()
            coVerify(exactly = 1) { repository.getAreaLiveList(10, 0, 3, any()) }
        }

    @Test
    fun `late pagination response cannot append into a new category`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            val oldPage = CompletableDeferred<AreaLiveListResult>()
            coEvery { repository.getAreaLiveList(10, 0, 1, any()) } returns AreaLiveListResult(listOf(room(2)), true)
            coEvery { repository.getAreaLiveList(10, 0, 2, any()) } coAnswers {
                withContext(NonCancellable) { oldPage.await() }
            }
            coEvery { repository.getAreaLiveList(20, 0, 1, any()) } returns AreaLiveListResult(listOf(room(20)), false)
            model.selectArea(10, 0)
            runCurrent()
            model.loadMoreRecommend()
            runCurrent()
            model.selectArea(20, 0)
            runCurrent()
            oldPage.complete(AreaLiveListResult(listOf(room(3)), true))
            advanceUntilIdle()
            assertThat(
                model.uiState.value.recommendItems
                    .map { it.roomId },
            ).containsExactly(20L)
            assertThat(model.uiState.value.recommendHasMore).isFalse()
        }

    @Test
    fun `user live refresh aggregates failures and uses fresh recommended entry mapping for the selected child`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            coEvery { repository.getAreaLiveList(10, 9, 1, any()) } returns AreaLiveListResult(listOf(room(9)), false)
            model.selectArea(0, 9)
            advanceUntilIdle()
            coEvery { repository.getFollowLive() } throws IOException("follow offline")
            coEvery { repository.getRecommendedLiveAreas() } returns listOf(LiveAreaEntrance(2, "策略", 9, 30))
            coEvery { repository.getAreaLiveList(30, 9, 1, any()) } returns AreaLiveListResult(emptyList(), false)
            assertThat(model.refreshForUser()).isFalse()
            assertThat(model.uiState.value.selectedParentAreaId).isEqualTo(0)
            assertThat(model.uiState.value.selectedAreaId).isEqualTo(9)
            assertThat(model.uiState.value.followError).isTrue()
            assertThat(model.uiState.value.recommendError).isFalse()
            coVerify(exactly = 1) { repository.getAreaLiveList(30, 9, 1, any()) }
        }

    @Test
    fun `user live refresh awaits feed and accepts three genuinely empty responses`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            val feed = CompletableDeferred<LiveRecommendResponse>()
            coEvery { repository.getFollowLive() } returns FollowLiveResponse()
            coEvery { repository.getLiveAreaList() } returns emptyList()
            coEvery { repository.getRecommendedLiveAreas() } returns emptyList()
            coEvery { repository.getLiveRecommend() } coAnswers { feed.await() }
            val refresh = async { model.refreshForUser() }
            runCurrent()
            assertThat(refresh.isCompleted).isFalse()
            assertThat(model.uiState.value.recommendLoading).isTrue()
            feed.complete(LiveRecommendResponse(list = emptyList()))
            assertThat(refresh.await()).isTrue()
            assertThat(model.uiState.value.recommendItems).isEmpty()
            assertThat(model.uiState.value.recommendHasMore).isFalse()
        }

    @Test
    fun `user live refresh cancellation during areas clears all loading without success`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            val areas = CompletableDeferred<List<LiveAreaParent>>()
            coEvery { repository.getLiveAreaList() } coAnswers { areas.await() }
            val refresh = async { model.refreshForUser() }
            runCurrent()
            assertThat(model.uiState.value.areaLoading).isTrue()
            assertThat(model.uiState.value.recommendLoading).isTrue()
            refresh.cancel()
            runCurrent()
            assertThat(refresh.isCancelled).isTrue()
            assertThat(model.uiState.value.areaLoading).isFalse()
            assertThat(model.uiState.value.followLoading).isFalse()
            assertThat(model.uiState.value.recommendLoading).isFalse()
        }

    @Test
    fun `old follow failure cannot overwrite a completed user refresh`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            val old = CompletableDeferred<FollowLiveResponse>()
            var requests = 0
            coEvery { repository.getFollowLive() } coAnswers {
                if (++requests == 1) {
                    withContext(NonCancellable) { old.await() }
                } else {
                    FollowLiveResponse()
                }
            }
            try {
                model.loadFollowLive()
                runCurrent()
                assertThat(model.refreshForUser()).isTrue()
                old.completeExceptionally(IOException("old account response"))
                advanceUntilIdle()
                assertThat(model.uiState.value.followError).isFalse()
                assertThat(model.uiState.value.followLoading).isFalse()
            } finally {
                old.complete(FollowLiveResponse())
            }
        }

    @Test
    fun `recommended child without hot flag uses its actual server parent rather than recommendation parent zero`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            coEvery { repository.getLiveAreaList() } returns
                listOf(
                    LiveAreaParent(10, "游戏", listOf(LiveAreaChild("9", "策略"))),
                    LiveAreaParent(20, "知识", listOf(LiveAreaChild("18", "科普", hotStatus = 0))),
                )
            coEvery { repository.getRecommendedLiveAreas() } returns
                recommendedAreas() + LiveAreaEntrance(3, "科普", 18, 20)
            coEvery { repository.getAreaLiveList(20, 18, 1, any()) } returns AreaLiveListResult(listOf(room(18)), false)
            model.loadAreaList()
            model.loadRecommendedAreas()
            advanceUntilIdle()
            assertThat(
                model.uiState.value.areaList
                    .last()
                    .list
                    .single()
                    .hotStatus,
            ).isEqualTo(0)
            model.selectArea(0, 18)
            advanceUntilIdle()
            assertThat(model.uiState.value.selectedParentAreaId).isEqualTo(0)
            assertThat(model.uiState.value.selectedAreaId).isEqualTo(18)
            assertThat(
                model.uiState.value.recommendItems
                    .single()
                    .roomId,
            ).isEqualTo(18L)
            coVerify(exactly = 1) { repository.getAreaLiveList(20, 18, 1, any()) }
            coVerify(exactly = 0) { repository.getAreaLiveList(0, 18, any(), any()) }
        }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun `selection never publishes old rooms under a new category and failed pending keeps the new selection empty`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            val pending = CompletableDeferred<AreaLiveListResult>()
            coEvery { repository.getAreaLiveList(20, 0, 1, any()) } coAnswers { pending.await() }
            val snapshots = mutableListOf<LiveHomeUiState>()
            val observer =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    model.uiState.collect { snapshots += it }
                }
            try {
                model.selectArea(20, 0)
                runCurrent()
                assertThat(model.uiState.value.recommendLoading).isTrue()
                assertThat(model.uiState.value.recommendItems).isEmpty()
                pending.completeExceptionally(IOException("new category failed"))
                advanceUntilIdle()
                assertThat(model.uiState.value.recommendError).isTrue()
                assertThat(model.uiState.value.selectedParentAreaId).isEqualTo(20)
                assertThat(model.uiState.value.recommendItems).isEmpty()
                assertThat(snapshots.any { it.selectedParentAreaId == 20 && it.recommendItems.isNotEmpty() }).isFalse()
            } finally {
                observer.cancel()
                pending.complete(AreaLiveListResult(emptyList(), false))
            }
        }

    @Test
    fun `first recommendation entrance is selected and requested without a catalog lookup`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            assertThat(
                model.uiState.value.recommendedAreas
                    .map { it.areaId },
            ).containsExactly(145, 9).inOrder()
            assertThat(model.uiState.value.selectedParentAreaId).isEqualTo(0)
            assertThat(model.uiState.value.selectedAreaId).isEqualTo(145)
            assertThat(
                model.uiState.value.recommendItems
                    .map { it.roomId },
            ).containsExactly(1L)
            coVerify(exactly = 1) { repository.getAreaLiveList(1, 145, 1, any()) }
            coVerify(exactly = 0) { repository.getLiveRecommend() }
        }

    @Test
    fun `returning to recommendation parent chooses the first entrance instead of all`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            coEvery { repository.getAreaLiveList(10, 0, 1, any()) } returns AreaLiveListResult(listOf(room(10)), false)
            model.selectArea(10, 0)
            advanceUntilIdle()
            model.selectArea(0, 0)
            advanceUntilIdle()
            assertThat(model.uiState.value.selectedParentAreaId).isEqualTo(0)
            assertThat(model.uiState.value.selectedAreaId).isEqualTo(145)
            coVerify(exactly = 2) { repository.getAreaLiveList(1, 145, 1, any()) }
            coVerify(exactly = 0) { repository.getLiveRecommend() }
        }

    @Test
    fun `empty and failed recommendation directories never borrow the full catalog and can retry`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            coEvery { repository.getRecommendedLiveAreas() } returns emptyList()
            model.loadRecommendedAreas()
            advanceUntilIdle()
            assertThat(model.uiState.value.recommendedAreas).isEmpty()
            assertThat(model.uiState.value.areaList).isNotEmpty()
            assertThat(model.uiState.value.selectedAreaId).isEqualTo(0)
            assertThat(
                model.uiState.value.recommendItems
                    .map { it.roomId },
            ).containsExactly(1L)
            coEvery { repository.getRecommendedLiveAreas() } throws IOException("directory offline")
            model.loadRecommendedAreas()
            advanceUntilIdle()
            assertThat(model.uiState.value.recommendedAreasError).isTrue()
            assertThat(model.uiState.value.recommendedAreas).isEmpty()
            coEvery { repository.getRecommendedLiveAreas() } returns recommendedAreas()
            model.loadRecommendedAreas()
            advanceUntilIdle()
            assertThat(model.uiState.value.recommendedAreasError).isFalse()
            assertThat(model.uiState.value.selectedAreaId).isEqualTo(145)
            coVerify(exactly = 0) { repository.getAreaLiveList(10, 9, any(), any()) }
        }

    @Test
    fun `late directory cannot overwrite refreshed entrance metadata and feed`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            val old = CompletableDeferred<List<LiveAreaEntrance>>()
            var requests = 0
            coEvery { repository.getRecommendedLiveAreas() } coAnswers {
                if (++requests == 1) {
                    withContext(NonCancellable) { old.await() }
                } else {
                    listOf(LiveAreaEntrance(4, "英雄联盟", 86, 2))
                }
            }
            coEvery { repository.getAreaLiveList(2, 86, 1, any()) } returns AreaLiveListResult(listOf(room(86)), false)
            try {
                model.loadRecommendedAreas()
                runCurrent()
                assertThat(model.refreshForUser()).isTrue()
                old.complete(recommendedAreas())
                advanceUntilIdle()
                assertThat(
                    model.uiState.value.recommendedAreas
                        .map { it.areaId },
                ).containsExactly(86)
                assertThat(model.uiState.value.selectedAreaId).isEqualTo(86)
                assertThat(
                    model.uiState.value.recommendItems
                        .map { it.roomId },
                ).containsExactly(86L)
                coVerify(exactly = 1) { repository.getAreaLiveList(2, 86, 1, any()) }
            } finally {
                old.complete(emptyList())
            }
        }

    @Test
    fun `directory finishing after manual parent switch never replaces that parents feed`() =
        runTest(dispatcher) {
            advanceUntilIdle()
            val directory = CompletableDeferred<List<LiveAreaEntrance>>()
            coEvery { repository.getRecommendedLiveAreas() } coAnswers { directory.await() }
            coEvery { repository.getAreaLiveList(20, 0, 1, any()) } returns AreaLiveListResult(listOf(room(20)), false)
            try {
                model.loadRecommendedAreas()
                runCurrent()
                model.selectArea(20, 0)
                runCurrent()
                directory.complete(listOf(LiveAreaEntrance(4, "英雄联盟", 86, 2)))
                advanceUntilIdle()
                assertThat(model.uiState.value.selectedParentAreaId).isEqualTo(20)
                assertThat(model.uiState.value.selectedAreaId).isEqualTo(0)
                assertThat(
                    model.uiState.value.recommendItems
                        .map { it.roomId },
                ).containsExactly(20L)
                coVerify(exactly = 0) { repository.getAreaLiveList(2, 86, any(), any()) }
            } finally {
                directory.complete(emptyList())
            }
        }
}
