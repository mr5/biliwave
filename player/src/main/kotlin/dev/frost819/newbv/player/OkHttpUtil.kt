package dev.frost819.newbv.player

import android.content.Context
import android.os.Build
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * OkHttp 工具类，用于生成带自定义 SSL 配置的 OkHttpClient。
 *
 * 仅为旧系统补充缺少的根证书，所有媒体域名沿用 OkHttp 标准主机名验证。
 *
 * 注意：构建成本较高（读取系统 CA 库 + assets 证书 + 初始化 SSLContext），
 * 且 OkHttpClient 自带独立的 ConnectionPool。**必须由 `PlayerModule` 以单例持有，
 * 进程内只创建一份**，不要在播放器实例内按需创建。
 */
object OkHttpUtil {
    /** 仅旧系统的独立更新客户端补充 GitHub 附件服务器所需的根证书，不修改全局信任库。 */
    fun configureUpdateTls(builder: OkHttpClient.Builder) {
        if (Build.VERSION.SDK_INT !in 21..25) return
        val factory = systemTrustManagerFactory()
        val trusted =
            factory.trustManagers
                .filterIsInstance<X509TrustManager>()
                .single()
                .acceptedIssuers
        // https://letsencrypt.org/certs/isrgrootx1.pem，仅在系统尚未收录时使用。
        val root =
            checkNotNull(OkHttpUtil::class.java.getResourceAsStream("/biliwave/isrgrootx1.pem")).use {
                CertificateFactory.getInstance("X.509").generateCertificate(it)
            }
        if (trusted.none { it == root }) {
            val store = KeyStore.getInstance(KeyStore.getDefaultType())
            store.load(null, null)
            trusted.forEachIndexed { index, certificate -> store.setCertificateEntry("system-$index", certificate) }
            store.setCertificateEntry("isrg-root-x1", root)
            factory.init(store)
        } else if (Build.VERSION.SDK_INT >= 23) {
            return
        }
        val managers = factory.trustManagers
        val socketFactory = PlaybackPlatform.tlsContext(managers).socketFactory
        builder.sslSocketFactory(socketFactory, managers.filterIsInstance<X509TrustManager>().single())
    }

    private fun systemTrustManagerFactory(): TrustManagerFactory {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            factory.init(null as KeyStore?)
        } else {
            // 旧平台不支持 Network Security Config，AndroidCAStore 同时列出用户导入的证书。
            val android = KeyStore.getInstance("AndroidCAStore").apply { load(null, null) }
            val roots = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
            android.aliases().toList().filter { it.startsWith("system:") }.forEach { alias ->
                roots.setCertificateEntry(alias, android.getCertificate(alias))
            }
            check(roots.size() > 0) { "No system certificate authorities" }
            factory.init(roots)
        }
        return factory
    }

    fun generateCustomSslOkHttpClient(context: Context): OkHttpClient {
        val trustManagerFactory = systemTrustManagerFactory()
        val trusted =
            trustManagerFactory.trustManagers
                .filterIsInstance<X509TrustManager>()
                .single()
                .acceptedIssuers
        val root =
            context.assets.open("GlobalSign ECC Root CA R5.crt").use {
                CertificateFactory.getInstance("X.509").generateCertificate(it)
            }
        if (trusted.none { it == root }) {
            val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
            trusted.forEachIndexed { index, certificate -> store.setCertificateEntry("system-$index", certificate) }
            store.setCertificateEntry("custom:r5", root)
            trustManagerFactory.init(store)
        }

        val android5 = Build.VERSION.SDK_INT in Build.VERSION_CODES.LOLLIPOP until Build.VERSION_CODES.M
        val managers = trustManagerFactory.trustManagers
        val sslContext = PlaybackPlatform.tlsContext(managers)

        val builder =
            OkHttpClient.Builder().sslSocketFactory(
                sslContext.socketFactory,
                managers.filterIsInstance<X509TrustManager>().single(),
            )
        // HTTP/2 可在 Media3 停止预取后继续为音视频流各自缓存数据。
        // 仅小堆设备的媒体客户端按需读取响应体，保留 HTTPS、Range 和备用线路。
        if (PlaybackMemoryBudget.current != null) builder.protocols(listOf(Protocol.HTTP_1_1))
        if (android5 && BuildConfig.DEBUG) {
            builder.addNetworkInterceptor { chain ->
                val connection = chain.connection()
                Log.d("BiliWaveNetwork", "media ${connection?.handshake()?.tlsVersion} ${connection?.protocol()}")
                chain.proceed(chain.request())
            }
        }
        // 部分接口仍下发 HTTP 线路。发起请求前升级，禁止 HTTPS 重定向回明文。
        return builder
            .followSslRedirects(false)
            .addInterceptor { chain ->
                val request = chain.request()
                val url = request.url
                if (url.isHttps) {
                    chain.proceed(request)
                } else {
                    val secure =
                        url
                            .newBuilder()
                            .scheme("https")
                            .port(if (url.port == 80) 443 else url.port)
                            .build()
                    chain.proceed(request.newBuilder().url(secure).build())
                }
            }.build()
    }
}
