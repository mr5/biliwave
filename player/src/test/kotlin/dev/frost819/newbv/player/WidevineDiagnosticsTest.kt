package dev.frost819.newbv.player

import android.media.MediaDrm
import android.media.NotProvisionedException
import android.media.ResourceBusyException
import android.media.UnsupportedSchemeException
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentLinkedQueue

@Suppress("DEPRECATION")
class WidevineDiagnosticsTest {
    @Test
    fun sessionCheckClosesResourcesWithoutProvisioningOrRequestingKeys() {
        val drm = mockk<MediaDrm>(relaxed = true)
        val session = byteArrayOf(1)
        every { drm.getPropertyString("securityLevel") } returns "L1"
        every { drm.openSession() } returns session
        assertThat(inspectSession { drm }).isEqualTo(WidevineStatus(1, "会话可用"))
        every { drm.openSession() } throws mockk<NotProvisionedException>()
        assertThat(inspectSession { drm }).isEqualTo(WidevineStatus(1, "需要设备认证"))
        every { drm.openSession() } throws mockk<ResourceBusyException>()
        assertThat(inspectSession { drm }.session).contains("资源忙")
        every { drm.getPropertyString(any()) } throws IllegalStateException()
        every { drm.openSession() } throws IllegalStateException()
        assertThat(inspectSession { drm }).isEqualTo(WidevineStatus(0, "无法判断"))
        assertThat(inspectSession { throw mockk<UnsupportedSchemeException>() }.session).contains("不支持")
        verify(exactly = 1) { drm.closeSession(session) }
        verify(exactly = 4) { drm.release() }
        verify(exactly = 0) { drm.provisionRequest }
        verify(exactly = 0) { drm.getKeyRequest(any(), any(), any(), any(), any()) }
    }

    @Test
    fun probesUseAnonymousHeadInConfiguredOrderAndNeverReportSecrets() {
        val requests = ConcurrentLinkedQueue<okhttp3.Request>()
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    requests.add(request)
                    when (request.url.host) {
                        "www.googleapis.com" -> throw SocketTimeoutException()
                        "www.googleapis.cn" -> throw UnknownHostException()
                    }
                    Response
                        .Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(403)
                        .message("fixture")
                        .body("".toResponseBody())
                        .build()
                }.build()
        val result = runBlocking { probeWidevine(client, WidevineConfig("google")) }
        assertThat(
            result.keys,
        ).containsExactly("www.googleapis.com", "www.googleapis.cn", "bvc-drm.bilivideo.com").inOrder()
        assertThat(result.values.toList().take(2)).containsExactly("连接超时", "DNS 解析失败").inOrder()
        assertThat(result.values.last()).startsWith("HTTP 403")
        val custom = WidevineConfig("https://custom.example/path?fixture=secret")
        val manual = runBlocking { probeWidevine(client, custom) }
        assertThat(manual.keys).containsExactly("自定义地址")
        assertThat(requests).hasSize(4)
        assertThat(requests.last().url.toString()).isEqualTo("https://custom.example/path")
        for (request in requests) {
            assertThat(request.method).isEqualTo("HEAD")
            assertThat(request.body).isNull()
            assertThat(request.url.query).isNull()
            assertThat(request.header("Cookie")).isNull()
            assertThat(request.header("Authorization")).isNull()
        }
    }
}
