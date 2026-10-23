package dev.frost819.newbv.app.viewmodel.course

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.biliapi.entity.course.CourseSummary
import dev.frost819.newbv.biliapi.http.entity.AuthFailureException
import dev.frost819.newbv.biliapi.repositories.CourseRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/** 已购课程真实分页状态；登录、接口错误和已成功加载的空列表相互独立。 */
data class MyCoursesUiState(
    val ownerUid: Long = 0L,
    val courses: List<CourseSummary> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val loginRequired: Boolean = false,
    val error: String? = null,
    val loadingMore: Boolean = false,
    val loadMoreError: String? = null,
    val hasMore: Boolean = false,
    val page: Int = 0,
    val total: Int = 0,
)

/** 已购课程分页与账号隔离，任何失败均不会被转换为成功空态。 */
@HiltViewModel
class MyCoursesViewModel
    @Inject
    constructor(
        private val repository: CourseRepository,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(MyCoursesUiState())

        /** 当前账号的已购课程状态。 */
        val uiState = mutableState.asStateFlow()
        private var loadJob: Job? = null
        private var generation = 0L

        /** 绑定当前登录账户，切换账号时立即清除旧账户的课程。 */
        fun load(ownerUid: Long) {
            val state = mutableState.value
            if (state.ownerUid == ownerUid && (state.loaded || state.loading || state.loginRequired)) return
            refresh(ownerUid)
        }

        /** 刷新当前账户的课程第一页。 */
        fun refresh(ownerUid: Long = mutableState.value.ownerUid) {
            startRefresh(ownerUid)
        }

        /**
         * 等待指定账户课程第一页的真实刷新结果；合法空列表成功，未登录或错误失败。
         *
         * @param ownerUid 当前实际登录 UID；切换账户会隔离旧响应。取消继续抛出。
         */
        suspend fun refreshForUser(ownerUid: Long = mutableState.value.ownerUid): Boolean {
            val request = startRefresh(ownerUid) ?: return false
            return try {
                request.await()
            } catch (error: CancellationException) {
                request.cancel()
                throw error
            }
        }

        private fun startRefresh(ownerUid: Long): Deferred<Boolean>? {
            loadJob?.cancel()
            generation++
            if (ownerUid <= 0L) {
                mutableState.value = MyCoursesUiState(loginRequired = true)
                return null
            }
            mutableState.value = MyCoursesUiState(ownerUid = ownerUid, loading = true)
            return requestPage(ownerUid, 1, generation)
        }

        /** 加载下一页或重试失败页，不重复并行请求。 */
        fun loadMore() {
            val state = mutableState.value
            if (state.loading || state.loadingMore || !state.hasMore || state.ownerUid <= 0L) return
            mutableState.update { it.copy(loadingMore = true, loadMoreError = null) }
            requestPage(state.ownerUid, state.page + 1, generation)
        }

        private fun requestPage(
            ownerUid: Long,
            page: Int,
            requestGeneration: Long,
        ): Deferred<Boolean> {
            val request =
                viewModelScope.async {
                    try {
                        val result = withTimeout(20_000L) { repository.getPurchasedCourses(page, 20) }
                        currentCoroutineContext().ensureActive()
                        if (generation != requestGeneration ||
                            mutableState.value.ownerUid != ownerUid
                        ) {
                            return@async false
                        }
                        val previous = mutableState.value.courses
                        check(page == 1 || result.data.orEmpty().isNotEmpty() || previous.size >= result.total) {
                            "课程分页返回空列表但尚未达到总数"
                        }
                        check(
                            page == 1 ||
                                result.data.orEmpty().isEmpty() ||
                                result.data.orEmpty().any { item ->
                                    previous.none { it.courseId == item.courseId }
                                },
                        ) { "课程分页未返回新内容" }
                        mutableState.update { current ->
                            val courses =
                                ((if (page == 1) emptyList() else current.courses) + result.data.orEmpty())
                                    .distinctBy { it.courseId }
                            current.copy(
                                courses = courses,
                                loading = false,
                                loaded = true,
                                loadingMore = false,
                                error = null,
                                loadMoreError = null,
                                page = page,
                                total = result.total,
                                hasMore = result.data.orEmpty().isNotEmpty() && courses.size < result.total,
                            )
                        }
                        true
                    } catch (error: AuthFailureException) {
                        if (generation == requestGeneration) {
                            mutableState.value = MyCoursesUiState(ownerUid = ownerUid, loginRequired = true)
                        }
                        false
                    } catch (error: TimeoutCancellationException) {
                        reportFailure(error, page, requestGeneration)
                        false
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        reportFailure(error, page, requestGeneration)
                        false
                    } finally {
                        if (generation == requestGeneration && mutableState.value.ownerUid == ownerUid) {
                            mutableState.update { it.copy(loading = false, loadingMore = false) }
                        }
                    }
                }
            loadJob = request
            return request
        }

        private fun reportFailure(
            error: Exception,
            page: Int,
            requestGeneration: Long,
        ) {
            if (generation != requestGeneration) return
            mutableState.update {
                it.copy(
                    loading = false,
                    loadingMore = false,
                    error = if (page == 1) error.message ?: "课程加载失败" else it.error,
                    loadMoreError = if (page > 1) error.message ?: "课程加载失败" else null,
                )
            }
        }
    }
