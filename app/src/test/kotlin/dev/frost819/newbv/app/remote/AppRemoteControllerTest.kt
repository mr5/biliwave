package dev.frost819.newbv.app.remote

import android.content.Context
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.network.InputState
import dev.frost819.newbv.app.network.RemoteCommandRequest
import dev.frost819.newbv.app.network.RemoteInputRequest
import dev.frost819.newbv.app.network.RemoteInputServer
import dev.frost819.newbv.app.network.RemoteInputSession
import dev.frost819.newbv.app.network.RemotePairingStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import java.util.concurrent.Executors

@OptIn(ExperimentalCoroutinesApi::class)
class AppRemoteControllerTest {
    @Test
    fun `loss replacement and background close listeners while denied audio does not interrupt input`() =
        runBlocking {
            val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
            Dispatchers.setMain(main)
            try {
                withTimeout(10_000) {
                    withContext(main) { exerciseController() }
                }
            } finally {
                Dispatchers.resetMain()
                main.close()
            }
        }

    private suspend fun exerciseController() {
        val context = mockk<Context>()
        every { context.getSystemService(any<String>()) } throws SecurityException()
        val server = mockk<RemoteInputServer>()
        val pairings = RemotePairingStore()
        val token = pairings.remember(null, "phone")
        val states = Channel<InputState>(Channel.UNLIMITED)
        val closed = Channel<String>(Channel.UNLIMITED)
        coEvery { server.open(any()) } coAnswers {
            val host = firstArg<String>()
            val state = InputState({ 0L }, muteSupported = false)
            states.send(state)
            RemoteInputSession(host, state) { closed.send(host) }
        }
        val addresses = MutableStateFlow<String?>("wired")
        val controller = AppRemoteController({ server }, { pairings }, context, mockk(relaxed = true))
        controller.setForeground(true, addresses)
        try {
            controller.uiState.first { it.url == "wired" }
            val state = states.receive()
            controller.setSearchSelected(true)
            var received = ""
            controller.attachInput(onText = { received = it })
            controller.updateInputState("", focused = true)
            val denied = RemoteCommandRequest("volumeUp") { true }
            state.commands.send(denied)
            assertThat(denied.acknowledgement.await()).isFalse()
            val text = RemoteInputRequest("draft") { true }
            state.requests.send(text)
            assertThat(text.acknowledgement.await()).isTrue()
            assertThat(received).isEqualTo("draft")

            addresses.value = "wifi"
            controller.uiState.first { it.url == "wifi" }
            assertThat(closed.receive()).isEqualTo("wired")
            addresses.value = null
            controller.uiState.first { it.error != null && it.url == null }
            assertThat(closed.receive()).isEqualTo("wifi")
            addresses.value = "recovered"
            controller.uiState.first { it.url == "recovered" }
            assertThat(pairings.isAuthorized(token)).isTrue()
        } finally {
            controller.setForeground(false, addresses)
        }
        assertThat(controller.uiState.value.url).isNull()
        assertThat(closed.receive()).isEqualTo("recovered")
    }
}
