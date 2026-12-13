package dev.frost819.newbv.app.network

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class HttpServerTest {
    @Test
    fun `only the chosen snapshot is available and cancellation revokes access`(
        @TempDir dir: File,
    ) = runBlocking {
        val file = File(dir, "selected.log").apply { writeText("safe") }
        val server = HttpServer { "127.0.0.1" }
        val ready = CompletableDeferred<String>()
        val job = launch { server.share(file).collect { ready.complete(it) } }
        val url = withTimeout(10_000) { ready.await() }
        try {
            file.writeText("SECRET")
            val base = url.substringBeforeLast("/")
            val blocked =
                listOf(
                    "/",
                    "/api/logs/list",
                    "/api/logs/selected.log",
                    "/api/logs/create-manual-and-download",
                    "/wrong",
                )
            for (path in blocked) {
                assertThat(status(base + path)).isEqualTo(404)
            }
            assertThat(URL(url).readText()).isEqualTo("safe")
        } finally {
            job.cancelAndJoin()
        }
        assertThat(runCatching { status(url) }.getOrNull()).isNotEqualTo(200)
    }

    @Test
    fun `expiry closes the listener and a new share gets a new credential`(
        @TempDir dir: File,
    ) = runBlocking {
        val file = File(dir, "selected.log").apply { writeText("safe") }
        val server = HttpServer(lifetimeMs = 150) { "127.0.0.1" }
        val first = server.share(file).single()
        val second = server.share(file).single()
        assertThat(first.substringAfterLast("/")).isNotEqualTo(second.substringAfterLast("/"))
        assertThat(runCatching { status(second) }.getOrNull()).isNotEqualTo(200)
    }

    private fun status(url: String): Int {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 1000
            connection.readTimeout = 1000
            connection.responseCode
        } finally {
            connection.disconnect()
        }
    }
}
