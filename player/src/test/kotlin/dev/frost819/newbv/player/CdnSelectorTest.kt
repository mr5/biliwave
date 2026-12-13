package dev.frost819.newbv.player

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * [OkHttpCdnSelector] 的单元测试。
 *
 * 测速依赖真实网络，这里只覆盖不依赖可达性的排序/过滤语义：
 * 空输入、单元素短路、空白过滤，以及全部不可达时保持入参顺序。
 */
class CdnSelectorTest {
    private val selector = OkHttpCdnSelector(OkHttpClient())

    @Test
    fun `expired winner loses its score and hosts are sampled only once per round`() =
        runTest {
            var now = 0L
            val probes = ConcurrentLinkedQueue<String>()
            val client =
                OkHttpClient
                    .Builder()
                    .addInterceptor { chain ->
                        val request = chain.request()
                        val host = request.url.host
                        probes.add(host)
                        val success = if (now == 0L) host == "a.example" else host == "b.example"
                        Response
                            .Builder()
                            .protocol(Protocol.HTTP_1_1)
                            .request(request)
                            .code(if (success) 200 else 503)
                            .message("fixture")
                            .body("sample".toResponseBody())
                            .build()
                    }.build()
            val selector = OkHttpCdnSelector(client, cacheTtlMs = 100, clockMs = { now })
            val urls = listOf("https://a.example/v", "https://a.example/a", "https://b.example/a")
            assertThat(selector.rank(urls)).containsExactlyElementsIn(urls).inOrder()
            now = 101
            assertThat(selector.rank(urls).first()).isEqualTo(urls.last())
            assertThat(probes).containsExactly("a.example", "a.example", "b.example", "b.example")
        }

    @Test
    fun `rank empty returns empty`() =
        runTest {
            assertThat(selector.rank(emptyList())).isEmpty()
        }

    @Test
    fun `rank single url short-circuits`() =
        runTest {
            val url = "https://upos-sz-mirrorcos.bilivideo.com/v.m4s"
            assertThat(selector.rank(listOf(url))).containsExactly(url)
        }

    @Test
    fun `rank filters blank and duplicate urls`() =
        runTest {
            val url = "https://upos-sz-mirrorcos.bilivideo.com/v.m4s"
            assertThat(selector.rank(listOf("", "  ", url, url))).containsExactly(url)
        }

    @Test
    fun `rank preserves input order when all hosts are unreachable`() =
        runTest {
            // 端口 9 无服务，连接立即被拒；测速失败分数为 0，稳定排序保持原顺序
            val first = "https://127.0.0.1:9/first.m4s"
            val second = "https://127.0.0.1:9/second.m4s"
            assertThat(selector.rank(listOf(first, second))).containsExactly(first, second).inOrder()
        }
}
