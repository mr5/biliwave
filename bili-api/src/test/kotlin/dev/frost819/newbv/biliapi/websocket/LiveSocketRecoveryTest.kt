package dev.frost819.newbv.biliapi.websocket

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.http.entity.live.DanmuInfoData
import dev.frost819.newbv.biliapi.http.entity.live.HostListItem
import dev.frost819.newbv.biliapi.http.entity.live.OnlineRankCountEvent
import dev.frost819.newbv.biliapi.http.util.zlibCompress
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException
import java.nio.ByteBuffer

@OptIn(ExperimentalCoroutinesApi::class)
class LiveSocketRecoveryTest {
    private val info = DanmuInfoData("", 1, 0f, 0, 0, "test", listOf(HostListItem("example.org", 0, 443, 0)))
    private val event = packet("""{"cmd":"ONLINE_RANK_COUNT","data":{"count":7}}""".toByteArray())

    @Test
    fun `initial offline and synchronous dial failures back off before recovery`() =
        runTest {
            val socket = mockk<WebSocket>(relaxed = true)
            var requests = 0
            var attempts = 0
            val events =
                LiveDataWebSocket.connect(
                    roomId = 1,
                    fetch = {
                        if (++requests == 1) throw IOException("offline")
                        info
                    },
                    open = { _, listener ->
                        if (++attempts == 1) throw IOException("dial")
                        listener.onMessage(socket, byteArrayOf(0).toByteString())
                        listener.onMessage(socket, event.toByteString())
                        socket
                    },
                )
            assertThat((events.first() as OnlineRankCountEvent).count).isEqualTo(7)
            assertThat(testScheduler.currentTime).isEqualTo(3000L)
            assertThat(requests).isEqualTo(2)
            verify(exactly = 1) { socket.cancel() }
        }

    @Test
    fun `silent connection times out and leaving stops retries`() =
        runTest {
            val socket = mockk<WebSocket>(relaxed = true)
            var attempts = 0
            val job =
                LiveDataWebSocket
                    .connect(1, { info }) { _, _ ->
                        attempts++
                        socket
                    }.launchIn(this)
            advanceTimeBy(7000)
            runCurrent()
            job.cancelAndJoin()
            advanceTimeBy(60_000)
            assertThat(attempts).isEqualTo(2)
            verify(exactly = 2) { socket.cancel() }
        }

    @Test
    fun `rejected credentials are refreshed and heartbeats start only after authentication`() =
        runTest {
            val socket = mockk<WebSocket>(relaxUnitFun = true)
            val sent = mutableListOf<ByteString>()
            every { socket.send(capture(sent)) } returns true
            var fetches = 0
            lateinit var connection: WebSocketListener
            val job =
                LiveDataWebSocket
                    .connect(1, { info.copy(token = "token-${++fetches}") }) { _, listener ->
                        connection = listener
                        listener.onOpen(socket, mockk())
                        socket
                    }.launchIn(backgroundScope)
            runCurrent()
            assertThat(sent.single().substring(16).utf8()).contains("token-1")
            val rejected = connection
            rejected.onMessage(socket, authReply(1))
            advanceTimeBy(1000)
            runCurrent()
            assertThat(sent.last().substring(16).utf8()).contains("token-2")

            connection.onMessage(socket, authReply(0))
            // Late close callbacks from the rejected connection must not interrupt its replacement.
            rejected.onClosing(socket, 1000, "")
            rejected.onClosed(socket, 1000, "")
            advanceTimeBy(30_000)
            assertThat(sent).hasSize(2)
            runCurrent()
            assertThat(sent.map { it.asByteBuffer().getInt(8) }).containsExactly(7, 7, 2).inOrder()

            connection.onFailure(socket, IOException("offline"), null)
            advanceTimeBy(1000)
            runCurrent()
            assertThat(sent).hasSize(4)
            assertThat(sent.last().substring(16).utf8()).contains("token-2")
            assertThat(fetches).isEqualTo(2)
            job.cancelAndJoin()
            verify(exactly = 3) { socket.cancel() }
        }

    private fun authReply(code: Int) =
        packet("""{"code":$code}""".toByteArray(), version = 1, operation = 8).toByteString()

    @Test
    fun `compressed messages have a shared depth and packet budget and errors are local`() {
        val batch = packet((event + event).zlibCompress(), 2)
        assertThat(LiveDataWebSocket.handlePacketBytes(batch)).hasSize(2)
        var nested = batch
        repeat(4) { nested = packet(nested.zlibCompress(), 2) }
        assertThrows<IllegalArgumentException> { LiveDataWebSocket.handlePacketBytes(nested) }
        val repeated = ByteBuffer.allocate(4097 * 16)
        repeat(4097) { repeated.put(packet(byteArrayOf())) }
        assertThrows<IllegalArgumentException> { LiveDataWebSocket.handlePacketBytes(repeated.array()) }
        assertThrows<IllegalArgumentException> { LiveDataWebSocket.handlePacketBytes(batch.copyOf(batch.size - 1)) }
        assertThat(LiveDataWebSocket.handlePacketBytes(event)).hasSize(1)
    }

    private fun packet(
        data: ByteArray,
        version: Short = 0,
        operation: Int = 5,
    ): ByteArray =
        ByteBuffer
            .allocate(16 + data.size)
            .putInt(16 + data.size)
            .putShort(16)
            .putShort(version)
            .putInt(operation)
            .putInt(1)
            .put(data)
            .array()
}
