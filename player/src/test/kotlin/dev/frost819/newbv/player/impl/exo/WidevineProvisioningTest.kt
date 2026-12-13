package dev.frost819.newbv.player.impl.exo

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.exoplayer.drm.ExoMediaDrm
import androidx.media3.exoplayer.drm.MediaDrmCallback
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.player.ProvisionResult
import dev.frost819.newbv.player.WidevineConfig
import dev.frost819.newbv.player.WidevinePriority
import dev.frost819.newbv.player.validProvisionUrl
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test
import java.net.SocketTimeoutException
import java.util.UUID

class WidevineProvisioningTest {
    private val path = "/certificateprovisioning/v1/devicecertificates/create?fixture=a%2Bb"
    private val google = "https://www.googleapis.com$path"
    private val cn = "https://www.googleapis.cn$path"
    private val bili = "https://bvc-drm.bilivideo.com/googleapis$path"

    @Test
    fun priorityMovesOneServiceToTheFrontWithoutDuplicates() {
        val defaults = listOf(cn, bili, google)
        for (value in listOf("auto", "google_cn", "unknown")) {
            assertThat(provisionUrls(google, WidevineConfig(value))).isEqualTo(defaults)
        }
        assertThat(provisionUrls(cn, WidevineConfig("bilibili"))).isEqualTo(listOf(bili, cn, google))
        assertThat(provisionUrls(google, WidevineConfig("google"))).isEqualTo(listOf(google, cn, bili))
        assertThat(provisionUrls(google.substringBefore('?'), WidevineConfig())).hasSize(3)
    }

    @Test
    fun manualEndpointNeverReceivesTheOriginalQueryOrOtherRequests() {
        val address = "https://custom.example:9443/provision?region=local"
        val config = WidevineConfig(address)
        assertThat(config.priority).isEqualTo(WidevinePriority.Custom)
        assertThat(config.toString()).doesNotContain(address)
        assertThat(provisionUrls(google, config)).containsExactly(address)
        for (other in listOf(
            "http://www.googleapis.com$path",
            "https://vendor.example$path",
            "https://www.googleapis.com.example$path",
            "https://www.googleapis.com/license",
            "https://bvc-drm.bilivideo.com/bili_widevine",
        )) {
            assertThat(provisionUrls(other, config)).isEmpty()
        }
    }

    @Test
    fun rejectsMalformedInsecureOrAmbiguousAddresses() {
        listOf(
            "",
            "http://example.org",
            "https://",
            "https://user:pass@example.org",
            "https://example.org/invalid path",
            "https://example.org/#fragment",
            "https://example.org/?signedRequest=other",
            "https://example.org:99999",
        ).forEach { assertThat(validProvisionUrl(it)).isFalse() }
    }

