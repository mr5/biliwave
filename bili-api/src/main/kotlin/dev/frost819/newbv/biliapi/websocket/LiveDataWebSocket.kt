package dev.frost819.newbv.biliapi.websocket

import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.biliapi.http.BiliLiveHttpApi
import dev.frost819.newbv.biliapi.http.entity.live.DanmakuEvent
import dev.frost819.newbv.biliapi.http.entity.live.DanmuInfoData
import dev.frost819.newbv.biliapi.http.entity.live.HostListItem
import dev.frost819.newbv.biliapi.http.entity.live.InteractType
import dev.frost819.newbv.biliapi.http.entity.live.InteractWordEvent
import dev.frost819.newbv.biliapi.http.entity.live.LiveEvent
import dev.frost819.newbv.biliapi.http.entity.live.OnlineRankCountEvent
import dev.frost819.newbv.biliapi.http.entity.live.WatchedChangeEvent
import dev.frost819.newbv.biliapi.http.util.brotliDecompress
import dev.frost819.newbv.biliapi.http.util.zlibDecompress
import dev.frost819.newbv.biliapi.util.BiliLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * 直播弹幕 WebSocket 连接管理器。
 *
 * 使用 OkHttp WebSocket 直接连接 B 站直播弹幕服务器，
 * 接收实时弹幕事件。包含自动重连机制。
 *
 * **设计要点**（参考 blbl 项目 `LiveMessageClient`）：
 * - token 只在首次连接时通过 `getLiveDanmuInfo` 获取一次，后续重连复用缓存 token，
 *   避免频繁调用 WBI 签名接口触发风控。
 * - 重连时轮换 host，避免一直连接同一个已断开的服务器。
 * - 指数退避：1s → 2s → 4s → 8s → 10s 封顶。
 * - 6 秒 auth 超时检测，超时触发重连。
 * - 如果 auth 返回非 0 code（token 可能过期），下次重连时重新获取 token。
 *
 * 调用方通过取消收集 [Flow] 来断开连接。
 */
object LiveDataWebSocket {
    private const val MAX_BATCH_BYTES = 4 * 1024 * 1024
    private const val MAX_PACKETS = 4096
    private const val MAX_NESTING = 4
    private const val OP_HEARTBEAT = 2
    private const val OP_MESSAGE = 5
    private const val OP_AUTH = 7
    private const val OP_AUTH_REPLY = 8

    private val logger = BiliLogger

    private val json = Json { ignoreUnknownKeys = true }

    private val wsClient by lazy {
        OkHttpClient
            .Builder()
            .pingInterval(30, TimeUnit.SECONDS)
            .build()
    }

    private const val WEB_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36"

    private val seq = AtomicInteger(1)

    fun connectLiveEvent(roomId: Int): Flow<LiveEvent> =
        connect(
            roomId,
            fetch = { BiliLiveHttpApi.getLiveDanmuInfo(roomId).getResponseData() },
            open = wsClient::newWebSocket,
        )

