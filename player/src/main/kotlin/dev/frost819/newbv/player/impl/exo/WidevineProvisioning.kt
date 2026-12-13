package dev.frost819.newbv.player.impl.exo

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.drm.ExoMediaDrm
import androidx.media3.exoplayer.drm.MediaDrmCallback
import androidx.media3.exoplayer.drm.MediaDrmCallbackException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.util.UUID
import javax.net.ssl.SSLException

private const val GOOGLE_PROVISION = "https://www.googleapis.com/certificateprovisioning/v1/devicecertificates/create"

/** 仅在默认设备认证服务连接失败时尝试中国区，影片许可和厂商自有地址保持原样。 */
@OptIn(UnstableApi::class)
internal class WidevineProvisioning(
    private val delegate: MediaDrmCallback,
) : MediaDrmCallback by delegate {
    override fun executeProvisionRequest(
        uuid: UUID,
        request: ExoMediaDrm.ProvisionRequest,
    ): ByteArray =
        try {
            delegate.executeProvisionRequest(uuid, request)
        } catch (error: MediaDrmCallbackException) {
            if (uuid != C.WIDEVINE_UUID || Thread.currentThread().isInterrupted) throw error
            val url = chinaProvisionUrl(request.defaultUrl, error) ?: throw error
            delegate.executeProvisionRequest(uuid, ExoMediaDrm.ProvisionRequest(request.data, url))
        }
}

internal fun chinaProvisionUrl(
    url: String,
    failure: Throwable,
): String? {
    if (!url.startsWith("$GOOGLE_PROVISION?")) return null
    val causes = generateSequence(failure) { it.cause }.take(12)
    if (causes.any { it is SSLException }) return null
    val unreachable =
        causes.any {
            it is UnknownHostException ||
                it is ConnectException ||
                it is NoRouteToHostException ||
                it is InterruptedIOException
        }
    return if (unreachable) url.replaceFirst("www.googleapis.com", "www.googleapis.cn") else null
}
