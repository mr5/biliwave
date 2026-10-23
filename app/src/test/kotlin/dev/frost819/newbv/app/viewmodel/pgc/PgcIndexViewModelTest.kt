package dev.frost819.newbv.app.viewmodel.pgc

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.pgc.PgcItem
import dev.frost819.newbv.biliapi.entity.pgc.PgcType
import dev.frost819.newbv.biliapi.entity.pgc.index.PgcIndexData
import dev.frost819.newbv.biliapi.entity.pgc.index.SpokenLanguage
import dev.frost819.newbv.biliapi.http.SeasonIndexType
import dev.frost819.newbv.biliapi.repositories.PgcRepository
import io.mockk.coEvery
import io.mockk.mockk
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

/** 索引完整参数透传、页码重试、并发保护及切区代际隔离回归。 */
class PgcIndexViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<PgcRepository>()
    private val requests = mutableListOf<Request>()
    private var respond: suspend (Request) -> PgcIndexData = { result(1, false, 1) }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery {
            repository.getPgcIndex(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
            )
        } coAnswers {
            val request =
                Request(
                    type = arg(0),
                    filters =
                        PgcIndexFilters(
                            arg(1),
                            arg(2),
                            arg(3),
                            arg(4),
                            arg(5),
                            arg(6),
                            arg(7),
                            arg(8),
                            arg(9),
                            arg(10),
                            arg(11),
                            arg(12),
                            arg(13),
                        ),
                    page = arg(14),
                )
            requests += request
            respond(request)
        }
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `all supported filters in all six regions pass their actual typed values and reset page`() =
        runTest(dispatcher) {
            val viewModel = PgcIndexViewModel(repository)
            PgcType.entries.forEach { type ->
                viewModel.load(type)
                advanceUntilIdle()
                val supported =
                    viewModel.uiState.value.filters
                        .rows(type)
                assertThat(supported).isNotEmpty()
                supported.forEach { row ->
                    row.options.forEach { assertThat(it.displayName()).isNotEmpty() }
                    viewModel.select(row.options.last())
                    advanceUntilIdle()
                    assertThat(requests.last().type).isEqualTo(type)
                    assertThat(requests.last().filters).isEqualTo(viewModel.uiState.value.filters)
                    assertThat(requests.last().page.nextPage).isEqualTo(1)
                }
            }
        }

    @Test
    fun `movie does not expose or request unsupported dubbing condition`() =
        runTest(dispatcher) {
            val viewModel = PgcIndexViewModel(repository)
            viewModel.load(PgcType.Movie)
            advanceUntilIdle()
            assertThat(
                viewModel.uiState.value.filters
                    .rows(PgcType.Movie)
                    .map { it.field },
            ).doesNotContain(PgcIndexField.Language)
            val count = requests.size
            viewModel.select(SpokenLanguage.ChineseDubbing)
            advanceUntilIdle()
            assertThat(requests).hasSize(count)
        }

    @Test
    fun `next page failure preserves content and retry uses same page without duplicate parallel requests`() =
        runTest(dispatcher) {
            var secondPageAttempts = 0
            respond = { request ->
                if (request.page.nextPage == 1) {
                    result(1, true, 1)
                } else {
                    secondPageAttempts++
                    if (secondPageAttempts == 1) throw IOException("temporary")
                    result(2, false, 2)
                }
            }
            val viewModel = PgcIndexViewModel(repository)
            viewModel.load(PgcType.Anime)
            advanceUntilIdle()
            viewModel.loadMore()
            viewModel.loadMore()
            advanceUntilIdle()
            assertThat(
                viewModel.uiState.value.items
                    .map { it.seasonId },
            ).containsExactly(1)
            assertThat(viewModel.uiState.value.error).isTrue()
            viewModel.loadMore()
            advanceUntilIdle()
            assertThat(requests.map { it.page.nextPage }).containsExactly(1, 2, 2).inOrder()
            assertThat(
                viewModel.uiState.value.items
                    .map { it.seasonId },
            ).containsExactly(1, 2).inOrder()
            assertThat(viewModel.uiState.value.error).isFalse()
            assertThat(viewModel.uiState.value.page.hasNext).isFalse()
        }

    @Test
    fun `late previous region result cannot replace new region or reset its paging`() =
        runTest(dispatcher) {
            val release = CompletableDeferred<Unit>()
            respond = { request ->
                if (request.type == PgcType.Anime) {
                    withContext(NonCancellable) { release.await() }
                    result(1, true, 99)
                } else {
                    result(1, false, 2)
                }
            }
            val viewModel = PgcIndexViewModel(repository)
            viewModel.load(PgcType.Anime)
            runCurrent()
            viewModel.load(PgcType.Movie)
            runCurrent()
            release.complete(Unit)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.type).isEqualTo(PgcType.Movie)
            assertThat(
                viewModel.uiState.value.items
                    .map { it.seasonId },
            ).containsExactly(2)
            assertThat(viewModel.uiState.value.loading).isFalse()
            assertThat(viewModel.uiState.value.error).isFalse()
            assertThat(viewModel.uiState.value.page.hasNext).isFalse()
        }

    @Test
    fun `empty success is distinguishable from error and reopening current region retains loaded data`() =
        runTest(dispatcher) {
            respond = { PgcIndexData(emptyList(), PgcIndexData.PgcIndexPage(hasNext = false)) }
            val viewModel = PgcIndexViewModel(repository)
            viewModel.load(PgcType.Anime)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.loaded).isTrue()
            assertThat(viewModel.uiState.value.error).isFalse()
            assertThat(viewModel.uiState.value.items).isEmpty()
            viewModel.load(PgcType.Anime)
            advanceUntilIdle()
            assertThat(requests).hasSize(1)
            respond = { throw IOException("network") }
            viewModel.refresh()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.loaded).isFalse()
            assertThat(viewModel.uiState.value.error).isTrue()
        }

    @Test
    fun `server repeating page is an explicit retryable error instead of an automatic loop`() =
        runTest(dispatcher) {
            respond = { PgcIndexData(listOf(item(1)), PgcIndexData.PgcIndexPage(nextPage = 1, hasNext = true)) }
            val viewModel = PgcIndexViewModel(repository)
            viewModel.load(PgcType.Anime)
            advanceUntilIdle()
            assertThat(requests).hasSize(1)
            assertThat(viewModel.uiState.value.error).isTrue()
            assertThat(viewModel.uiState.value.loading).isFalse()
        }

    private data class Request(
        val type: PgcType,
        val filters: PgcIndexFilters,
        val page: PgcIndexData.PgcIndexPage,
    )

    private fun result(
        page: Int,
        hasNext: Boolean,
        id: Int,
    ) = PgcIndexData(
        listOf(item(id)),
        PgcIndexData.PgcIndexPage(currentPage = page, nextPage = page + 1, hasNext = hasNext),
    )

    private fun item(id: Int) = PgcItem("cover", "title$id", "subtitle", id, id, SeasonIndexType.Anime, "9.0")
}
