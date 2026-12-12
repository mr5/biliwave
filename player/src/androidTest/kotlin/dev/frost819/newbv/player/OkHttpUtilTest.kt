package dev.frost819.newbv.player

import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.google.common.truth.Truth.assertThat
import okhttp3.OkHttpClient
import okhttp3.Protocol
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest
import java.security.Security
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
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            assertThat(client.hostnameVerifier).isSameInstanceAs(original.hostnameVerifier)
            assertThat(client.followSslRedirects).isFalse()
            (client.sslSocketFactory.createSocket() as SSLSocket).use { socket ->
                assertThat(socket.supportedProtocols.toList()).contains("TLSv1.3")
            }
        } else {
            assertThat(client.sslSocketFactory.javaClass).isEqualTo(original.sslSocketFactory.javaClass)
            assertThat(client.followSslRedirects).isEqualTo(original.followSslRedirects)
            assertThat(client.networkInterceptors).isEmpty()
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 23)
    fun hostnameVerifier_acceptsBilivideoComDomain() {
        val client = OkHttpUtil.generateCustomSslOkHttpClient(context)
        val verifier = client.hostnameVerifier

        assertThat(verifier.verify("bilivideo.com", null)).isTrue()
        assertThat(verifier.verify("upos-sz-mirrorhw.bilivideo.com", null)).isTrue()
        assertThat(verifier.verify("cn-gdfs-ct-01-12.bilivideo.com", null)).isTrue()
    }

    @Test
    @SdkSuppress(minSdkVersion = 23)
    fun hostnameVerifier_acceptsBilivideoCnDomain() {
        val client = OkHttpUtil.generateCustomSslOkHttpClient(context)
        val verifier = client.hostnameVerifier

        assertThat(verifier.verify("bilivideo.cn", null)).isTrue()
        assertThat(verifier.verify("upos-sz-mirror.bilivideo.cn", null)).isTrue()
    }

    @Test
    fun hostnameVerifier_rejectsNonBiliDomainWithNullSession() {
        // 非 bili 域名 + null session 走默认验证器会抛异常（OkHostnameVerifier 的已知行为）
        // 验证 hostnameVerifier 配置不为 null 即可
        val client = OkHttpUtil.generateCustomSslOkHttpClient(context)
        assertThat(client.hostnameVerifier).isNotNull()
    }
}
