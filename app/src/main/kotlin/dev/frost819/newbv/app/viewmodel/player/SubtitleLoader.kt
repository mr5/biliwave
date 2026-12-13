package dev.frost819.newbv.app.viewmodel.player

import dev.frost819.newbv.bilisubtitle.SubtitleParser
import dev.frost819.newbv.bilisubtitle.entity.SubtitleItem
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** 使用既有共享 HTTP 客户端下载并解析 BCC 字幕；不另建连接池。 */
class SubtitleLoader
    @Inject
    constructor(
        private val httpClient: HttpClient,
    ) {
        /** 协议相对地址按 HTTPS 下载，解析工作在 IO 执行，取消交由协程和 Ktor 传播。 */
        suspend fun load(url: String): List<SubtitleItem> =
            withContext(Dispatchers.IO) {
                val absoluteUrl = if (url.startsWith("//")) "https:$url" else url
                val response = httpClient.get(absoluteUrl)
                check(response.status.isSuccess()) { "Subtitle download failed" }
                SubtitleParser.parseBcc(response.bodyAsText())
            }
    }
