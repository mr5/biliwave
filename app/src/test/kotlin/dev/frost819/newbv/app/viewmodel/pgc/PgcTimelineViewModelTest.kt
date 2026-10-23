package dev.frost819.newbv.app.viewmodel.pgc

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.season.Timeline
import dev.frost819.newbv.biliapi.entity.season.TimelineFilter
import dev.frost819.newbv.biliapi.http.entity.AuthFailureException
import dev.frost819.newbv.biliapi.repositories.AuthRepository
import dev.frost819.newbv.biliapi.repositories.SeasonRepository
import dev.frost819.newbv.data.datastore.Prefs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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
import java.time.LocalDate
import java.util.Date
import dev.frost819.newbv.data.datastore.ApiType as PrefApiType

/** 时间表 API 能力与凭证边界、空态 / 错误和账号切换隔离；仅 mock，不声称服务端可用。 */
class PgcTimelineViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<SeasonRepository>()
    private val auth = AuthRepository()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        mockkObject(Prefs)
        every { Prefs.apiType } returns PrefApiType.Web
        auth.mid = 1L
        coEvery { repository.getTimeline(any(), any()) } returns emptyList()
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(Prefs)
        Dispatchers.resetMain()
    }

    @Test
    fun `web exposes only anime and guochuang and rejects following as a fake web filter`() =
        runTest(dispatcher) {
            val viewModel = PgcTimelineViewModel(repository, auth)
            viewModel.load(TimelineFilter.Following)
            advanceUntilIdle()
            assertThat(
                viewModel.uiState.value.availableFilters,
            ).containsExactly(TimelineFilter.Anime, TimelineFilter.GuoChuang).inOrder()
            assertThat(viewModel.uiState.value.filter).isEqualTo(TimelineFilter.Anime)
            viewModel.select(TimelineFilter.Following)
            advanceUntilIdle()
            coVerify(exactly = 1) { repository.getTimeline(TimelineFilter.Anime, ApiType.Web) }
            coVerify(exactly = 0) { repository.getTimeline(TimelineFilter.Following, any()) }
        }

    @Test
    fun `app following is offered only with a real app token and resume retains selected filter`() =
        runTest(dispatcher) {
            every { Prefs.apiType } returns PrefApiType.App
            auth.accessToken = "fixture-token"
            val viewModel = PgcTimelineViewModel(repository, auth)
            viewModel.load(TimelineFilter.Following)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.availableFilters).contains(TimelineFilter.Following)
            viewModel.load(TimelineFilter.Anime)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.filter).isEqualTo(TimelineFilter.Following)
            coVerify(exactly = 1) { repository.getTimeline(TimelineFilter.Following, ApiType.App) }
        }

    @Test
    fun `app without token does not display following and uses actual public all filter`() =
        runTest(dispatcher) {
            every { Prefs.apiType } returns PrefApiType.App
            auth.accessToken = null
            val viewModel = PgcTimelineViewModel(repository, auth)
            viewModel.load(TimelineFilter.Following)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.availableFilters).doesNotContain(TimelineFilter.Following)
            assertThat(viewModel.uiState.value.filter).isEqualTo(TimelineFilter.All)
            coVerify { repository.getTimeline(TimelineFilter.All, ApiType.App) }
        }

    @Test
    fun `network failure and successful empty list are distinct and refresh retries`() =
        runTest(dispatcher) {
            coEvery { repository.getTimeline(any(), any()) } throws IOException("temporary")
            val viewModel = PgcTimelineViewModel(repository, auth)
            viewModel.load()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.error).isTrue()
            assertThat(viewModel.uiState.value.loaded).isFalse()
            coEvery { repository.getTimeline(any(), any()) } returns emptyList()
            viewModel.refresh()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.error).isFalse()
            assertThat(viewModel.uiState.value.loaded).isTrue()
            assertThat(viewModel.uiState.value.days).isEmpty()
        }

    @Test
    fun `auth failure is a visible login requirement instead of empty timetable`() =
        runTest(dispatcher) {
            coEvery { repository.getTimeline(any(), any()) } throws AuthFailureException("expired")
            val viewModel = PgcTimelineViewModel(repository, auth)
            viewModel.load()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.loginRequired).isTrue()
            assertThat(viewModel.uiState.value.loaded).isFalse()
            assertThat(viewModel.uiState.value.error).isFalse()
            coEvery { repository.getTimeline(any(), any()) } returns emptyList()
            viewModel.load()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.loginRequired).isFalse()
            assertThat(viewModel.uiState.value.loaded).isTrue()
        }

    @Test
    fun `old account completion cannot replace the resumed account result`() =
        runTest(dispatcher) {
            val release = CompletableDeferred<Unit>()
            var requests = 0
            coEvery { repository.getTimeline(any(), any()) } coAnswers {
                requests++
                if (requests == 1) {
                    withContext(NonCancellable) { release.await() }
                    listOf(day("旧账号"))
                } else {
                    listOf(day("新账号"))
                }
            }
            val viewModel = PgcTimelineViewModel(repository, auth)
            viewModel.load()
            runCurrent()
            auth.mid = 2L
            viewModel.load()
            runCurrent()
            release.complete(Unit)
            advanceUntilIdle()
            assertThat(
                viewModel.uiState.value.days
                    .map { it.dateString },
            ).containsExactly("新账号")
            assertThat(viewModel.uiState.value.loading).isFalse()
        }

    @Test
    fun `same day resume reuses data but next local day reloads current schedule`() =
        runTest(dispatcher) {
            var currentDate = LocalDate.of(2026, 10, 23)
            coEvery { repository.getTimeline(any(), any()) } coAnswers { listOf(day(currentDate.toString())) }
            val viewModel = PgcTimelineViewModel(repository, auth)
            viewModel.dateProvider = { currentDate }
            viewModel.load()
            advanceUntilIdle()
            viewModel.load()
            advanceUntilIdle()
            coVerify(exactly = 1) { repository.getTimeline(TimelineFilter.Anime, ApiType.Web) }
            assertThat(
                viewModel.uiState.value.days
                    .map { it.dateString },
            ).containsExactly("2026-10-23")
            currentDate = currentDate.plusDays(1)
            viewModel.load()
            advanceUntilIdle()
            coVerify(exactly = 2) { repository.getTimeline(TimelineFilter.Anime, ApiType.Web) }
            assertThat(
                viewModel.uiState.value.days
                    .map { it.dateString },
            ).containsExactly("2026-10-24")
            viewModel.load()
            advanceUntilIdle()
            coVerify(exactly = 2) { repository.getTimeline(TimelineFilter.Anime, ApiType.Web) }
        }

    @Test
    fun `previous day response cannot overwrite a reload after midnight`() =
        runTest(dispatcher) {
            var currentDate = LocalDate.of(2026, 10, 23)
            val release = CompletableDeferred<Unit>()
            var requests = 0
            coEvery { repository.getTimeline(any(), any()) } coAnswers {
                requests++
                val requestedOn = currentDate
                if (requests == 1) withContext(NonCancellable) { release.await() }
                listOf(day(requestedOn.toString()))
            }
            val viewModel = PgcTimelineViewModel(repository, auth)
            viewModel.dateProvider = { currentDate }
            viewModel.load()
            runCurrent()
            currentDate = currentDate.plusDays(1)
            viewModel.load()
            runCurrent()
            release.complete(Unit)
            advanceUntilIdle()
            assertThat(
                viewModel.uiState.value.days
                    .map { it.dateString },
            ).containsExactly("2026-10-24")
            assertThat(viewModel.uiState.value.loading).isFalse()
            assertThat(viewModel.uiState.value.error).isFalse()
            coVerify(exactly = 2) { repository.getTimeline(TimelineFilter.Anime, ApiType.Web) }
        }

    private fun day(title: String) = Timeline(title, Date(0), 1, true, emptyList())
}
