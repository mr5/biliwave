package dev.frost819.newbv.app.viewmodel.course

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.biliapi.entity.course.CourseDetail
import dev.frost819.newbv.biliapi.entity.course.CourseProgress
import dev.frost819.newbv.biliapi.http.entity.AuthFailureException
import dev.frost819.newbv.biliapi.repositories.CourseRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/** 单门课程的真实详情、加载和鉴权状态。 */
data class CourseDetailUiState(
    val detail: CourseDetail? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val loginRequired: Boolean = false,
)

/** 课程详情及完整目录；通过 Navigation 保存的 seasonId 获取真实课程数据。 */
@HiltViewModel
class CourseDetailViewModel
    @Inject
    constructor(
        private val repository: CourseRepository,
        savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val seasonId = savedStateHandle.get<Long>("seasonId") ?: 0L
        private val mutableState = MutableStateFlow(CourseDetailUiState())

        /** 当前课程详情状态。 */
        val uiState = mutableState.asStateFlow()
        private var loadJob: Job? = null

        init {
            load()
            viewModelScope.launch {
                var previousLocalProgress: CourseProgress? = null
                repository.localProgress.collect { progress ->
                    val currentProgress = progress[seasonId]
                    val clearedProgress = previousLocalProgress
                    previousLocalProgress = currentProgress
                    if (currentProgress != null || clearedProgress != null) {
                        mutableState.update { state ->
                            val detail = state.detail ?: return@update state
                            // 初始空缓存不能抹掉服务端历史；清空只移除此前确实应用的本地进度。
                            if (currentProgress == null && detail.userStatus.progress != clearedProgress) {
                                return@update state
                            }
                            state.copy(
                                detail = detail.copy(userStatus = detail.userStatus.copy(progress = currentProgress)),
                            )
                        }
                    }
                }
            }
        }

        /** 请求详情和全部分集；失败时保留明确的错误状态以供重试。 */
        fun load() {
            loadJob?.cancel()
            mutableState.update { it.copy(loading = true, error = null, loginRequired = false) }
            loadJob =
                viewModelScope.launch {
                    try {
                        val detail = withTimeout(30_000L) { repository.getCourseDetail(seasonId) }
                        mutableState.value = CourseDetailUiState(detail = detail, loading = false)
                    } catch (error: AuthFailureException) {
                        reportFailure(error, loginRequired = true)
                    } catch (error: TimeoutCancellationException) {
                        reportFailure(error)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        reportFailure(error)
                    }
                }
        }

        private fun reportFailure(
            error: Exception,
            loginRequired: Boolean = false,
        ) {
            mutableState.update {
                it.copy(
                    loading = false,
                    error = error.message ?: "课程加载失败",
                    loginRequired = loginRequired,
                )
            }
        }
    }
