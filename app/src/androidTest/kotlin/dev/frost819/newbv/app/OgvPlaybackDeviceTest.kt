package dev.frost819.newbv.app

import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dev.frost819.newbv.app.data.AccountRepositoryImpl
import dev.frost819.newbv.app.util.PlayerConstants
import dev.frost819.newbv.app.viewmodel.player.canRetryOgvOnWeb
import dev.frost819.newbv.app.viewmodel.player.resolveTrackUrls
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.PlayData
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.biliapi.repositories.VideoPlayRepository
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.player.CdnSelector
import dev.frost819.newbv.player.VideoPlayerOptions
import dev.frost819.newbv.player.WidevineConfig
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

    @Inject lateinit var selector: CdnSelector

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
        val choice = args.getString("ogvApi") ?: "web"
        val api = if (choice == "app" || choice == "auto") ApiType.App else ApiType.Web
        val mode = checkNotNull(args.getString("ogvMode"))
        val failure = tryEpisode(ep, api, mode)
        if (failure != null && choice == "auto" && Prefs.autoSelectCdn && canRetryOgvOnWeb(api, failure.code)) {
            InstrumentationRegistry.getInstrumentation().sendStatus(
                2,
                android.os.Bundle().apply { putString("stream", "\nApp 线路连接失败，切换 Web\n") },
            )
            val retry = tryEpisode(ep, ApiType.Web, mode)
            check(retry == null) { "播放器错误 ${retry?.details}" }
        } else {
            check(failure == null) { "播放器错误 ${failure?.details}" }
        }
    }

    private data class Failure(
        val code: Int,
        val details: String,
    )

    private fun tryEpisode(
        ep: Int,
        api: ApiType,
        expected: String,
    ): Failure? {
        val data =
            try {
                runBlocking {
                    val detail = BiliHttpApi.getWebSeasonInfo(epId = ep).getResponseData()
                    val item = detail.episodes.first { it.id == ep || it.epId == ep }
                    repository.getPgcPlayData(item.aid, item.cid, ep, preferApiType = api)
                }
            } catch (error: Exception) {
                throw AssertionError("取流失败 ${error.javaClass.simpleName}")
            }
        val mode =
            when {
                data.needPay -> "preview"
                data.dashVideos.any { it.widevine != null } -> "widevine"
                else -> "clear"
            }
        check(mode == expected) { "实际轨道 $mode" }
        check(!data.needPay || data.dashVideos.none { it.widevine != null })
        return play(data, api)
    }

    private fun play(
        data: PlayData,
        api: ApiType,
    ): Failure? {
        val video = data.dashVideos.firstOrNull { it.quality == 80 && it.codecId == 7 } ?: data.dashVideos.first()
        val audio = data.dashAudios.firstOrNull()
        val media = checkNotNull(runBlocking { resolveTrackUrls(video, audio, selector, Prefs.autoSelectCdn) })
        val result = CountDownLatch(1)
        var failure: Failure? = null
        val status = AtomicReference("未请求认证")
        val client =
            factory.client
                .newBuilder()
                .eventListenerFactory { call ->
                    val request = call.request()
                    val url = request.url
                    when {
                        request.method != "POST" -> EventListener.NONE
                        url.host == "bvc-drm.bilivideo.com" && url.encodedPath == "/bili_widevine" ->
                            DrmEvents("在线许可", status)
                        url.host == "bvc-drm.bilivideo.com" -> DrmEvents("B 站设备认证", status)
                        url.host == "www.googleapis.cn" -> DrmEvents("Google 中国区设备认证", status)
                        url.host == "www.googleapis.com" -> DrmEvents("Google 主站设备认证", status)
                        else -> DrmEvents("设备认证", status)
                    }
                }.build()
        val options = VideoPlayerOptions(widevine = WidevineConfig(Prefs.widevineProvisioning))
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var player: ExoMediaPlayer
            scenario.onActivity { activity ->
                val surface = SurfaceView(activity).apply { setSecure(true) }
                activity.setContentView(surface)
                player = ExoPlayerFactory(client).create(activity.applicationContext, options)
                player.setHeader(PlayerConstants.mediaHeaders(api))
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
                            val details =
                                causes.joinToString {
                                    if (it is InvalidResponseCodeException) {
                                        "HTTP ${it.responseCode}"
                                    } else {
                                        it.javaClass.simpleName
                                    }
                                }
                            failure = Failure(error.errorCode, "${status.get()} ${error.errorCodeName} $details")
                            result.countDown()
                        }
                    },
                )
                val tracks = media.tracks
                if (tracks != null) {
                    player.playWidevine(media.video, media.audio, tracks)
                } else {
                    player.playUrl(media.video.first(), media.audio.firstOrNull())
                }
                player.prepare()
                player.start()
            }
            try {
                check(result.await(90, TimeUnit.SECONDS)) { "等待首帧超时 ${status.get()}" }
                return failure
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
