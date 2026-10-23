package dev.frost819.newbv.app.viewmodel.course

import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.course.CourseSummary
import dev.frost819.newbv.biliapi.entity.course.PurchasedCoursesPage
import dev.frost819.newbv.biliapi.http.entity.AuthFailureException
import dev.frost819.newbv.biliapi.repositories.CourseRepository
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

/** 已购课程的登录、真实空态、失败、分页和账户隔离回归。 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MyCoursesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<CourseRepository>()
    private lateinit var model: MyCoursesViewModel

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        model = MyCoursesViewModel(repository)
    }

    @AfterEach
    fun tearDown() {
        model.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    private fun course(id: Int) = CourseSummary(id = id.toLong(), title = "课程$id")

    @Test
    fun `anonymous account has login state without issuing purchased request`() =
        runTest(dispatcher) {
            model.load(0)
            advanceUntilIdle()
            assertThat(model.uiState.value.loginRequired).isTrue()
            assertThat(model.uiState.value.loaded).isFalse()
            coVerify(exactly = 0) { repository.getPurchasedCourses(any(), any()) }
        }

    @Test
    fun `loading is not empty and only successful response becomes empty state`() =
        runTest(dispatcher) {
            val response = CompletableDeferred<PurchasedCoursesPage>()
            coEvery { repository.getPurchasedCourses(1, 20) } coAnswers { response.await() }
            model.load(10)
            runCurrent()
            assertThat(model.uiState.value.loading).isTrue()
            assertThat(model.uiState.value.loaded).isFalse()
            response.complete(PurchasedCoursesPage(emptyList(), 0))
            advanceUntilIdle()
            assertThat(model.uiState.value.loading).isFalse()
            assertThat(model.uiState.value.loaded).isTrue()
            assertThat(model.uiState.value.courses).isEmpty()
            assertThat(model.uiState.value.error).isNull()
        }

    @Test
    fun `request failure is visible and retry can reach successful empty response`() =
        runTest(dispatcher) {
            coEvery { repository.getPurchasedCourses(1, 20) } throws IOException("offline")
            model.load(10)
            advanceUntilIdle()
            assertThat(model.uiState.value.error).isEqualTo("offline")
            assertThat(model.uiState.value.loaded).isFalse()
            coEvery { repository.getPurchasedCourses(1, 20) } returns PurchasedCoursesPage(emptyList(), 0)
            model.refresh()
            advanceUntilIdle()
            assertThat(model.uiState.value.loaded).isTrue()
            assertThat(model.uiState.value.error).isNull()
        }

    @Test
    fun `pagination removes duplicates and failing next page retains loaded courses`() =
        runTest(dispatcher) {
            coEvery { repository.getPurchasedCourses(1, 20) } returns PurchasedCoursesPage(listOf(course(1)), 3)
            coEvery { repository.getPurchasedCourses(2, 20) } returns
                PurchasedCoursesPage(listOf(course(1), course(2)), 3)
            coEvery { repository.getPurchasedCourses(3, 20) } throws IOException("next failed")
            model.load(10)
            advanceUntilIdle()
            model.loadMore()
            advanceUntilIdle()
            assertThat(
                model.uiState.value.courses
                    .map { it.courseId },
            ).containsExactly(1L, 2L).inOrder()
            assertThat(model.uiState.value.hasMore).isTrue()
            model.loadMore()
            advanceUntilIdle()
            assertThat(model.uiState.value.courses).hasSize(2)
            assertThat(model.uiState.value.loadMoreError).isEqualTo("next failed")
            assertThat(model.uiState.value.error).isNull()
        }

    @Test
    fun `late previous account response cannot replace current account courses`() =
        runTest(dispatcher) {
            val old = CompletableDeferred<PurchasedCoursesPage>()
            coEvery { repository.getPurchasedCourses(1, 20) } coAnswers {
                withContext(NonCancellable) { old.await() }
            }
            model.load(10)
            runCurrent()
            coEvery { repository.getPurchasedCourses(1, 20) } returns PurchasedCoursesPage(listOf(course(2)), 1)
            model.load(20)
            runCurrent()
            old.complete(PurchasedCoursesPage(listOf(course(1)), 1))
            advanceUntilIdle()
            assertThat(model.uiState.value.ownerUid).isEqualTo(20L)
            assertThat(
                model.uiState.value.courses
                    .map { it.courseId },
            ).containsExactly(2L)
            model.load(0)
            assertThat(model.uiState.value.courses).isEmpty()
            assertThat(model.uiState.value.loginRequired).isTrue()
        }

    @Test
    fun `expired login clears existing courses instead of showing stale data`() =
        runTest(dispatcher) {
            coEvery { repository.getPurchasedCourses(1, 20) } returns PurchasedCoursesPage(listOf(course(1)), 2)
            coEvery { repository.getPurchasedCourses(2, 20) } throws AuthFailureException("expired")
            model.load(10)
            advanceUntilIdle()
            model.loadMore()
            advanceUntilIdle()
            assertThat(model.uiState.value.loginRequired).isTrue()
            assertThat(model.uiState.value.loaded).isFalse()
            assertThat(model.uiState.value.courses).isEmpty()
        }

    @Test
    fun `user refresh waits for its own actual empty response`() =
        runTest(dispatcher) {
            val response = CompletableDeferred<PurchasedCoursesPage>()
            coEvery { repository.getPurchasedCourses(1, 20) } coAnswers { response.await() }
            val refresh = async { model.refreshForUser(10) }
            runCurrent()
            assertThat(refresh.isCompleted).isFalse()
            assertThat(model.uiState.value.loading).isTrue()
            response.complete(PurchasedCoursesPage(emptyList(), 0))
            runCurrent()
            assertThat(refresh.await()).isTrue()
            assertThat(model.uiState.value.loaded).isTrue()
            assertThat(model.uiState.value.courses).isEmpty()
        }

    @Test
    fun `user refresh does not report success for no account or repository failure`() =
        runTest(dispatcher) {
            assertThat(model.refreshForUser(0)).isFalse()
            coEvery { repository.getPurchasedCourses(1, 20) } throws IOException("offline")
            assertThat(model.refreshForUser(10)).isFalse()
            assertThat(model.uiState.value.error).isEqualTo("offline")
            coEvery { repository.getPurchasedCourses(1, 20) } throws AuthFailureException("expired")
            assertThat(model.refreshForUser(10)).isFalse()
            assertThat(model.uiState.value.loginRequired).isTrue()
        }

    @Test
    fun `canceling user refresh cancels the request and does not become an error result`() =
        runTest(dispatcher) {
            val response = CompletableDeferred<PurchasedCoursesPage>()
            coEvery { repository.getPurchasedCourses(1, 20) } coAnswers { response.await() }
            val refresh = async { model.refreshForUser(10) }
            runCurrent()
            refresh.cancel()
            runCurrent()
            assertThat(refresh.isCancelled).isTrue()
            assertThat(model.uiState.value.loading).isFalse()
            assertThat(model.uiState.value.error).isNull()
            assertThat(model.uiState.value.loaded).isFalse()
        }
}
