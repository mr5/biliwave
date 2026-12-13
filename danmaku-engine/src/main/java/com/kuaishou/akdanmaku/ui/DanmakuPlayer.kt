/*
 * The MIT License (MIT)
 *
 * Copyright 2021 Kwai, Inc. All rights reserved.
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of
 * this software and associated documentation files (the "Software"), to deal in
 * the Software without restriction, including without limitation the rights to
 * use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of
 * the Software, and to permit persons to whom the Software is furnished to do so,
 * subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS
 * FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
 * COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER
 * IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN
 * CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.kuaishou.akdanmaku.ui

import android.graphics.Canvas
import android.graphics.Point
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Message
import android.util.Log
import android.view.Choreographer
import com.kuaishou.akdanmaku.DanmakuConfig
import com.kuaishou.akdanmaku.data.DanmakuItem
import com.kuaishou.akdanmaku.data.DanmakuItemData
import com.kuaishou.akdanmaku.data.DataSource
import com.kuaishou.akdanmaku.ecs.DanmakuEngine
import com.kuaishou.akdanmaku.ecs.system.DataSystem
import com.kuaishou.akdanmaku.ecs.system.RenderSystem
import com.kuaishou.akdanmaku.ext.withTrace
import com.kuaishou.akdanmaku.render.DanmakuRenderer
import com.kuaishou.akdanmaku.render.SimpleRenderer
import com.kuaishou.akdanmaku.utils.Fraction
import com.kuaishou.akdanmaku.utils.ObjectPool
import java.lang.ref.WeakReference
import java.util.concurrent.Semaphore
import kotlin.math.max

/**
 *
 * 弹幕播放器，与 [DanmakuView] 形成类似于视频播放器的弹幕播放结构
 * 此类应当在共享同一个弹幕播放的场景间进行共享，它持有着
 * - 播放上下文（计时器，渲染器，缓存管理等）
 * - 渲染引擎
 * 在与一个 [DanmakuView] 绑定后会通过 [Choreographer] 进行帧同步，通过信号量在绘制和后台计算之间进行同步
 *
 * 内部具有一个用于执行计算的线程，几乎所有对外 API 均为同步返回，具体操作在此线程中进行
 *
 * @param renderer 业务端自定义的弹幕渲染器
 */
