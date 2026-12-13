package dev.frost819.newbv.app.viewmodel.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.data.AccountRepositoryImpl
import dev.frost819.newbv.biliapi.entity.login.QrLoginResult
import dev.frost819.newbv.biliapi.entity.login.QrLoginState
import dev.frost819.newbv.biliapi.repositories.LoginRepository
import dev.frost819.newbv.data.datastore.AuthData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 扫码登录 UI 状态。
 *
 * @property state QR 登录状态机当前状态。
 * @property qrUrl 二维码内容 URL（用于渲染二维码图片）。
 * @property errorMessage 错误信息（仅 Error 状态有值）。
 */
data class QrLoginUiState(
    val state: QrLoginState = QrLoginState.Ready,
    val qrUrl: String = "",
    val errorMessage: String = "",
)

/** 一个任务负责取码、轮询和保存，只有持久化完成后才显示成功。 */
@HiltViewModel
class LoginViewModel
    @Inject
    constructor(
        private val loginRepository: LoginRepository,
        private val accountRepository: AccountRepositoryImpl,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(QrLoginUiState())
        val uiState: StateFlow<QrLoginUiState> = _uiState.asStateFlow()
        private var loginJob: Job? = null

        fun requestAppQrCode() = requestQrCode(isApp = true)

        fun requestWebQrCode() = requestQrCode(isApp = false)

        private fun requestQrCode(isApp: Boolean) {
            cancelPolling()
            _uiState.value = QrLoginUiState(state = QrLoginState.RequestingQRCode)
            loginJob =
                viewModelScope.launch {
                    var failureMessage = "请求二维码失败，请重试"
                    try {
                        val qr = if (isApp) loginRepository.requestAppQrLogin() else loginRepository.requestWebQrLogin()
                        ensureActive()
                        _uiState.value = QrLoginUiState(state = QrLoginState.WaitingForScan, qrUrl = qr.url)
                        failureMessage = "检查登录状态失败，请重试"
                        val result = poll(qr.key, isApp)
                        if (result.state == QrLoginState.Expired) {
                            _uiState.update { it.copy(state = QrLoginState.Expired) }
                            return@launch
                        }
                        failureMessage = "登录信息不完整，请重新扫码"
                        val cookie = checkNotNull(result.cookies)
                        val auth =
                            AuthData(
                                uid = cookie.dedeUserId,
                                uidCkMd5 = cookie.dedeUserIdCkMd5,
                                sid = cookie.sid,
                                biliJct = cookie.biliJct,
                                sessData = cookie.sessData,
                                tokenExpiredDate = cookie.expiredDate.time,
                                accessToken = result.accessToken.orEmpty(),
                                refreshToken = result.refreshToken.orEmpty(),
                            )
                        failureMessage = "保存账号失败，请重试"
                        accountRepository.addUser(auth)
                        ensureActive()
                        _uiState.value = QrLoginUiState(state = QrLoginState.Success)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        ensureActive()
                        _uiState.value = QrLoginUiState(state = QrLoginState.Error, errorMessage = failureMessage)
                    }
                }
        }

        private suspend fun poll(
            key: String,
            isApp: Boolean,
        ): QrLoginResult {
            while (true) {
                delay(1000)
                val result =
                    if (isApp) {
                        loginRepository.checkAppQrLoginState(key)
                    } else {
                        loginRepository.checkWebQrLoginState(key)
                    }
                currentCoroutineContext().ensureActive()
                when (result.state) {
                    QrLoginState.WaitingForScan, QrLoginState.WaitingForConfirm ->
                        _uiState.update { it.copy(state = result.state) }
                    QrLoginState.Expired, QrLoginState.Success -> return result
                    else -> error("Unexpected QR login state")
                }
            }
        }

        /**
         * 取消轮询。
         *
         * 在页面退出或重新请求二维码时调用。
         */
        fun cancelPolling() {
            loginJob?.cancel()
            loginJob = null
        }

        /**
         * 重置为初始状态。
         *
         * 用户在 Expired/Error 状态下重新请求二维码前调用。
         */
        fun reset() {
            cancelPolling()
            _uiState.value = QrLoginUiState()
        }
    }
