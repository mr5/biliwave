package dev.frost819.newbv.app.viewmodel.course

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.course.CourseDetail
import dev.frost819.newbv.biliapi.entity.course.CourseProgress
import dev.frost819.newbv.biliapi.entity.course.CourseUserStatus
import dev.frost819.newbv.biliapi.http.entity.AuthFailureException
import dev.frost819.newbv.biliapi.repositories.CourseRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException

/** 课程详情的错误/登录态、真实重试与播放器返回后的学习进度同步。 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class CourseDetailViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<CourseRepository>()
    private val progress = MutableStateFlow<Map<Long, CourseProgress>>(emptyMap())
    private lateinit var model: CourseDetailViewModel

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { repository.localProgress } returns progress
    }

    @AfterEach
    fun tearDown() {
        if (this::model.isInitialized) model.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `detail failure stays error and retry loads real response`() =
        runTest(dispatcher) {
            coEvery { repository.getCourseDetail(61) } throws IOException("offline")
            model = CourseDetailViewModel(repository, SavedStateHandle(mapOf("seasonId" to 61L)))
            advanceUntilIdle()
            assertThat(model.uiState.value.error).isEqualTo("offline")
            assertThat(model.uiState.value.detail).isNull()
            coEvery { repository.getCourseDetail(61) } returns CourseDetail(61, "真实课程")
            model.load()
            advanceUntilIdle()
            assertThat(model.uiState.value.error).isNull()
            assertThat(
                model.uiState.value.detail
                    ?.title,
            ).isEqualTo("真实课程")
        }

    @Test
    fun `expired session has login state rather than successful empty detail`() =
        runTest(dispatcher) {
            coEvery { repository.getCourseDetail(61) } throws AuthFailureException("expired")
            model = CourseDetailViewModel(repository, SavedStateHandle(mapOf("seasonId" to 61L)))
            advanceUntilIdle()
            assertThat(model.uiState.value.loginRequired).isTrue()
            assertThat(model.uiState.value.loading).isFalse()
            assertThat(model.uiState.value.detail).isNull()
        }

    @Test
    fun `local progress updates continue learning after returning from player`() =
        runTest(dispatcher) {
            coEvery { repository.getCourseDetail(61) } returns CourseDetail(61, "真实课程")
            model = CourseDetailViewModel(repository, SavedStateHandle(mapOf("seasonId" to 61L)))
            advanceUntilIdle()
            progress.value = mapOf(61L to CourseProgress(790, 42))
            advanceUntilIdle()
            assertThat(
                model.uiState.value.detail
                    ?.userStatus
                    ?.progress,
            ).isEqualTo(CourseProgress(790, 42))
        }

    @Test
    fun `initial empty local progress keeps real server history`() =
        runTest(dispatcher) {
            val history = CourseProgress(790, 42)
            coEvery { repository.getCourseDetail(61) } returns
                CourseDetail(61, "真实课程", userStatus = CourseUserStatus(progress = history))
            model = CourseDetailViewModel(repository, SavedStateHandle(mapOf("seasonId" to 61L)))
            advanceUntilIdle()
            assertThat(
                model.uiState.value.detail
                    ?.userStatus
                    ?.progress,
            ).isEqualTo(history)
        }

    @Test
    fun `clearing session progress removes applied history and accepts new owner progress`() =
        runTest(dispatcher) {
            coEvery { repository.getCourseDetail(61) } returns CourseDetail(61, "真实课程")
            model = CourseDetailViewModel(repository, SavedStateHandle(mapOf("seasonId" to 61L)))
            advanceUntilIdle()
            progress.value = mapOf(61L to CourseProgress(790, -1))
            advanceUntilIdle()
            assertThat(
                model.uiState.value.detail
                    ?.userStatus
                    ?.progress,
            ).isEqualTo(CourseProgress(790, -1))

            progress.value = emptyMap()
            advanceUntilIdle()
            assertThat(
                model.uiState.value.detail
                    ?.userStatus
                    ?.progress,
            ).isNull()

            progress.value = mapOf(61L to CourseProgress(795, 8))
            advanceUntilIdle()
            assertThat(
                model.uiState.value.detail
                    ?.userStatus
                    ?.progress,
            ).isEqualTo(CourseProgress(795, 8))
        }

    @Test
    fun `clearing stale local progress does not overwrite a newly loaded server history`() =
        runTest(dispatcher) {
            coEvery { repository.getCourseDetail(61) } returns CourseDetail(61, "真实课程")
            model = CourseDetailViewModel(repository, SavedStateHandle(mapOf("seasonId" to 61L)))
            advanceUntilIdle()
            progress.value = mapOf(61L to CourseProgress(790, 42))
            advanceUntilIdle()

            val newHistory = CourseProgress(795, 8)
            coEvery { repository.getCourseDetail(61) } returns
                CourseDetail(61, "真实课程", userStatus = CourseUserStatus(progress = newHistory))
            model.load()
            advanceUntilIdle()
            progress.value = emptyMap()
            advanceUntilIdle()
            assertThat(
                model.uiState.value.detail
                    ?.userStatus
                    ?.progress,
            ).isEqualTo(newHistory)
        }
}
