package dev.frost819.newbv.app

import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import javax.inject.Inject
import javax.inject.Provider

@HiltAndroidTest
class VideoCoverDeviceTest {
    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject lateinit var client: Provider<OkHttpClient>

    @Test
    fun recommendedCoverLoadsWithoutCache() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("testCovers") == "true")
        hilt.inject()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cover =
            runBlocking { BiliHttpApi.getFeedRcmd(pageSize = 12).data }
                ?.item
                ?.firstOrNull { it.pic.startsWith("http://") || it.pic.startsWith("https://") }
                ?.pic ?: error("未取得推荐封面")
        val loader = ImageLoader.Builder(context).mediaNetwork(client).build()
        try {
            for (scheme in listOf("http", "https")) {
                val request =
                    ImageRequest
                        .Builder(context)
                        .data("$scheme://${cover.substringAfter("://")}")
                        .size(320, 180)
                        .memoryCachePolicy(CachePolicy.DISABLED)
                        .diskCachePolicy(CachePolicy.DISABLED)
                        .build()
                val result = runBlocking { loader.execute(request) }
                if (result is ErrorResult) error("封面加载失败 $scheme ${result.throwable.javaClass.simpleName}")
            }
        } finally {
            loader.shutdown()
        }
    }
}