    @Test
    fun timeoutAndRejectedResponseAdvanceToMainWithQueryIntact() {
        val attempts = mutableListOf<String>()
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    assertThat(request.method).isEqualTo("POST")
                    assertThat(request.header("Cookie")).isNull()
                    attempts += request.url.toString()
                    if (attempts.size == 1) throw SocketTimeoutException()
                    Response
                        .Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(if (attempts.size == 2) 403 else 200)
                        .message("fixture")
                        .body("certificate".toResponseBody())
                        .build()
                }.build()
        val events = mutableListOf<Pair<String, ProvisionResult>>()
        val callback =
            WidevineProvisioning(mockk(), client, WidevineConfig()) { host, result ->
                events +=
                    host to result
            }
        val request = ExoMediaDrm.ProvisionRequest("fixture".encodeToByteArray(), google)
        assertThat(callback.executeProvisionRequest(C.WIDEVINE_UUID, request).decodeToString()).isEqualTo("certificate")
        assertThat(attempts).isEqualTo(listOf(cn, bili, google).map { "$it&signedRequest=fixture" })
        assertThat(events).isEmpty()
        val drm = mockk<ExoMediaDrm>(relaxed = true)
        val observed = callback.observe(drm)
        observed.provideProvisionResponse(byteArrayOf(1))
        assertThat(events.single()).isEqualTo("www.googleapis.com" to ProvisionResult.Accepted)
        val rejection = IllegalStateException()
        every { drm.provideProvisionResponse(any()) } throws rejection
        assertThat(
            runCatching {
                observed.provideProvisionResponse(byteArrayOf())
            }.exceptionOrNull(),
        ).isSameInstanceAs(rejection)
        assertThat(events.last()).isEqualTo("www.googleapis.com" to ProvisionResult.Rejected)
    }

    @Test
    fun failedCustomProvisionNeverReportsTheUrlOrMasksPlaybackFailure() {
        val client = OkHttpClient.Builder().addInterceptor { throw SocketTimeoutException() }.build()
        val config = WidevineConfig("https://custom.example/path?fixture=value")
        val events = mutableListOf<Pair<String, ProvisionResult>>()
        val callback =
            WidevineProvisioning(mockk(), client, config) { host, result ->
                events += host to result
                error("observer unavailable")
            }
        val request = ExoMediaDrm.ProvisionRequest(byteArrayOf(), google)
        mockkStatic(Uri::class) {
            every { Uri.parse(any()) } returns mockk(relaxed = true)
            val failure = runCatching { callback.executeProvisionRequest(C.WIDEVINE_UUID, request) }
            assertThat(failure.exceptionOrNull())
                .isInstanceOf(androidx.media3.exoplayer.drm.MediaDrmCallbackException::class.java)
        }
        assertThat(events.single()).isEqualTo("自定义地址" to ProvisionResult.RequestFailed)
    }

    @Test
    fun preferredEndpointStopsOnSuccessAndEmptyOrOversizedResponsesCannotWin() {
        val addresses = listOf("https://a.example/", "https://b.example/", "https://c.example/")
        val attempts = mutableListOf<String>()
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    attempts += request.url.host
                    val content =
                        when (request.url.host) {
                            "a.example" -> ""
                            "b.example" -> "x".repeat(1024 * 1024 + 1)
                            else -> "ok"
                        }
                    Response
                        .Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("fixture")
                        .body(content.toResponseBody())
                        .build()
                }.build()
        val data = "fixture".encodeToByteArray()
        assertThat(requestCertificate(client, addresses, data)?.decodeToString()).isEqualTo("ok")
        assertThat(attempts).containsExactly("a.example", "b.example", "c.example").inOrder()
        attempts.clear()
        assertThat(requestCertificate(client, addresses.reversed(), data)?.decodeToString()).isEqualTo("ok")
        assertThat(attempts).containsExactly("c.example")
        assertThat(requestCertificate(client, addresses.take(2), data)).isNull()
    }

    @Test
    fun licenseVendorAndNonWidevineRequestsKeepTheirOriginalCallback() {
        val delegate = mockk<MediaDrmCallback>()
        val callback = WidevineProvisioning(delegate, OkHttpClient(), WidevineConfig("bilibili"))
        val vendor = ExoMediaDrm.ProvisionRequest(byteArrayOf(), "https://vendor.example$path")
        val system = ExoMediaDrm.ProvisionRequest(byteArrayOf(), google)
        val other = UUID(1, 2)
        val key = mockk<ExoMediaDrm.KeyRequest>()
        every { delegate.executeProvisionRequest(C.WIDEVINE_UUID, vendor) } returns byteArrayOf(1)
        every { delegate.executeProvisionRequest(other, system) } returns byteArrayOf(2)
        every { delegate.executeKeyRequest(C.WIDEVINE_UUID, key) } returns byteArrayOf(3)
        assertThat(callback.executeProvisionRequest(C.WIDEVINE_UUID, vendor)).isEqualTo(byteArrayOf(1))
        assertThat(callback.executeProvisionRequest(other, system)).isEqualTo(byteArrayOf(2))
        assertThat(callback.executeKeyRequest(C.WIDEVINE_UUID, key)).isEqualTo(byteArrayOf(3))
    }
}
