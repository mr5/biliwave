package dev.frost819.newbv.app

import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.frost819.newbv.app.data.AccountRepositoryImpl
import dev.frost819.newbv.app.util.PlayerConstants
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.PlayData
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.biliapi.repositories.VideoPlayRepository
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.player.VideoPlayerOptions
import dev.frost819.newbv.player.WidevineTracks
import dev.frost819.newbv.player.impl.exo.ExoMediaPlayer
import dev.frost819.newbv.player.impl.exo.ExoPlayerFactory
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Response
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Provider

/** 仅在显式提供 ogvEpisode 时使用调试版会话，不上报观看进度。 */
@HiltAndroidTest
class OgvPlaybackDeviceTest {
    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject lateinit var prefs: DataStore<Preferences>

    @Inject lateinit var accounts: Provider<AccountRepositoryImpl>

    @Inject lateinit var repository: VideoPlayRepository

    @Inject lateinit var factory: ExoPlayerFactory

    @Test
    fun firstFrame() {
        val args = InstrumentationRegistry.getArguments()
        val ep = args.getString("ogvEpisode")?.toIntOrNull() ?: 0
        assumeTrue(ep > 0)
        hilt.inject()
        Prefs.init(prefs)
        val account = accounts.get()
        if (args.getString("ogvMode") != "preview") {
            check(account.isLogin()) { "调试版未登录" }
            check(runBlocking { BiliHttpApi.getWebInterfaceNav().data?.isLogin == true }) { "调试版登录已失效" }
        }
        val data =
            try {
                runBlocking { repository.getPgcPlayData(null, null, ep, preferApiType = ApiType.Web) }
            } catch (error: Exception) {
                throw AssertionError("取流失败 ${error.javaClass.simpleName}")
            }
        val mode =
            when {
                data.needPay -> "preview"
                data.dashVideos.any { it.widevine != null } -> "widevine"
                else -> "clear"
            }
        check(mode == args.getString("ogvMode")) { "实际轨道 $mode" }
        check(!data.needPay || data.dashVideos.none { it.widevine != null })
        play(data)
    }

    private fun play(data: PlayData) {
        val video = data.dashVideos.firstOrNull { it.quality == 80 && it.codecId == 7 } ?: data.dashVideos.first()
        val audio = data.dashAudios.firstOrNull()
        val result = CountDownLatch(1)
        var failure: String? = null
        val status = AtomicReference("未请求认证")
        val client =
            factory.client
                .newBuilder()
                .eventListenerFactory { call ->
                    val request = call.request()
                    when {
                        request.method != "POST" -> EventListener.NONE
                        request.url.host == "bvc-drm.bilivideo.com" -> DrmEvents("在线许可", status)
                        request.url.host.endsWith(".googleapis.com") -> DrmEvents("Google设备认证", status)
                        else -> DrmEvents("设备认证", status)
                    }
                }.build()
        val options = VideoPlayerOptions(PlayerConstants.WEB_USER_AGENT, PlayerConstants.WEB_REFERER)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var player: ExoMediaPlayer
            scenario.onActivity { activity ->
                val surface = SurfaceView(activity).apply { setSecure(true) }
                activity.setContentView(surface)
                player = ExoPlayerFactory(client).create(activity.applicationContext, options)
                val exo = checkNotNull(player.mPlayer)
                exo.volume = 0f
                exo.setVideoSurfaceView(surface)
                exo.addListener(
                    object : Player.Listener {
                        override fun onRenderedFirstFrame() {
                            result.countDown()
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            val causes = generateSequence<Throwable>(error) { it.cause }.take(6)
                            failure = error.errorCodeName + " " + causes.joinToString { it.javaClass.simpleName }
                            result.countDown()
                        }
                    },
                )
                if (video.widevine != null || audio?.widevine != null) {
                    player.playWidevine(
                        listOf(video.baseUrl),
                        listOfNotNull(audio?.baseUrl),
                        WidevineTracks(video.widevine, audio?.widevine),
                    )
                } else {
                    player.playUrl(video.baseUrl, audio?.baseUrl)
                }
                player.prepare()
                player.start()
            }
            try {
                check(result.await(90, TimeUnit.SECONDS)) { "等待首帧超时 ${status.get()}" }
                check(failure == null) { "播放器错误 ${status.get()} $failure" }
            } finally {
                scenario.onActivity { player.release() }
            }
        }
    }

    // 只记录阶段和类型。认证请求的查询参数包含敏感信息。
    private class DrmEvents(
        val stage: String,
        val status: AtomicReference<String>,
    ) : EventListener() {
        override fun dnsStart(
            call: Call,
            domainName: String,
        ) = status.set("$stage DNS")

        override fun connectStart(
            call: Call,
            inetSocketAddress: InetSocketAddress,
            proxy: Proxy,
        ) = status.set("$stage TCP")

        override fun secureConnectStart(call: Call) = status.set("$stage TLS")

        override fun requestHeadersStart(call: Call) = status.set("$stage 请求")

        override fun responseHeadersEnd(
            call: Call,
            response: Response,
        ) = status.set("$stage HTTP ${response.code}")

        override fun callFailed(
            call: Call,
            ioe: IOException,
        ) {
            status.set("${status.get()} ${ioe.javaClass.simpleName}")
        }
    }
}
