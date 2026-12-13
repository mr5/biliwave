package dev.frost819.newbv.biliapi.repositories

import dev.frost819.newbv.biliapi.grpc.utils.generateChannel
import io.grpc.ManagedChannel

/**
 * 管理当前账号使用的 App gRPC channel。
 *
 * Web 请求不依赖此类。账号或 access_token 变化时必须重建 channel，避免继续使用旧账号
 * 的 authorization metadata。
 */
class ChannelRepository internal constructor(
    private val createChannel: (String, String) -> ManagedChannel,
) {
    constructor() : this({ key, buvid -> generateChannel(key, buvid) })

    private var channel: Lazy<ManagedChannel>? = null

    /** 预热和请求共用同一条连接，切换账号后不会再初始化旧连接。 */
    @get:Synchronized
    val defaultChannel: ManagedChannel?
        get() = channel?.value

    @Synchronized
    fun warmUp() {
        channel?.value
    }

    /**
     * 使用新的 App 凭证初始化 channel。
     *
     * @param accessKey 当前账号的 access_token。
     * @param buvid 当前设备 buvid。
     * @throws IllegalArgumentException access token 或 buvid 为空。
     */
    @Synchronized
    fun initDefaultChannel(
        accessKey: String,
        buvid: String,
    ) {
        require(accessKey.isNotBlank()) { "access_token is empty" }
        require(buvid.isNotBlank()) { "buvid is empty" }
        close()
        channel = lazy { createChannel(accessKey, buvid) }
    }

    /**
     * 关闭当前 channel 并清除引用。
     *
     * 账号退出登录或切换账号时调用，避免 gRPC 工作线程泄漏。
     */
    @Synchronized
    fun close() {
        val previous = channel
        channel = null
        if (previous != null && previous.isInitialized()) previous.value.shutdownNow()
    }

    /**
     * 获取已初始化的 channel。
     *
     * @return 当前 channel。
     * @throws IllegalStateException 未初始化 App gRPC channel。
     */
    fun requireDefaultChannel(): ManagedChannel =
        defaultChannel ?: throw IllegalStateException("App gRPC channel is not initialized")
}
