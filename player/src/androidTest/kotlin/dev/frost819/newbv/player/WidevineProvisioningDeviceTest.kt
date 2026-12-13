package dev.frost819.newbv.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.drm.ExoMediaDrm
import androidx.media3.exoplayer.drm.HttpMediaDrmCallback
import androidx.media3.exoplayer.drm.MediaDrmCallbackException
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.player.impl.exo.WidevineProvisioning
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test

/** 使用 Android Uri 检查交给 Media3 的错误，不访问网络或系统 DRM。 */
@OptIn(UnstableApi::class)
class WidevineProvisioningDeviceTest {
    @Test
    fun customServiceFailureDoesNotExposeTheRequestOrTryAnotherService() {
        val attempts = mutableListOf<String>()
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    attempts += request.url.toString()
                    Response
                        .Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(307)
                        .header("Location", "https://other.example/")
                        .message("fixture")
                        .body("".toResponseBody())
                        .build()
                }.build()
        val delegate = HttpMediaDrmCallback(null, false, OkHttpDataSource.Factory(client))
        val custom = "https://custom.example/create?region=local"
        val callback = WidevineProvisioning(delegate, client, WidevineConfig(custom))
        val endpoint = "https://www.googleapis.com/certificateprovisioning/v1/devicecertificates/create"
        val request = ExoMediaDrm.ProvisionRequest("fixture".encodeToByteArray(), "$endpoint?test=private")
        val failure = runCatching { callback.executeProvisionRequest(C.WIDEVINE_UUID, request) }.exceptionOrNull()
        assertThat(failure).isInstanceOf(MediaDrmCallbackException::class.java)
        assertThat((failure as MediaDrmCallbackException).dataSpec.uri.toString()).isEqualTo(endpoint)
        assertThat(failure.uriAfterRedirects.toString()).isEqualTo(endpoint)
        assertThat(attempts).containsExactly("$custom&signedRequest=fixture")
    }
}
