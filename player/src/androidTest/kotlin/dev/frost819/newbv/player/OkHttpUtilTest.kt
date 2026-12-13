package dev.frost819.newbv.player

import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy
import java.security.MessageDigest
import java.security.Security
import java.security.cert.CertificateFactory
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocket

/**
 * [OkHttpUtil] 的插桩测试。
 *
 * 验证自定义 SSL 配置和 bilivideo 域名验证逻辑。
 * 需要真实 Android Context（读取 assets 中的 CA 证书）。
 */
@RunWith(AndroidJUnit4::class)
class OkHttpUtilTest {
    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun updateClientKeepsHostVerificationAndUsesVerifiedRoot() {
        val original = OkHttpClient()
        val builder = original.newBuilder()
        OkHttpUtil.configureUpdateTls(builder)
        val client = builder.build()
        assertThat(client.hostnameVerifier).isSameInstanceAs(original.hostnameVerifier)
        if (Build.VERSION.SDK_INT >= 26) {
            assertThat(client.sslSocketFactory).isSameInstanceAs(original.sslSocketFactory)
        } else {
            val roots = checkNotNull(client.x509TrustManager).acceptedIssuers
            val fingerprints =
                roots.map {
                    MessageDigest
                        .getInstance("SHA-256")
                        .digest(it.encoded)
                        .joinToString("") { byte -> "%02x".format(byte) }
                }
            assertThat(fingerprints).contains("96bcec06264976f37460779acf28c5a7cfe8a3c0aae11a8ffcee05c0bddf08c6")
            val before = checkNotNull(original.x509TrustManager).acceptedIssuers
            assertThat(roots.toSet()).containsAtLeastElementsIn(before.toList())
        }
    }

    @Test
    fun generateCustomSslOkHttpClient_returnsValidClient() {
        val client: OkHttpClient = OkHttpUtil.generateCustomSslOkHttpClient(context)
        assertThat(client).isNotNull()
    }

    @Test
    fun mediaTlsIsIsolatedFromSystemAndOtherClients() {
        val providers = Security.getProviders().map { it.name }
        val original = OkHttpClient()
        val client = OkHttpUtil.generateCustomSslOkHttpClient(context)
        assertThat(Security.getProviders().map { it.name }).isEqualTo(providers)
        val expectedProtocols =
            if (PlaybackMemoryBudget.current == null) original.protocols else listOf(Protocol.HTTP_1_1)
        assertThat(client.protocols).isEqualTo(expectedProtocols)
        assertThat(OkHttpClient().protocols).isEqualTo(original.protocols)
        assertThat(OkHttpClient().sslSocketFactory.javaClass).isEqualTo(original.sslSocketFactory.javaClass)
        assertThat(client.hostnameVerifier).isSameInstanceAs(original.hostnameVerifier)
        assertThat(client.followSslRedirects).isFalse()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            (client.sslSocketFactory.createSocket() as SSLSocket).use { socket ->
                assertThat(socket.supportedProtocols.toList()).contains("TLSv1.3")
            }
        } else {
            assertThat(client.sslSocketFactory.javaClass).isEqualTo(original.sslSocketFactory.javaClass)
            assertThat(client.networkInterceptors).isEmpty()
        }
    }

    @Test
    fun mediaVerifierChecksCertificateNamesForEveryHost() {
        val certificate =
            context.assets.open("media-test.pem").use {
                CertificateFactory.getInstance("X.509").generateCertificate(it)
            }
        val session =
            Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SSLSession::class.java)) { _, method, _ ->
                check(method.name == "getPeerCertificates")
                arrayOf(certificate)
            } as SSLSession
        val verifier = OkHttpUtil.generateCustomSslOkHttpClient(context).hostnameVerifier
        assertThat(verifier.verify("media.example", session)).isTrue()
        for (host in listOf("bilivideo.com", "cdn.bilivideo.com", "bilivideo.cn", "cdn.bilivideo.cn")) {
            assertThat(verifier.verify(host, session)).isFalse()
        }
    }

    @Test
    fun mediaUpgradesCleartextBeforeConnectingAndPreservesSignedPath() {
        val client =
            OkHttpUtil
                .generateCustomSslOkHttpClient(context)
                .newBuilder()
                .addInterceptor { chain ->
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .message("OK")
                        .code(200)
                        .body("".toResponseBody())
                        .build()
                }.build()
        val request =
            okhttp3.Request
                .Builder()
                .url("http://media.example/live?a=one%2Btwo")
                .build()
        client.newCall(request).execute().use { response ->
            assertThat(response.request.url.toString()).isEqualTo("https://media.example/live?a=one%2Btwo")
        }
    }
}
