package dev.frost819.newbv.player

import android.content.Context
import android.os.Build
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * OkHttp 工具类，用于生成带自定义 SSL 配置的 OkHttpClient。
 *
 * 主要解决 B 站视频域名（bilivideo.com / bilivideo.cn）证书互通问题：
 * - 加载系统 CA 证书库
 * - 追加自定义 CA 证书（如 GlobalSign ECC Root CA R5）
 * - Android 5 的媒体请求使用独立 TLS 实现，其他系统保留原有播放器配置
 *
 * 注意：构建成本较高（读取系统 CA 库 + assets 证书 + 初始化 SSLContext），
 * 且 OkHttpClient 自带独立的 ConnectionPool。**必须由 `PlayerModule` 以单例持有，
 * 进程内只创建一份**，不要在播放器实例内按需创建。
 */
object OkHttpUtil {
    /** 仅旧系统的独立更新客户端补充 GitHub 附件服务器所需的根证书，不修改全局信任库。 */
    fun configureUpdateTls(builder: OkHttpClient.Builder) {
        if (Build.VERSION.SDK_INT !in 21..25) return
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        val systemManager = factory.trustManagers.filterIsInstance<X509TrustManager>().single()
        val trusted = systemManager.acceptedIssuers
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

    /**
     * 创建带自定义 SSL 配置的 OkHttpClient。
     *
     * 连接池参数保持 OkHttp 默认值（5 条空闲连接 / 5 分钟保活）；因为该 client
     * 在进程内共享，这就是播放器侧连接与线程数的全局上限。
     *
     * @param context Android Context，用于读取 assets 中的 CA 证书文件
     * @return 配置好 SSL 和域名验证的 OkHttpClient
     */
    fun generateCustomSslOkHttpClient(context: Context): OkHttpClient {
        val certificateFactory = CertificateFactory.getInstance("X.509")
        val customCaMap =
            mapOf(
                "custom:r5" to "GlobalSign ECC Root CA R5.crt",
            )

        val keyStoreType = KeyStore.getDefaultType()
        val systemKeyStore =
            KeyStore.getInstance("AndroidCAStore").apply {
                load(null, null)
            }
        val customKeyStore =
            KeyStore.getInstance(keyStoreType).apply {
                load(null, null)

                // 复制系统 CA 证书
                systemKeyStore.aliases().toList().forEach {
                    setCertificateEntry(it, systemKeyStore.getCertificate(it))
                }
                // 追加自定义 CA 证书
                customCaMap.forEach { (alias, caFilename) ->
                    val certificateInputStream = context.assets.open(caFilename)
                    val certificate = certificateFactory.generateCertificate(certificateInputStream)
                    setCertificateEntry(alias, certificate)
                }
            }

        val tmfAlgorithm: String = TrustManagerFactory.getDefaultAlgorithm()
        val trustManagerFactory =
            TrustManagerFactory.getInstance(tmfAlgorithm).apply {
                init(customKeyStore)
            }

        val android5 = Build.VERSION.SDK_INT in Build.VERSION_CODES.LOLLIPOP until Build.VERSION_CODES.M
        val managers = trustManagerFactory.trustManagers
        val sslContext = PlaybackPlatform.tlsContext(managers)

        val builder =
            OkHttpClient.Builder().sslSocketFactory(
                sslContext.socketFactory,
                managers[0] as X509TrustManager,
            )
        // HTTP/2 可在 Media3 停止预取后继续为音视频流各自缓存数据。
        // 仅小堆设备的媒体客户端按需读取响应体，保留 HTTPS、Range 和备用线路。
        if (PlaybackMemoryBudget.current != null) builder.protocols(listOf(Protocol.HTTP_1_1))
        // 保留 OkHttp 的主机名校验，HTTPS 不允许重定向到明文。
        if (android5) {
            if (BuildConfig.DEBUG) {
                builder.addNetworkInterceptor { chain ->
                    val connection = chain.connection()
                    Log.d("BiliWaveNetwork", "media ${connection?.handshake()?.tlsVersion} ${connection?.protocol()}")
                    chain.proceed(chain.request())
                }
            }
            return builder.followSslRedirects(false).build()
        }
        return builder
            .hostnameVerifier { hostname, session ->
                // 允许 bilivideo.com 和 bilivideo.cn 域名证书互通
                val biliDomains = listOf("bilivideo.com", "bilivideo.cn")
                val isBiliDomain =
                    biliDomains.any { domain ->
                        hostname == domain || hostname.endsWith(".$domain")
                    }
                if (isBiliDomain) {
                    true
                } else {
                    HttpsURLConnection.getDefaultHostnameVerifier().verify(hostname, session)
                }
            }.build()
    }
}