@Suppress("unused")
class DanmakuPlayer(
    private val renderer: DanmakuRenderer,
    dataSource: DataSource? = null,
) {
    companion object {
        internal const val MSG_FRAME_UPDATE = 2101
        internal const val NOTIFY_DISPLAYER_SIZE_CHANGE = 2201

        private const val PLAYER_WIDTH = 682
        const val MIN_DANMAKU_DURATION: Long = 4000
        const val MAX_DANMAKU_DURATION_HIGH_DENSITY: Long = 9000

        /**
         * 是否手动控制 Step 流程
         */
        var isManualStep = false
    }

    private var danmakuView: WeakReference<DanmakuView>? = null
    internal val engine = DanmakuEngine.get(renderer)
    private val actionThread by lazy { HandlerThread("ActionThread").apply { start() } }
    private val actionHandler by lazy { ActionHandler(actionThread.looper) }
    private val frameCallback by lazy { FrameCallback(actionHandler) }

    private var currentDisplayerWidth = 0
    private var currentDisplayerHeight = 0
    private var currentDisplayerSizeFactor = 1f
    private var config: DanmakuConfig? = null
    private var typefaceConfig: DanmakuConfig? = null

    private val drawSemaphore = Semaphore(0)

    @Volatile
    private var started = false

    @Volatile
    private var paused = false

    private val dataSystem: DataSystem?
        get() = engine.getSystem(DataSystem::class.java)

    /**
     * 弹幕埋点所需的接口
     */
    var listener: DanmakuListener? = null
        set(value) {
            if (field != value) {
                field = value
                engine.getSystem(RenderSystem::class.java)?.listener = value
            }
        }

    @Volatile
    var isReleased: Boolean = false
        private set

    val cacheHit: Fraction?
        get() = engine.getSystem(RenderSystem::class.java)?.cacheHit

    init {
        dataSource?.setListener(dataSystem)
    }

    /**
     * 运行在[actionHandler] [actionThread] 线程中
     */
    private fun postFrameCallback() {
        val choreographer = Choreographer.getInstance()
        choreographer.removeFrameCallback(frameCallback)
        if (!paused && !isReleased) choreographer.postFrameCallback(frameCallback)
    }

    private fun updateFrame(deltaTimeSeconds: Float? = null) {
        if (!started || paused || isReleased) {
            return
        }

        if (isManualStep) {
            // Time goes one step for manual debug.
            engine.step(deltaTimeSeconds)
        } else {
            // Prepare next frameCallback.
            postFrameCallback()
            // update entities before system update
            engine.preAct()
            // Wait for acquiring a permit.
            drawSemaphore.acquire()
        }
        if (!started || paused || isReleased) {
            return
        }
        withTrace("updateFrame") {
            engine.act()
            withTrace("postInvalidate") {
                danmakuView?.get()?.postInvalidateOnAnimation()
            }
        }
    }

    internal fun draw(canvas: Canvas) {
        if (isReleased) {
            return
        }
        if (!isManualStep && !paused) {
            // Time goes one step.
            engine.step()
        }
        drawSemaphore.tryAcquire()
        if (!started) {
            releaseSemaphore()
            return
        }
        engine.draw(canvas) {
            releaseSemaphore()
        }
    }

    private fun releaseSemaphore() {
        // Acquired or on the first draw(with init permit: 0).
        if (drawSemaphore.availablePermits() == 0) {
            drawSemaphore.release()
        }
    }

    /**
     * For debug use, step manually.
     */
    fun step(deltaTimeMs: Int) {
        if (isManualStep) {
            actionHandler.obtainMessage(MSG_FRAME_UPDATE, deltaTimeMs, 0).sendToTarget()
        }
    }

    /**
     * 将播放器与一个 DanmakuView 绑定，前一个被绑定的会自动解锁。
     * 绑定后弹幕的绘制将在此 View 上进行
     */
    fun bindView(danmakuView: DanmakuView) {
        this.danmakuView?.get()?.danmakuPlayer = null
        this.danmakuView = WeakReference(danmakuView)
        danmakuView.danmakuPlayer = this
        engine.context.displayer = danmakuView.displayer
        notifyDisplayerSizeChanged(danmakuView.displayer.width, danmakuView.displayer.height)
        danmakuView.postInvalidate()
    }

    /**
     * 播放弹幕
     *
     * @param danmakuConfig 弹幕配置
     */
    fun start(danmakuConfig: DanmakuConfig? = null) {
        if (isReleased) return
        danmakuConfig?.let {
            updateConfig(it)
        }
        engine.start()
        if (!started || paused) {
            started = true
            paused = false
            if (!isManualStep) {
                releaseSemaphore()
                actionHandler.post { postFrameCallback() }
            }
        }
    }

    fun pause() {
        if (isReleased) return
        engine.pause()
        if (!started || paused) return
        paused = true
        releaseSemaphore()
        actionHandler.removeMessages(MSG_FRAME_UPDATE)
        actionHandler.post {
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
    }

    fun stop() {
        seekTo(0)
        pause()
    }

    /**
     * 释放弹幕播放器，释放后弹幕播放器将不再可用。
     */
    fun release() {
        if (isReleased) {
            return
        }
        isReleased = true
        danmakuView?.get()?.danmakuPlayer = null
        danmakuView = null
        started = false
        actionHandler.removeCallbacksAndMessages(null)
        drawSemaphore.release()
        // 按队列顺序等最后一次 act() 离开后再回到主线程释放，避免 join 阻塞 UI。
        actionHandler.post {
            Choreographer.getInstance().removeFrameCallback(frameCallback)
            Handler(Looper.getMainLooper()).post { engine.release() }
            actionThread.quitSafely()
        }
    }

    fun seekTo(positionMs: Long) {
        Log.d(DanmakuEngine.TAG, "[Player] SeekTo($positionMs)")
        getConfig()?.updateFirstShown()
        engine.seekTo(max(positionMs, 0L))
    }

    /** 在内存紧张时释放空闲弹幕位图，保留屏幕上正在显示的弹幕。 */
    fun trimIdleCaches() {
        engine.context.cacheManager.trimIdleCaches()
    }

    fun getCurrentTimeMs(): Long = engine.getCurrentTimeMs()

    fun updatePlaySpeed(speed: Float) {
        engine.updateTimerFactor(speed)
    }

    fun updateData(dataList: List<DanmakuItemData>): List<DanmakuItem> {
        val items = dataList.map { obtainItem(it) }
        dataSystem?.addItems(items)
        return items
    }

    /**
     * 清空所有已加载与待处理的弹幕数据，引擎保持可用。
     *
     * 用于切换视频时丢弃旧视频的弹幕。注意 [updateData] 是增量追加而非
     * 整体替换，传入空列表不会清空数据，必须调用本方法。
     */
    fun clearData() {
        dataSystem?.clearData()
    }

    /**
     * 弹幕目前统一的数据结构就是 DanmakuItem，他是 DanmakuItemData 的超集，也是被定义为
     * 可以进行扩展的
     */
    fun updateItems(items: List<DanmakuItem>) {
        dataSystem?.addItems(items)
    }

    /** 直播没有回放需求，过期消息随播放窗口淘汰。 */
    fun sendLive(danmaku: DanmakuItemData) {
        if (!paused && !isReleased) dataSystem?.addLiveItem(obtainItem(danmaku))
    }

    fun send(danmaku: DanmakuItemData): DanmakuItem {
        val item = obtainItem(danmaku)
        dataSystem?.addItem(item)
        return item
    }

    fun send(item: DanmakuItem) {
        dataSystem?.addItem(item)
    }

    /**
     * 更新一个弹幕
     */
    fun updateItem(item: DanmakuItem) {
        dataSystem?.updateItem(item)
    }

    /** 更新弹幕配置，并保留字体变化已产生的缓存版本，避免外部旧配置使其倒退。 */
    @Synchronized
    fun updateConfig(danmakuConfig: DanmakuConfig?) {
        val oldConfig = config
        // 业务端可能重提旧对象；先复制，避免给旧缓存队列持有的配置追写新字体版本。
        val updatedConfig = if (typefaceConfig != null) danmakuConfig?.copy() else danmakuConfig
        config = updatedConfig
        if (updatedConfig == null) return

        typefaceConfig?.let { typefaceConfig ->
            preserveTypefaceGenerations(updatedConfig, engine.context.config)
            preserveTypefaceGenerations(updatedConfig, typefaceConfig)
            oldConfig?.let { preserveTypefaceGenerations(updatedConfig, it) }
        }

        if (oldConfig != null && updatedConfig.rollingSpeedFactor != oldConfig.rollingSpeedFactor) {
            updatedConfig.rollingSpeedFactor = oldConfig.rollingSpeedFactor
        }

        engine.updateConfig(updatedConfig)

        if (currentDisplayerWidth > 0) {
            updateViewportState(currentDisplayerWidth, currentDisplayerHeight, currentDisplayerSizeFactor, true)
        }
    }

    /**
     * 为默认文字渲染器注入主题字形，并使尺寸、布局和 bitmap 缓存重新生成。
     *
     * 相同字形实例重复传入或使用其他自定义渲染器时返回 false，不触发缓存失效。
     * 不修改字号、描边、遮罩、重叠或滚动速度设置。
     */
    @Synchronized
    fun updateTypefaces(
        regular: Typeface,
        bold: Typeface,
    ): Boolean {
        if (isReleased || (renderer as? SimpleRenderer)?.updateTypefaces(regular, bold) != true) return false
        // 旧队列持有旧 config，必须用新快照升级版本，不能把旧 bitmap 标记成新字形。
        val updated = (config ?: engine.context.config).copy()
        preserveTypefaceGenerations(updated, engine.context.config)
        typefaceConfig?.let { preserveTypefaceGenerations(updated, it) }
        updated.updateMeasure()
        updated.updateCache()
        updated.updateLayout()
        updated.updateRetainer()
        updated.updateRender()
        typefaceConfig = updated
        engine.context.cacheManager.clearMeasureCache()
        updateConfig(updated)
        danmakuView?.get()?.postInvalidate()
        return true
    }

    private fun preserveTypefaceGenerations(
        target: DanmakuConfig,
        minimum: DanmakuConfig,
    ) {
        // VM 仍可提交字体切换前保存的 copy；通过更新方法同时维护 allGeneration。
        repeat((minimum.measureGeneration - target.measureGeneration).coerceAtLeast(0)) { target.updateMeasure() }
        repeat((minimum.cacheGeneration - target.cacheGeneration).coerceAtLeast(0)) { target.updateCache() }
        repeat((minimum.layoutGeneration - target.layoutGeneration).coerceAtLeast(0)) { target.updateLayout() }
        repeat((minimum.retainerGeneration - target.retainerGeneration).coerceAtLeast(0)) { target.updateRetainer() }
        repeat((minimum.renderGeneration - target.renderGeneration).coerceAtLeast(0)) { target.updateRender() }
    }

    fun getConfig(): DanmakuConfig? = engine.getConfig()

    fun getDanmakusAtPoint(point: Point): List<DanmakuItem>? =
        engine.getSystem(RenderSystem::class.java)?.getDanmakus(point)

    fun getDanmakusInRect(hitRect: RectF): List<DanmakuItem>? =
        engine.getSystem(RenderSystem::class.java)?.getDanmakus(hitRect)

    fun hold(item: DanmakuItem?) {
        dataSystem?.hold(item)
    }

    fun obtainItem(danmaku: DanmakuItemData): DanmakuItem = ObjectPool.obtainItem(danmaku, this)

    fun releaseItem(item: DanmakuItem) {
        ObjectPool.releaseItem(item)
    }

    /**
     * 设置滚动弹幕的速度系数
     * @param factor 速度系数。
     */
    fun setDanmakuRollingSpeed(factor: Float) {
        if (factor <= 0) return

        if (factor != config?.rollingSpeedFactor) {
            config?.rollingSpeedFactor = factor
        }

        // 使用当前保存的尺寸重新计算时长
        updateViewportState(currentDisplayerWidth, currentDisplayerHeight, currentDisplayerSizeFactor, true)
    }

    internal fun notifyDisplayerSizeChanged(
        width: Int,
        height: Int,
    ) {
        val displayer = engine.context.displayer
        updateViewportState(width, height, displayer.getViewportSizeFactor())
        updateMaxDanmakuDuration()
        if (displayer.width != width || displayer.height != height) {
            Log.d(DanmakuEngine.TAG, "notifyDisplayerSizeChanged($width, $height)")
            displayer.width = width
            displayer.height = height
            actionHandler.obtainMessage(NOTIFY_DISPLAYER_SIZE_CHANGE).sendToTarget()
        }
    }

    private fun updateViewportState(
        width: Int,
        height: Int,
        viewportSizeFactor: Float,
        forceUpdate: Boolean = false,
    ) {
        val config = this.config ?: return
        if (currentDisplayerWidth != width ||
            currentDisplayerHeight != height ||
            currentDisplayerSizeFactor != viewportSizeFactor ||
            forceUpdate
        ) {
            val duration =
                (DanmakuConfig.DEFAULT_DURATION * (viewportSizeFactor * width / PLAYER_WIDTH)).toLong()

            if (config.rollingDurationMs != duration) {
                config.rollingDurationMs = duration
                config.updateRetainer()
                config.updateLayout()
                config.updateVisibility()
            }
            Log.d("XanaDanmaku", "[Factor] update rolling duration to $duration")
            currentDisplayerWidth = width
            currentDisplayerHeight = height
            currentDisplayerSizeFactor = viewportSizeFactor
        }
    }

    private fun updateMaxDanmakuDuration() {
        // FIXME distinguish differ danmaku type duration
    }

    private inner class ActionHandler(
        looper: Looper,
    ) : Handler(looper) {
        override fun handleMessage(msg: Message) {
            when (msg.what) {
                MSG_FRAME_UPDATE -> {
                    val deltaTimeSeconds =
                        if (msg.arg1 > 0) {
                            msg.arg1 / 1000.0f
                        } else {
                            null
                        }
                    updateFrame(deltaTimeSeconds)
                }
                NOTIFY_DISPLAYER_SIZE_CHANGE -> {
                    val newConfig = engine.context.config
                    newConfig.updateLayout()
                    newConfig.updateMeasure()
                    newConfig.updateCache()
                    newConfig.updateRetainer()
                }
            }
        }
    }

    private class FrameCallback(
        handler: Handler,
    ) : Choreographer.FrameCallback {
        private val handlerWeakReference = WeakReference(handler)

        override fun doFrame(frameTimeNanos: Long) {
            val handler = handlerWeakReference.get() ?: return
            handler.removeMessages(MSG_FRAME_UPDATE)
            handler.sendEmptyMessage(MSG_FRAME_UPDATE)
        }
    }
}
