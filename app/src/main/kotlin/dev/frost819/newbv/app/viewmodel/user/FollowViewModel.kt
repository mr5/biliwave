package dev.frost819.newbv.app.viewmodel.user

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.user.FollowedUser
import dev.frost819.newbv.biliapi.repositories.UserRepository
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

private const val LOAD_TIMEOUT_MS = 30_000L

/**
 * 关注列表页 UiState。
 */
data class FollowUiState(
    val mid: Long = 0L,
    val users: List<FollowedUser> = emptyList(),
    val loading: Boolean = false,
    val error: Boolean = false,
    val hasMore: Boolean = false,
)

/**
 * 关注列表 ViewModel。
 *
 * 分页加载关注列表。续页失败保留之前的内容和失败页码。
 *
 * @param userRepository 用户数据仓库。
 */
@HiltViewModel
class FollowViewModel
    @Inject
    constructor(
        private val userRepository: UserRepository,
    ) : ViewModel() {
        private val logger = Loggers.get("FollowViewModel")

        private fun prefApiType(): ApiType =
            if (Prefs.apiType == dev.frost819.newbv.data.datastore.ApiType.App) ApiType.App else ApiType.Web

        private val _uiState = MutableStateFlow(FollowUiState())
        val uiState: StateFlow<FollowUiState> = _uiState.asStateFlow()
        private var loadJob: Job? = null
        private var loadSerial = 0L
        private var nextPage = 1

        /** 加载真实关注列表；已有结果或相同请求正在进行时保持当前页面。 */
        fun init(mid: Long) {
            if (_uiState.value.mid == mid && (_uiState.value.users.isNotEmpty() || _uiState.value.loading)) return
            refresh(mid)
        }

        fun refresh(mid: Long) {
            nextPage = 1
            _uiState.value = FollowUiState(mid = mid)
            load(mid)
        }

        fun loadMore() {
            val state = _uiState.value
            if (state.hasMore && !state.loading) load(state.mid)
        }

        private fun load(mid: Long) {
            val page = nextPage
            _uiState.update { it.copy(loading = true, error = false) }
            loadJob?.cancel()
            val serial = ++loadSerial
            loadJob =
                viewModelScope.launch {
                    runCatching {
                        withTimeout(LOAD_TIMEOUT_MS) {
                            userRepository.getFollowedUsers(mid, prefApiType(), page)
                        }
                    }.onSuccess { response ->
                        currentCoroutineContext().ensureActive()
                        if (serial != loadSerial || _uiState.value.mid != mid) return@onSuccess
                        val existing = _uiState.value.users
                        val seen = existing.mapTo(mutableSetOf()) { it.mid }
                        val additions = response.users.filter { it.mid > 0L && seen.add(it.mid) }
                        nextPage++
                        _uiState.update {
                            it.copy(
                                users = existing + additions,
                                loading = false,
                                error = false,
                                hasMore = response.hasMore,
                            )
                        }
                    }.onFailure { error ->
                        if (error is CancellationException && error !is TimeoutCancellationException) {
                            throw error
                        }
                        logger.error(error) { "Failed to load followed users" }
                        if (serial != loadSerial || _uiState.value.mid != mid) return@onFailure
                        _uiState.update { it.copy(loading = false, error = true) }
                    }
                }
        }
    }
