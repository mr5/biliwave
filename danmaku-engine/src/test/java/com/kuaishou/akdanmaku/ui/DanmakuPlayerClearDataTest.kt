package com.kuaishou.akdanmaku.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Point
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import com.badlogic.ashley.core.EntitySystem
import com.google.common.truth.Truth.assertThat
import com.kuaishou.akdanmaku.DanmakuConfig
import com.kuaishou.akdanmaku.cache.CacheManager
import com.kuaishou.akdanmaku.data.DanmakuItem
import com.kuaishou.akdanmaku.data.DanmakuItemData
import com.kuaishou.akdanmaku.data.ItemState
import com.kuaishou.akdanmaku.ecs.system.DataSystem
import com.kuaishou.akdanmaku.ecs.system.RenderSystem
import com.kuaishou.akdanmaku.ext.withTrace
import com.kuaishou.akdanmaku.render.SimpleRenderer
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTrace
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * [DanmakuPlayer.clearData] 的 Robolectric 测试。
 *
 * 验证切视频场景下旧弹幕数据的完整清理：实体移除、id 去重集合复位。
 * 注意 [DanmakuPlayer.updateData] 是增量追加语义，这是 clearData 存在的原因。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DanmakuPlayerClearDataTest {
    /** 构造一条滚动弹幕数据。 */
    private fun item(
        id: Long,
        positionMs: Long,
    ) = DanmakuItemData(
        danmakuId = id,
        position = positionMs,
        content = "danmaku-$id",
        mode = DanmakuItemData.DANMAKU_MODE_ROLLING,
        textSize = 25,
        textColor = Color.WHITE,
    )

    @Test
    fun `nested traces close on missing holder and rendering failure`() {
        fun draw(holder: Any?) {
            withTrace("build") {
                withTrace("draw") {
                    if (holder == null) return
                    error("invalid frame")
                }
            }
        }

        val initial = ShadowTrace.getCurrentSections().size
        draw(null)
        assertThat(ShadowTrace.getCurrentSections()).hasSize(initial)
        assertThat(runCatching { draw(Any()) }.isFailure).isTrue()
        assertThat(ShadowTrace.getCurrentSections()).hasSize(initial)
    }

    @Test
    fun `two hours of live bursts retain only the active time window`() {
        val player = DanmakuPlayer(SimpleRenderer())
        val data = requireNotNull(player.engine.getSystem(DataSystem::class.java))
        val sizes = mutableListOf<Int>()
        try {
            for (minute in 1..120) {
                val now = minute * 60_000L
                player.seekTo(now)
                repeat(64) { player.sendLive(item(minute * 100L + it, now)) }
                player.engine.preAct()
                if (minute == 30 || minute == 60 || minute == 120) sizes.add(data.historySize)
            }
            assertThat(sizes).containsExactly(64, 64, 64).inOrder()
        } finally {
            player.release()
        }
    }

    @Test
    fun `render signals readiness even when hidden and releases its hit testing snapshot`() {
        val player = DanmakuPlayer(SimpleRenderer())
        val renderer = requireNotNull(player.engine.getSystem(RenderSystem::class.java))
        var signals = 0
        try {
            player.engine.start()
            renderer.update(0f)
            val initial = ShadowTrace.getCurrentSections().size
            val failure = runCatching { renderer.draw(Canvas()) { error("interrupted") } }
            assertThat(failure.isFailure).isTrue()
            assertThat(ShadowTrace.getCurrentSections()).hasSize(initial)
            renderer.draw(Canvas()) { signals++ }
            assertThat(renderer.getDanmakus(Point())).isEmpty()
            player.engine.context.config.visibility = false
            renderer.draw(Canvas()) { signals++ }
            assertThat(signals).isEqualTo(2)
            assertThat(renderer.getDanmakus(Point())).isNull()
            player.engine.context.config.visibility = true
            renderer.release()
            assertThat(renderer.getDanmakus(Point())).isNull()
        } finally {
            player.release()
        }
    }

    @Test
    fun `live history expires and vod history remains available for backward seeks`() {
        val player = DanmakuPlayer(SimpleRenderer())
        val data = requireNotNull(player.engine.getSystem(DataSystem::class.java))
        player.sendLive(item(1, 1000))
        player.engine.preAct()
        player.seekTo(120_000)
        player.engine.preAct()
        assertThat(data.historySize).isEqualTo(0)
        player.clearData()
        player.updateData(listOf(item(2, 1000)))
        player.engine.preAct()
        assertThat(data.historySize).isEqualTo(1)
        player.release()
    }

    @Test
    fun `trimming idle bitmaps preserves freshly measured and rendered live items`() {
        val callbackThread = HandlerThread("CacheCallback").apply { start() }
        val ready = CountDownLatch(1)
        val callback =
            Handler(callbackThread.looper) { message ->
                if (message.what == CacheManager.MSG_CACHE_RENDER) ready.countDown()
                true
            }
        val cache = CacheManager(callback, SimpleRenderer())
        val active = DanmakuItem(item(1, 0))
        try {
            val config = DanmakuConfig()
            val displayer = DanmakuView.ViewDisplayer()
            cache.requestMeasure(active, displayer, config)
            cache.requestBuildCache(active, displayer, config)
            cache.trimIdleCaches()
            cache.requestBuildSign()
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue()
            assertThat(active.state).isEqualTo(ItemState.Rendered)
            assertThat(active.drawState.isMeasured(config.measureGeneration)).isTrue()
            assertThat(active.drawState.drawingCache.get()).isNotNull()
        } finally {
            active.cacheRecycle()
            cache.release()
            callbackThread.quitSafely()
        }
    }

    @Test
    fun `stopping resets the frame clock and restarting preserves playback speed`() {
        val player = DanmakuPlayer(SimpleRenderer())
        val frames = LinkedBlockingQueue<Long>()
        val manual = DanmakuPlayer.isManualStep
        DanmakuPlayer.isManualStep = true
        try {
            // 同一队列上回读帧结束后的时间，避免主线程和引擎争用计时器。
            player.engine.addSystem(
                object : EntitySystem() {
                    override fun update(deltaTime: Float) {
                        Handler(requireNotNull(Looper.myLooper())).post { frames.add(player.getCurrentTimeMs()) }
                    }
                },
            )
            player.start()
            player.seekTo(1_000)
            player.updatePlaySpeed(2f)
            player.step(125)
            assertThat(frames.poll(5, TimeUnit.SECONDS)).isEqualTo(1_250L)

            player.stop()
            assertThat(player.engine.isPaused).isTrue()
            assertThat(player.getCurrentTimeMs()).isEqualTo(0L)
            player.start()
            player.step(250)
            assertThat(frames.poll(5, TimeUnit.SECONDS)).isEqualTo(500L)
        } finally {
            player.release()
            DanmakuPlayer.isManualStep = manual
        }
    }

    @Test
    fun `paused live player drops incoming messages and resumes on start`() {
        val player = DanmakuPlayer(SimpleRenderer())
        val data = requireNotNull(player.engine.getSystem(DataSystem::class.java))
        DanmakuPlayer.isManualStep = true
        try {
            player.start()
            player.pause()
            player.sendLive(item(1, 1000))
            player.engine.preAct()
            assertThat(data.historySize).isEqualTo(0)
            player.start()
            player.sendLive(item(2, 1000))
            player.engine.preAct()
            assertThat(data.historySize).isEqualTo(1)
        } finally {
            DanmakuPlayer.isManualStep = false
            player.release()
        }
    }

    @Test
    fun `clearData removes entities and allows re-adding same danmakuId`() {
        val player = DanmakuPlayer(SimpleRenderer())
        player.updateData(listOf(item(1, 1_000)))
        // preAct 驱动 DataSystem：处理待加入数据 → 切片 → 创建实体
        player.engine.preAct()
        assertThat(player.engine.entities.size()).isEqualTo(1)

        // 清空后实体全部移除
        player.clearData()
        player.engine.preAct()
        assertThat(player.engine.entities.size()).isEqualTo(0)

        // 同 id 弹幕可重新加入并创建实体（idSet 已随 clearData 复位）
        player.updateData(listOf(item(1, 2_000)))
        player.engine.preAct()
        assertThat(player.engine.entities.size()).isEqualTo(1)

        player.release()
    }

    @Test
    fun `clearData on fresh player keeps engine usable`() {
        val player = DanmakuPlayer(SimpleRenderer())
        player.clearData()
        player.engine.preAct()

        player.updateData(listOf(item(2, 500)))
        player.engine.preAct()
        assertThat(player.engine.entities.size()).isEqualTo(1)

        player.release()
    }
}
