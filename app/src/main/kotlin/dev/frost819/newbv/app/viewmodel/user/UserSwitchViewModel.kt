package dev.frost819.newbv.app.viewmodel.user

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.data.AccountRepositoryImpl
import dev.frost819.newbv.data.db.entity.UserEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 账号管理 UI 状态。
 *
 * @property loading 是否正在加载。
 * @property users 用户列表。
 * @property currentUid 当前登录用户 UID（0 表示未登录）。
 */
data class UserSwitchUiState(
    val loading: Boolean = true,
    val users: List<UserEntity> = emptyList(),
    val currentUid: Long = 0L,
    val deleting: UserEntity? = null,
    val saving: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * 账号管理 ViewModel。
 *
 * 负责加载已登录的账户列表、切换账户、删除账户。
 *
 * @property accountRepository 账户仓库。
 */
@HiltViewModel
class UserSwitchViewModel
    @Inject
    constructor(
        private val accountRepository: AccountRepositoryImpl,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(UserSwitchUiState())
        val uiState: StateFlow<UserSwitchUiState> = _uiState.asStateFlow()

        private var refreshJob: Job? = null

        init {
            updateData()
        }

        fun updateData() {
            if (_uiState.value.saving || refreshJob?.isActive == true) return
            refreshJob =
                viewModelScope.launch {
                    try {
                        val users = accountRepository.getAllUsers()
                        _uiState.update {
                            it.copy(
                                loading = false,
                                users = users,
                                currentUid = accountRepository.currentUid(),
                                deleting = it.deleting?.takeIf(users::contains),
                                errorMessage = null,
                            )
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        _uiState.update { it.copy(loading = false, errorMessage = "账号列表加载失败，请重试") }
                    }
                }
        }

        fun switchUser(user: UserEntity) {
            if (_uiState.value.deleting != null) return
            save("切换账号失败，请重试") { accountRepository.setCurrentUser(user) }
        }

        fun requestDelete(user: UserEntity) {
            _uiState.update {
                if (it.saving || it.deleting != null || user !in it.users) return@update it
                it.copy(deleting = user, errorMessage = null)
            }
        }

        fun cancelDelete() {
            _uiState.update { if (it.saving) it else it.copy(deleting = null, errorMessage = null) }
        }

        fun confirmDelete() {
            val user = _uiState.value.deleting ?: return
            save("移除账号失败，请重试") { accountRepository.deleteUser(user) }
        }

        private fun save(
            failure: String,
            action: suspend () -> Unit,
        ) {
            if (_uiState.value.saving) return
            refreshJob?.cancel()
            _uiState.update { it.copy(saving = true, errorMessage = null) }
            viewModelScope.launch {
                try {
                    action()
                    _uiState.update {
                        val removed = it.deleting
                        it.copy(
                            users = if (removed == null) it.users else it.users - removed,
                            currentUid = accountRepository.currentUid(),
                            deleting = null,
                            saving = false,
                        )
                    }
                    updateData()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    _uiState.update { it.copy(saving = false, errorMessage = failure) }
                }
            }
        }
    }
