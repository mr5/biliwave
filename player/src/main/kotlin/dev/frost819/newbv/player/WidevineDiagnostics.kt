package dev.frost819.newbv.player

import android.media.MediaDrm
import android.media.NotProvisionedException
import android.media.ResourceBusyException
import android.media.UnsupportedSchemeException
import androidx.media3.common.C
import dev.frost819.newbv.player.impl.exo.CERT_PATH
import dev.frost819.newbv.player.impl.exo.provisionUrls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume

data class WidevineStatus(
    val level: Int,
    val session: String,
)

suspend fun inspectWidevine(): WidevineStatus =
    withContext(Dispatchers.IO) { inspectSession { MediaDrm(C.WIDEVINE_UUID) } }

/** 只开关本地会话。系统可能在申请影片许可时才要求认证。 */
internal fun inspectSession(create: () -> MediaDrm): WidevineStatus {
    var level = 0
    val status =
        try {
            withWidevine(create) {
                level = runCatching { level() }.getOrDefault(0)
                closeSession(openSession())
                "会话可用"
            }
        } catch (_: NotProvisionedException) {
            "需要设备认证"
        } catch (_: ResourceBusyException) {
            "资源忙，请稍后重试"
        } catch (_: UnsupportedSchemeException) {
            "不支持 Widevine"
        } catch (_: RuntimeException) {
            "无法判断"
        }
    return WidevineStatus(level, status)
}

/** 复用播放路径的 TLS 和地址顺序，省略系统参数、自定义查询串和设备签名。 */
suspend fun probeWidevine(
    client: OkHttpClient,
    config: WidevineConfig,
): Map<String, String> =
    coroutineScope {
        val probeClient =
            client
                .newBuilder()
                .cookieJar(CookieJar.NO_COOKIES)
                .followRedirects(false)
                .followSslRedirects(false)
                .callTimeout(5, TimeUnit.SECONDS)
                .build()
        provisionUrls(WidevineServer.Google.baseUrl + CERT_PATH, config)
            .mapIndexed { index, url ->
                async {
                    val request =
                        Request
                            .Builder()
                            .url(url.substringBefore('?'))
                            .head()
                            .build()
                    config.serviceName(index) to probeClient.newCall(request).checkConnection()
                }
            }.awaitAll()
            .toMap()
    }

private suspend fun Call.checkConnection(): String =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        val start = System.nanoTime()
        enqueue(
            object : Callback {
                override fun onFailure(
                    call: Call,
                    e: IOException,
                ) {
                    val reason =
                        when (e) {
                            is UnknownHostException -> "DNS 解析失败"
                            is SSLException -> "TLS 连接失败"
                            is InterruptedIOException -> "连接超时"
                            else -> "连接失败"
                        }
                    continuation.resume(reason)
                }

                override fun onResponse(
                    call: Call,
                    response: Response,
                ) {
                    val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
                    response.use { continuation.resume("HTTP ${it.code} · $elapsed ms") }
                }
            },
        )
    }
