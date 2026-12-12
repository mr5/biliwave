package dev.frost819.newbv.player.impl.exo

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Android 5 点播每条轨道独立使用一个实例，只重试服务端给出的同一轨道 HTTPS 地址。
 * 在收到响应头之前切换，保留原 Range 与请求头，避免重建播放器或打断另一条轨道。
 */
internal class TrackCdnInterceptor(
    urls: List<String>,
) : Interceptor {
    private val primary = urls.first().toHttpUrlOrNull()
    private val candidates =
        urls
            .mapNotNull { it.toHttpUrlOrNull() }
            .filter { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }
            .distinct()
            .take(MAX_CANDIDATES)

    @Volatile
    private var preferred: HttpUrl? = null

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.method != "GET" || request.url != primary || primary !in candidates || candidates.size < 2) {
            return chain.proceed(request)
        }

        val first = preferred ?: primary
        val ordered = listOfNotNull(first) + candidates.filterNot { it == first }
        for ((index, target) in ordered.withIndex()) {
            val last = index == ordered.lastIndex
            val attempt =
                if (last) {
                    chain
                } else {
                    chain
                        .withConnectTimeout(4, TimeUnit.SECONDS)
                        .withReadTimeout(6, TimeUnit.SECONDS)
                }
            val next = request.newBuilder().url(target)
            if (target.host != request.url.host || target.port != request.url.port) {
                next.removeHeader("Authorization").removeHeader("Cookie").removeHeader("Host")
            }
            try {
                val response = attempt.proceed(next.build())
                if (response.isSuccessful) preferred = target
                if (last || response.code !in RETRYABLE_CODES) return response
                response.close()
            } catch (error: IOException) {
                if (last || chain.call().isCanceled() || Thread.currentThread().isInterrupted) throw error
            }
        }
        error("No media candidates")
    }

    private companion object {
        const val MAX_CANDIDATES = 3
        val RETRYABLE_CODES = setOf(408, 500, 502, 503, 504)
    }
}
