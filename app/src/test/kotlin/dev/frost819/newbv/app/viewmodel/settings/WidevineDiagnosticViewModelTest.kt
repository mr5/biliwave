package dev.frost819.newbv.app.viewmodel.settings

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.player.WidevineConfig
import dev.frost819.newbv.player.impl.exo.ExoPlayerFactory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.jupiter.api.Test
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentLinkedQueue

class WidevineDiagnosticViewModelTest {
    @Test
    fun probeUsesThePlayerClientOnlyOnDemandAndRespectsCustomMode() {
        val requests = ConcurrentLinkedQueue<Request>()
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor {
                    requests.add(it.request())
                    throw UnknownHostException()
                }.build()
        val viewModel = WidevineDiagnosticViewModel(ExoPlayerFactory(client))
        assertThat(requests).isEmpty()
        val config = WidevineConfig("https://custom.example/check?fixture=private")
        val result = runBlocking { viewModel.probe(config) }
        assertThat(result).containsExactly("自定义地址", "DNS 解析失败")
        assertThat(requests.single().url.toString()).isEqualTo("https://custom.example/check")
        assertThat(requests.single().method).isEqualTo("HEAD")
    }
}
