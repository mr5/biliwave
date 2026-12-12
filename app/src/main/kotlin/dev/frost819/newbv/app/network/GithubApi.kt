package dev.frost819.newbv.app.network

import dev.frost819.newbv.BuildConfig
import dev.frost819.newbv.app.network.entity.GithubRelease
import dev.frost819.newbv.player.OkHttpUtil
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/** 只访问公开 Release，不读取登录凭证。 */
object GithubApi {
    private val json =
        Json {
            coerceInputValues = true
            ignoreUnknownKeys = true
        }

    private val client =
        HttpClient(OkHttp) {
            expectSuccess = true
            engine {
                config {
                    OkHttpUtil.configureUpdateTls(this)
                    followSslRedirects(false)
                }
            }
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 30_000
            }
        }

    /** 从配置的仓库检查最新稳定版。 */
    suspend fun getLatestBuild(): GithubRelease {
        val url = "https://api.github.com/repos/${BuildConfig.UPDATE_REPOSITORY}/releases/latest"
        return json.decodeFromString(client.get(url).bodyAsText())
    }

    /** 流式写入并核对 GitHub 附件长度和可用的 SHA-256。 */
    internal suspend fun downloadUpdate(
        asset: GithubRelease.Asset,
        file: File,
        onProgress: (Float) -> Unit,
    ) {
        client.prepareGet(asset.browserDownloadUrl).execute { response ->
            check(response.status.value == 200)
            copyUpdate(response.bodyAsChannel(), file, asset, onProgress)
        }
    }
}

internal suspend fun copyUpdate(
    channel: ByteReadChannel,
    file: File,
    asset: GithubRelease.Asset,
    onProgress: (Float) -> Unit,
) {
    val hash = MessageDigest.getInstance("SHA-256")
    val bytes = ByteArray(32 * 1024)
    var count = 0L
    file.outputStream().use { output ->
        while (true) {
            val read = channel.readAvailable(bytes, 0, bytes.size)
            if (read < 0) break
            count += read
            check(count <= asset.size)
            hash.update(bytes, 0, read)
            output.write(bytes, 0, read)
            onProgress(count.toFloat() / asset.size)
        }
    }
    check(count == asset.size.toLong())
    asset.digest?.let { expected ->
        val actual = hash.digest().joinToString("") { "%02x".format(it) }
        check(expected.equals("sha256:$actual", ignoreCase = true))
    }
}
