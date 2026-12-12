package dev.frost819.newbv.player.impl.exo

import com.google.common.truth.Truth.assertThat
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException

class TrackCdnInterceptorTest {
    private val primary = "https://a.example/stream.m4s?source=one"
    private val backup = "https://b.example/stream.m4s?source=two"
    private val requests = mutableListOf<Request>()

    private fun client(
        urls: List<String>,
        answer: (Interceptor.Chain) -> Int,
    ): OkHttpClient =
        OkHttpClient
            .Builder()
            .addInterceptor(TrackCdnInterceptor(urls))
            .addInterceptor { chain ->
                requests.add(chain.request())
                Response
                    .Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(answer(chain))
                    .message("test")
                    .body("test".toResponseBody())
                    .build()
            }.build()

    private fun OkHttpClient.fetch(url: String = primary): Int {
        val request =
            Request
                .Builder()
                .url(url)
                .header("Range", "bytes=12345-")
                .header("Referer", "https://www.bilibili.com")
                .header("Authorization", "test")
                .header("Cookie", "test")
                .build()
        return newCall(request).execute().use { it.code }
    }

    @Test
    fun `TLS failure switches the same range once and remembers the working node for this track`() {
        val video =
            client(listOf(primary, backup)) {
                if (it.request().url.host == "a.example") throw SSLHandshakeException("peer closed")
                206
            }
        val audio = client(listOf(primary, backup)) { 206 }
        assertThat(video.fetch()).isEqualTo(206)
        assertThat(video.fetch()).isEqualTo(206)
        assertThat(audio.fetch()).isEqualTo(206)
        assertThat(requests.map { it.url.toString() }).containsExactly(primary, backup, backup, primary).inOrder()
        val retry = requests[1]
        assertThat(retry.header("Range")).isEqualTo("bytes=12345-")
        assertThat(retry.header("Referer")).isEqualTo("https://www.bilibili.com")
        assertThat(retry.header("Cookie")).isNull()
        assertThat(retry.header("Authorization")).isNull()
    }

    @Test
    fun `rejects insecure and duplicate backups and limits attempts`() {
        val urls = listOf(primary, "http://b.example/file", primary, backup, "https://c.example/", "https://d.example/")
        val client = client(urls) { throw SocketTimeoutException() }
        assertThrows<SocketTimeoutException> { client.fetch() }
        assertThat(requests.map { it.url.host }).containsExactly("a.example", "b.example", "c.example").inOrder()
    }

    @Test
    fun `leaves unrelated requests and access denials alone`() {
        val client = client(listOf(primary, backup)) { if (it.request().url.host == "a.example") 403 else 503 }
        assertThat(client.fetch()).isEqualTo(403)
        assertThat(client.fetch("https://other.example/index")).isEqualTo(503)
        assertThat(requests).hasSize(2)
    }

    @Test
    fun `transient status tries backup while cancellation stops immediately`() {
        val available = client(listOf(primary, backup)) { if (requests.size == 1) 503 else 206 }
        assertThat(available.fetch()).isEqualTo(206)
        val canceled =
            client(listOf(primary, backup)) {
                it.call().cancel()
                throw SocketTimeoutException()
            }
        assertThrows<SocketTimeoutException> { canceled.fetch() }
        assertThat(requests).hasSize(3)
    }
}
