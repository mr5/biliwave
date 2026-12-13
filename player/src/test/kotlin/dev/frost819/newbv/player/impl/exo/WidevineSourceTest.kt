package dev.frost819.newbv.player.impl.exo

import androidx.media3.common.PlaybackException
import androidx.media3.extractor.mp4.PsshAtomUtil
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.WidevineInit
import dev.frost819.newbv.player.WidevinePlaybackException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import javax.net.ssl.SSLHandshakeException
import kotlin.io.encoding.Base64

class WidevineSourceTest {
    @Test
    fun onlyValidWidevineBoxesReachThePlatform() {
        val uuid = UUID.fromString("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed")
        val box = PsshAtomUtil.buildPsshAtom(uuid, byteArrayOf(1, 2))
        val other = PsshAtomUtil.buildPsshAtom(UUID(0, 0), byteArrayOf(3))
        assertThat(decodeWidevinePssh(checkNotNull(WidevineInit.from(Base64.encode(box))))).isEqualTo(box)
        for (data in listOf(Base64.encode(other), "broken!", "a".repeat(65537))) {
            val error =
                assertThrows<WidevinePlaybackException> {
                    decodeWidevinePssh(checkNotNull(WidevineInit.from(data)))
                }
            assertThat(error.message).doesNotContain(data)
        }
    }

    @Test
    fun licenseErrorsAreSeparateFromMediaNetworkFailures() {
        assertThat(drmErrorMessage(PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED)).contains("授权")
        assertThat(drmErrorMessage(PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED)).contains("认证")
        assertThat(drmErrorMessage(PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED)).contains("不支持")
        assertThat(drmErrorMessage(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)).isNull()
        assertThat(drmErrorMessage(PlaybackException.ERROR_CODE_DECODING_FAILED)).isNull()
    }

    @Test
    fun onlyGoogleDeviceConnectionFailuresMayUseTheChinaEndpoint() {
        val path = "/certificateprovisioning/v1/devicecertificates/create?fixture=a%2Bb"
        val original = "https://www.googleapis.com$path"
        val cn = "https://www.googleapis.cn$path"
        for (failure in listOf(SocketTimeoutException(), UnknownHostException(), ConnectException())) {
            assertThat(chinaProvisionUrl(original, IOException(failure))).isEqualTo(cn)
        }
        val tls = SSLHandshakeException("untrusted").apply { initCause(SocketTimeoutException()) }
        assertThat(chinaProvisionUrl(original, tls)).isNull()
        assertThat(chinaProvisionUrl(original, IOException("HTTP 403"))).isNull()
        for (other in listOf(
            cn,
            "http://www.googleapis.com$path",
            "https://vendor.example$path",
            "https://www.googleapis.com.example$path",
            "https://www.googleapis.com/license",
            "https://bvc-drm.bilivideo.com/bili_widevine",
        )) {
            assertThat(chinaProvisionUrl(other, ConnectException())).isNull()
        }
    }
}
