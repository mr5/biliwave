package dev.frost819.newbv.app.viewmodel.settings

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.network.HttpServer
import dev.frost819.newbv.core.log.CrashHandler
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class LogViewerViewModelTest {
    private val server = mockk<HttpServer>()
    private val handler = mockk<CrashHandler>()
    private val file = File("logs_crash_v2_one.log")

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { handler.listManualLogs() } returns emptyList()
        every { handler.listCrashLogs() } returns listOf(file)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `refresh preserves active share and stop cancels the server`() =
        runBlocking {
            val model = LogViewerViewModel(server, handler)
            withTimeout(5000) { model.uiState.first { it.logFiles.isNotEmpty() } }
            model.toggleSharing(File("unknown"))
            verify(exactly = 0) { server.share(any()) }
            var closed = false
            every { server.share(file) } returns
                flow {
                    emit("address")
                    try {
                        awaitCancellation()
                    } finally {
                        closed = true
                    }
                }
            model.toggleSharing(file)
            every { handler.listManualLogs() } returns listOf(File("manual"))
            model.refreshLogs()
            val state = withTimeout(5000) { model.uiState.first { it.logFiles.size == 2 } }
            assertThat(state.shareUrl).isEqualTo("address")
            model.toggleSharing(file)
            assertThat(closed).isTrue()
            assertThat(model.uiState.value.sharedFile).isNull()
            assertThat(model.uiState.value.shareUrl).isNull()
        }

    @Test
    fun `startup failure clears address and preserves log files`() =
        runBlocking {
            val model = LogViewerViewModel(server, handler)
            withTimeout(5000) { model.uiState.first { it.logFiles.isNotEmpty() } }
            every { server.share(file) } returns flow { error("unavailable") }
            model.toggleSharing(file)
            val state = model.uiState.value
            assertThat(state.shareFailed).isTrue()
            assertThat(state.logFiles).containsExactly(file)
            assertThat(state.shareUrl).isNull()
            assertThat(state.sharedFile).isNull()
        }
}