    internal fun connect(
        roomId: Int,
        fetch: suspend () -> DanmuInfoData,
        open: (Request, WebSocketListener) -> WebSocket,
    ): Flow<LiveEvent> =
        channelFlow {
            var info: DanmuInfoData? = null
            var hostIndex = 0
            var backoffMs = 1000L
            while (isActive) {
                try {
                    val current =
                        info ?: fetch().let { data ->
                            val hosts = data.hostList.filter { it.wssPort in 1..65535 && it.host.isNotBlank() }
                            check(hosts.isNotEmpty() && data.token.isNotBlank()) { "Invalid live connection info" }
                            data.copy(hostList = hosts).also { info = it }
                        }
                    val host = current.hostList[hostIndex]
                    hostIndex = (hostIndex + 1) % current.hostList.size
                    when (runConnection(roomId, current.token, host, open)) {
                        ConnectionResult.REJECTED -> {
                            info = null
                            hostIndex = 0
                        }
                        ConnectionResult.AUTHENTICATED -> backoffMs = 1000L
                        ConnectionResult.FAILED -> Unit
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    logger.warn { "Live danmaku connection failed, retrying" }
                }
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(10_000L)
            }
        }

    private enum class ConnectionResult { AUTHENTICATED, REJECTED, FAILED }

    private suspend fun ProducerScope<LiveEvent>.runConnection(
        roomId: Int,
        token: String,
        host: HostListItem,
        open: (Request, WebSocketListener) -> WebSocket,
    ): ConnectionResult {
        val authBody =
            buildJsonObject {
                put("uid", BiliHttpApi.mid ?: 0L)
                put("roomid", roomId)
                put("protover", 3)
                put("platform", "web")
                put("type", 2)
                put("key", token)
            }.toString().toByteArray()
        val request =
            Request
                .Builder()
                .url("wss://${host.host}:${host.wssPort}/sub")
                .header("User-Agent", WEB_USER_AGENT)
                .header("Referer", "https://live.bilibili.com/")
                .header("Origin", "https://www.bilibili.com")
                .build()
        val auth = CompletableDeferred<ConnectionResult>()
        val disconnected = CompletableDeferred<Unit>()
        val listener =
            object : WebSocketListener() {
                fun disconnect() {
                    disconnected.complete(Unit)
                    auth.complete(ConnectionResult.FAILED)
                }

                override fun onOpen(
                    webSocket: WebSocket,
                    response: Response,
                ) {
                    if (!disconnected.isCompleted && !webSocket.send(buildPacket(OP_AUTH, authBody))) disconnect()
                }

                override fun onMessage(
                    webSocket: WebSocket,
                    bytes: ByteString,
                ) {
                    if (disconnected.isCompleted || bytes.size > MAX_BATCH_BYTES) return
                    try {
                        for (event in handlePacketBytes(bytes.toByteArray())) {
                            if (disconnected.isCompleted) return
                            when (event) {
                                AuthSuccessSignal -> auth.complete(ConnectionResult.AUTHENTICATED)
                                is AuthFailedSignal -> auth.complete(ConnectionResult.REJECTED)
                                else -> trySend(event)
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        logger.warn { "Skipping malformed live danmaku packet" }
                    }
                }

                override fun onClosing(
                    webSocket: WebSocket,
                    code: Int,
                    reason: String,
                ) = disconnect()

                override fun onClosed(
                    webSocket: WebSocket,
                    code: Int,
                    reason: String,
                ) = disconnect()

                override fun onFailure(
                    webSocket: WebSocket,
                    t: Throwable,
                    response: Response?,
                ) = disconnect()
            }
        val socket = open(request, listener)
        try {
            val result = withTimeoutOrNull(6000L) { auth.await() } ?: ConnectionResult.FAILED
            if (result == ConnectionResult.AUTHENTICATED) {
                val heartbeat = buildPacket(OP_HEARTBEAT, "[object Object]".toByteArray())
                while (withTimeoutOrNull(30_000L) { disconnected.await() } == null) {
                    if (!socket.send(heartbeat)) break
                }
            }
            return result
        } finally {
            listener.disconnect()
            socket.cancel()
        }
    }

    private fun buildPacket(
        op: Int,
        body: ByteArray,
    ): ByteString {
        val total = 16 + body.size
        val buf = ByteBuffer.allocate(total).order(ByteOrder.BIG_ENDIAN)
        buf.putInt(total)
        buf.putShort(16)
        buf.putShort(1)
        buf.putInt(op)
        buf.putInt(seq.getAndIncrement())
        buf.put(body)
        return buf.array().toByteString()
    }

    /**
     * 解析 WebSocket 帧中的所有协议包，返回事件列表。
     *
     * 对于认证响应（OP_AUTH_REPLY），返回 [AuthSuccessSignal] 信号。
     * 对于普通消息（OP_MESSAGE），解压后解析 CMD 事件。
     */
    internal fun handlePacketBytes(bytes: ByteArray): List<LiveEvent> {
        require(bytes.size <= MAX_BATCH_BYTES)
        val result = mutableListOf<LiveEvent>()
        var remaining = MAX_BATCH_BYTES
        var packets = 0

        fun decode(
            data: ByteArray,
            depth: Int,
        ) {
            require(depth <= MAX_NESTING)
            var off = 0
            while (off < data.size) {
                require(data.size - off >= 16 && ++packets <= MAX_PACKETS)
                val packetLen = readInt(data, off)
                require(packetLen in 16..(data.size - off))
                val headerLen = readShort(data, off + 4)
                require(headerLen in 16..packetLen)
                val ver = readShort(data, off + 6)
                val op = readInt(data, off + 8)
                val body = data.copyOfRange(off + headerLen, off + packetLen)
                when (op) {
                    OP_MESSAGE ->
                        when (ver) {
                            0, 1 -> handleJsonMessage(body)?.let { result.add(it) }
                            2, 3 -> {
                                val nested =
                                    if (ver == 2) body.zlibDecompress(remaining) else body.brotliDecompress(remaining)
                                remaining -= nested.size
                                decode(nested, depth + 1)
                            }
                        }

                    OP_AUTH_REPLY -> {
                        val text = body.toString(Charsets.UTF_8).trim()
                        val response = json.parseToJsonElement(text).jsonObject
                        val code = response["code"]?.jsonPrimitive?.int ?: -1
                        result.add(if (code == 0) AuthSuccessSignal else AuthFailedSignal(code))
                    }
                }
                off += packetLen
            }
        }

        decode(bytes, 0)
        return result
    }

    private fun handleJsonMessage(body: ByteArray): LiveEvent? {
        val strData = body.toString(Charsets.UTF_8).trim()
        if (strData.isBlank()) return null
        val dataJson = runCatching { json.parseToJsonElement(strData).jsonObject }.getOrNull() ?: return null
        val cmd = dataJson["cmd"]?.jsonPrimitive?.content ?: return null

        if (cmd.startsWith("DANMU_MSG")) {
            return runCatching {
                val danmakuContent = dataJson["info"]!!.jsonArray[1].jsonPrimitive.content
                val senderMid =
                    dataJson["info"]!!
                        .jsonArray[2]
                        .jsonArray[0]
                        .jsonPrimitive.long
                val senderUsername =
                    dataJson["info"]!!
                        .jsonArray[2]
                        .jsonArray[1]
                        .jsonPrimitive.content
                var medalLevel: Int? = null
                var medalName: String? = null
                runCatching {
                    medalLevel =
                        dataJson["info"]
                            ?.jsonArray
                            ?.get(3)
                            ?.jsonArray
                            ?.get(0)
                            ?.jsonPrimitive
                            ?.int
                    medalName =
                        dataJson["info"]
                            ?.jsonArray
                            ?.get(3)
                            ?.jsonArray
                            ?.get(1)
                            ?.jsonPrimitive
                            ?.content
                }
                DanmakuEvent(
                    content = danmakuContent,
                    mid = senderMid,
                    username = senderUsername,
                    medalName = medalName,
                    medalLevel = medalLevel,
                )
            }.getOrNull()
        }

        return runCatching {
            when (cmd) {
                "INTERACT_WORD" -> {
                    val data = dataJson["data"]!!.jsonObject
                    val uid = data["uid"]!!.jsonPrimitive.long
                    val uname = data["uname"]?.jsonPrimitive?.content ?: ""
                    val msgType = data["msg_type"]?.jsonPrimitive?.int ?: 1
                    InteractType.fromCode(msgType)?.let {
                        InteractWordEvent(uid = uid, uname = uname, interactType = it)
                    }
                }

                "ONLINE_RANK_COUNT" -> {
                    val data = dataJson["data"]?.jsonObject
                    OnlineRankCountEvent(count = data?.get("count")?.jsonPrimitive?.int ?: 0)
                }

                "WATCHED_CHANGE" -> {
                    val data = dataJson["data"]?.jsonObject
                    WatchedChangeEvent(
                        num = data?.get("num")?.jsonPrimitive?.int ?: 0,
                        textLarge = data?.get("text_large")?.jsonPrimitive?.content ?: "",
                        textSmall = data?.get("text_small")?.jsonPrimitive?.content ?: "",
                    )
                }

                else -> null
            }
        }.getOrNull()
    }

    private fun readInt(
        bytes: ByteArray,
        offset: Int,
    ): Int = ByteBuffer.wrap(bytes, offset, 4).order(ByteOrder.BIG_ENDIAN).int

    private fun readShort(
        bytes: ByteArray,
        offset: Int,
    ): Int =
        ByteBuffer
            .wrap(bytes, offset, 2)
            .order(ByteOrder.BIG_ENDIAN)
            .short
            .toInt() and 0xFFFF

    /** 认证成功的内部信号事件，不对外暴露。 */
    private object AuthSuccessSignal : LiveEvent

    /** 认证失败的内部信号事件，不对外暴露。用于通知重连逻辑需要重新获取 token。 */
    private data class AuthFailedSignal(
        val code: Int,
    ) : LiveEvent
}
