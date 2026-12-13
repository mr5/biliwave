package dev.frost819.newbv.app.remote

import android.content.Context
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.frost819.newbv.app.network.RemoteInputServer
import dev.frost819.newbv.app.network.RemoteInputSession
import dev.frost819.newbv.app.network.RemotePairedDevice
import dev.frost819.newbv.app.network.RemotePairingStore
import dev.frost819.newbv.core.interaction.InteractionTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/** 手机输入入口的可展示状态；不向UI暴露浏览器长期配对凭证。 */
internal data class PhoneInputUiState(
    val url: String? = null,
    val pairingUrl: String? = null,
    val pairingCode: String? = null,
    val error: String? = null,
    val receivedCount: Long = 0,
    val pairedDevices: List<RemotePairedDevice> = emptyList(),
    val removingPairingId: String? = null,
    val pairingError: String? = null,
)

/**
 * 管理仅控制本应用的网页遥控与手机输入。
 *
 * Activity前台时提供固定入口，退后台关闭监听；文字另要求当前可见搜索框。
 * 所有请求在主线程实际派发或更新状态后确认，不在后台静默接收。
 */
@Singleton
class AppRemoteController
    @Inject
    constructor(
        private val serverProvider: Provider<RemoteInputServer>,
        private val pairingsProvider: Provider<RemotePairingStore>,
        @ApplicationContext private val context: Context,
        private val interactionTracker: InteractionTracker,
    ) {
        private val mutableUiState = MutableStateFlow(PhoneInputUiState())
        internal val uiState = mutableUiState.asStateFlow()
        private var session: RemoteInputSession? = null
        private var listeningJob: Job? = null
        private var networkJob: Job? = null
        private var foreground = false
        private var searchSelected = false
        private var inputReceiver: ((String) -> Unit)? = null
        private var inputCancel: (() -> Unit)? = null
        private var inputFocused = false
        private var inputText = ""
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        internal val keyDispatcher =
            AppRemoteKeyDispatcher(
                onDpadKey = interactionTracker::onDpadKey,
                onAvailabilityChanged = ::refreshControlAvailability,
            )
        private var generation = 0L

        /** Activity生命周期变化：退后台关闭端口；恢复时沿用固定网址与配对凭证。 */
        fun setForeground(
            active: Boolean,
            addresses: Flow<String?> = inputAddresses(context),
        ) {
            if (foreground == active) return
            foreground = active
            if (active) {
                networkJob =
                    scope.launch {
                        addresses.collect { address -> restart(address) }
                    }
            } else {
                networkJob?.cancel()
                networkJob = null
                generation++
                session?.setInputAvailable(false)
                session?.setControlAvailable(false)
                session = null
                listeningJob?.cancel()
                mutableUiState.value =
                    mutableUiState.value.copy(url = null, pairingUrl = null, pairingCode = null, error = null)
            }
        }

        /** 分类切换当帧撤销输入资格，不等待旧页面退出动画结束。 */
        fun setSearchSelected(selected: Boolean) {
            searchSelected = selected
            session?.setInputAvailable(foreground && searchSelected && inputFocused && inputReceiver != null)
        }

        /** 绑定当前可见搜索输入框；所有接收回调在主线程执行。 */
        fun attachInput(
            onText: (String) -> Unit,
            onCancel: () -> Unit = {},
        ) {
            inputReceiver = onText
            inputCancel = onCancel
            session?.setInputAvailable(foreground && searchSelected && inputFocused)
            if (foreground && listeningJob?.isActive != true) restart()
        }

        /** 取消当前搜索框接收资格，已保存的网页可继续查看“暂不可输入”状态。 */
        fun detachInput() {
            session?.setInputAvailable(false)
            inputReceiver = null
            inputCancel = null
            inputFocused = false
        }

        /** 发布当前编辑内容及真实焦点；未聚焦时网页收起输入区。 */
        fun updateInputState(
            text: String,
            focused: Boolean,
        ) {
            inputText = text
            inputFocused = focused
            session?.setInputState(text)
            session?.setInputAvailable(foreground && searchSelected && inputFocused && inputReceiver != null)
        }

        /** 打开或刷新二维码；已配对浏览器不受影响。 */
        fun refreshPairing() {
            val current = session
            if (current != null) {
                mutableUiState.value =
                    mutableUiState.value.copy(pairingUrl = current.refreshPairing(), pairingCode = current.pairingCode)
            } else if (foreground) {
                restart()
            }
        }

        /** 从电视端撤销一个浏览器；实际持久化成功后列表与网络授权同步失效。 */
        fun removePairing(id: String) {
            if (mutableUiState.value.removingPairingId != null) return
            mutableUiState.value = mutableUiState.value.copy(removingPairingId = id, pairingError = null)
            scope.launch {
                val removed =
                    runCatching {
                        withContext(Dispatchers.IO) { pairingsProvider.get().remove(id) }
                    }.isSuccess
                mutableUiState.value =
                    mutableUiState.value.copy(
                        removingPairingId = null,
                        pairingError = if (removed) null else "移除失败，请重试",
                    )
            }
        }

        private fun acceptsInput(expectedGeneration: Long): Boolean =
            foreground && searchSelected && inputFocused && generation == expectedGeneration

        private fun refreshControlAvailability() {
            session?.setControlAvailable(foreground && keyDispatcher.hasActiveWindow())
        }

        private fun restart(host: String? = null) {
            session?.setInputAvailable(false)
            session?.setControlAvailable(false)
            session = null
            val previous = listeningJob
            previous?.cancel()
            val currentGeneration = ++generation
            mutableUiState.value =
                mutableUiState.value.copy(url = null, pairingUrl = null, pairingCode = null, error = null)
            listeningJob =
                scope.launch {
                    withContext(NonCancellable) { previous?.cancelAndJoin() }
                    ensureActive()
                    var opened: RemoteInputSession? = null
                    try {
                        // Store the resource inside IO before returning: prompt cancellation must not
                        // discard an opened listener before the finally block can close it.
                        withContext(Dispatchers.IO) {
                            opened = serverProvider.get().open(host ?: localInputAddress(context))
                        }
                        val current = requireNotNull(opened)
                        session = current
                        current.setInputState(inputText)
                        current.setInputAvailable(foreground && searchSelected && inputFocused && inputReceiver != null)
                        mutableUiState.value =
                            mutableUiState.value.copy(
                                url = current.url,
                                pairingUrl = current.pairingUrl,
                                pairingCode = current.pairingCode,
                            )
                        refreshControlAvailability()
                        coroutineScope {
                            launch {
                                pairingsProvider.get().devices.collect { devices ->
                                    mutableUiState.value = mutableUiState.value.copy(pairedDevices = devices)
                                }
                            }
                            launch {
                                current.commands.collect { request ->
                                    if (foreground && generation == currentGeneration) {
                                        try {
                                            request.accept { command ->
                                                if (command == "cancelInput") {
                                                    check(searchSelected && inputFocused)
                                                    requireNotNull(inputCancel).invoke()
                                                    inputFocused = false
                                                    current.setInputAvailable(false)
                                                } else if (command in setOf("volumeUp", "volumeDown", "mute")) {
                                                    val audio =
                                                        context.getSystemService(
                                                            Context.AUDIO_SERVICE,
                                                        ) as AudioManager
                                                    val direction =
                                                        when (command) {
                                                            "volumeUp" -> AudioManager.ADJUST_RAISE
                                                            "volumeDown" -> AudioManager.ADJUST_LOWER
                                                            else -> {
                                                                check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                                                                AudioManager.ADJUST_TOGGLE_MUTE
                                                            }
                                                        }
                                                    audio.adjustStreamVolume(
                                                        AudioManager.STREAM_MUSIC,
                                                        direction,
                                                        AudioManager.FLAG_SHOW_UI,
                                                    )
                                                } else {
                                                    check(keyDispatcher.dispatch(command))
                                                }
                                            }
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            // A window change or denied audio operation only rejects this command.
                                            refreshControlAvailability()
                                        }
                                    }
                                }
                            }
                            current.received.collect { request ->
                                val receiver = inputReceiver
                                if (receiver != null && acceptsInput(currentGeneration)) {
                                    if (request.accept { text ->
                                            receiver(text)
                                            inputText = text
                                            current.setInputState(text)
                                        }
                                    ) {
                                        mutableUiState.value =
                                            mutableUiState.value.copy(
                                                receivedCount = mutableUiState.value.receivedCount + 1,
                                            )
                                    }
                                }
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        if (generation == currentGeneration) {
                            mutableUiState.value =
                                mutableUiState.value.copy(
                                    url = null,
                                    pairingUrl = null,
                                    pairingCode = null,
                                    error = "无法开启手机遥控，请检查电视网络或端口占用后重试",
                                )
                        }
                    } finally {
                        if (session === opened) session = null
                        withContext(NonCancellable + Dispatchers.IO) { opened?.close() }
                    }
                }
        }
    }

/** 只使用当前活动网络的IPv4地址，避免选中Wi-Fi Direct、失效网卡或回环地址。 */
internal fun localInputAddress(context: Context): String {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val network = manager.activeInputNetwork() ?: error("No active network")
    return manager
        .getLinkProperties(network)
        ?.linkAddresses
        ?.map { it.address }
        ?.filterIsInstance<Inet4Address>()
        ?.firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
        ?.hostAddress ?: error("No local IPv4 address")
}

/** Android 5 只能按活动网络类型匹配。多个连接同类型时不猜测，避免把遥控服务绑定到其他网卡。 */
@Suppress("DEPRECATION")
internal fun ConnectivityManager.activeInputNetwork(): Network? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) return activeNetwork
    val active = activeNetworkInfo?.takeIf { it.isConnected } ?: return null
    return allNetworks.singleOrNull { network ->
        val info = getNetworkInfo(network)
        info != null && info.isConnected && info.type == active.type
    }
}
