package dev.frost819.newbv.player.impl.exo

import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.drm.ExoMediaDrm
import androidx.media3.exoplayer.drm.MediaDrmCallback
import androidx.media3.exoplayer.drm.MediaDrmCallbackException
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import dev.frost819.newbv.player.ProvisionResult
import dev.frost819.newbv.player.WidevineConfig
import dev.frost819.newbv.player.WidevineServer
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.UUID

private const val MAX_CERT_RESPONSE_BYTES = 1024L * 1024
internal const val CERT_PATH = "/certificateprovisioning/v1/devicecertificates/create"

private class ProvisioningFailure : IOException("Widevine 设备认证失败")

/** 已逐个尝试设备认证服务。保留 Media3 对影片许可和厂商自有认证的原有重试策略。 */
@OptIn(UnstableApi::class)
internal class WidevineRetryPolicy : DefaultLoadErrorHandlingPolicy(1) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
        if (loadErrorInfo.exception is ProvisioningFailure) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
}

@OptIn(UnstableApi::class)
internal class WidevineProvisioning(
    private val delegate: MediaDrmCallback,
    client: OkHttpClient,
    private val config: WidevineConfig,
    private val report: ((String, ProvisionResult) -> Unit)? = null,
) : MediaDrmCallback by delegate {
    private val provisioningClient =
        client
            .newBuilder()
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

    // Media3 在网络线程取回响应，在播放线程交给系统校验。两步都成功才算认证通过。
    @Volatile private var service = "厂商默认地址"

    private fun record(result: ProvisionResult) {
        runCatching { report?.invoke(service, result) }
    }

    fun observe(drm: ExoMediaDrm): ExoMediaDrm {
        if (report == null) return drm
        return object : ExoMediaDrm by drm {
            override fun provideProvisionResponse(response: ByteArray) {
                var outcome = ProvisionResult.Rejected
                try {
                    drm.provideProvisionResponse(response)
                    outcome = ProvisionResult.Accepted
                } finally {
                    record(outcome)
                }
            }
        }
    }

    override fun executeProvisionRequest(
        uuid: UUID,
        request: ExoMediaDrm.ProvisionRequest,
    ): ByteArray {
        val urls = provisionUrls(request.defaultUrl, config)
        if (uuid != C.WIDEVINE_UUID) return delegate.executeProvisionRequest(uuid, request)
        if (urls.isEmpty()) {
            service = "厂商默认地址"
            try {
                return delegate.executeProvisionRequest(uuid, request)
            } catch (error: MediaDrmCallbackException) {
                record(ProvisionResult.RequestFailed)
                throw error
            }
        }
        return requestCertificate(provisioningClient, urls, request.data) { index ->
            if (report != null) service = config.serviceName(index)
        } ?: run {
            record(ProvisionResult.RequestFailed)
            // 交给 Media3 的异常不得携带设备签名、查询参数或响应内容。
            val uri = request.defaultUrl.substringBefore('?').toUri()
            throw MediaDrmCallbackException(DataSpec(uri), uri, emptyMap(), 0L, ProvisioningFailure())
        }
    }
}

internal fun provisionUrls(
    defaultUrl: String,
    config: WidevineConfig,
): List<String> {
    val path = defaultUrl.substringBefore('?')
    if (path != WidevineServer.Google.baseUrl + CERT_PATH && path != WidevineServer.GoogleChina.baseUrl + CERT_PATH) {
        return emptyList()
    }
    // 不把系统默认服务的查询参数转交给手动指定的服务。
    config.customUrl?.let { return listOf(it) }
    val query = defaultUrl.removePrefix(path)
    return config.priority.order.map { it.baseUrl + CERT_PATH + query }
}

/** 保留 Media3 的空 POST 与 signedRequest 格式。只处理设备认证，不处理影片许可。 */
internal fun requestCertificate(
    client: OkHttpClient,
    urls: List<String>,
    data: ByteArray,
    onAttempt: (Int) -> Unit = {},
): ByteArray? {
    val signed = data.decodeToString()
    for ((index, url) in urls.withIndex()) {
        if (Thread.currentThread().isInterrupted) return null
        onAttempt(index)
        val separator = if ('?' in url) '&' else '?'
        val request =
            Request
                .Builder()
                .url("$url${separator}signedRequest=$signed")
                .post(ByteArray(0).toRequestBody())
                .build()
        try {
            val bytes = client.newCall(request).execute().use { it.certificateBytes() }
            if (bytes != null) return bytes
        } catch (_: IOException) {
            // DNS、连接、TLS 或读取失败后仍对下一服务独立校验证书。
        }
    }
    return null
}

private fun Response.certificateBytes(): ByteArray? {
    if (!isSuccessful) return null
    val content = body ?: return null
    if (content.contentType()?.subtype == "html") return null
    val source = content.source()
    if (source.request(MAX_CERT_RESPONSE_BYTES + 1)) return null
    return source.readByteArray().takeIf { it.isNotEmpty() }
}
