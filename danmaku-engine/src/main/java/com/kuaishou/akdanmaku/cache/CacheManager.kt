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

package com.kuaishou.akdanmaku.cache

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Message
import android.util.Log
import com.kuaishou.akdanmaku.DanmakuConfig
import com.kuaishou.akdanmaku.DanmakuConfig.Companion.CACHE_POOL_MAX_MEMORY_SIZE
import com.kuaishou.akdanmaku.data.DanmakuItem
import com.kuaishou.akdanmaku.data.DanmakuItemData
import com.kuaishou.akdanmaku.data.ItemState
import com.kuaishou.akdanmaku.data.state.DrawState
import com.kuaishou.akdanmaku.ecs.DanmakuEngine
import com.kuaishou.akdanmaku.ext.withTrace
import com.kuaishou.akdanmaku.render.DanmakuRenderer
import com.kuaishou.akdanmaku.ui.DanmakuDisplayer
import com.kuaishou.akdanmaku.utils.Size
import java.util.Collections

/**
 * 缓存管理器，用于完成后台缓存绘制与管理缓存相关对象
 *
 * @author Xana
 * @since 2021-06-24
 */
@Suppress("unused")
class CacheManager(
    private val callbackHandler: Handler,
    private val renderer: DanmakuRenderer,
) {
    private var available = false
    private val cacheThread by lazy {
        HandlerThread(THREAD_NAME).apply {
            start()
            available = true
        }
    }
    private val cacheHandler by lazy { CacheHandler(cacheThread.looper) }
    private var cancelFlag = false

    private val measureSizeCache = Collections.synchronizedMap(mutableMapOf<Long, Size>())

    val cachePool = DrawingCachePool(CACHE_POOL_MAX_MEMORY_SIZE)
    var isReleased: Boolean = false
        private set

    fun requestBuildCache(
        item: DanmakuItem,
        displayer: DanmakuDisplayer,
        config: DanmakuConfig,
    ) {
        cacheHandler
            .obtainMessage(
                WORKER_MSG_BUILD_CACHE,
                CacheInfo(item, displayer, config),
            ).sendToTarget()
    }

    fun requestMeasure(
        item: DanmakuItem,
        displayer: DanmakuDisplayer,
        config: DanmakuConfig,
    ) {
        cacheHandler
            .obtainMessage(
                WORKER_MSG_BUILD_MEASURE,
                CacheInfo(item, displayer, config),
            ).sendToTarget()
    }

    /**
     * 发送一个 build 结束的请求，放置在当前若干 build_cache 消息后，当此批次缓存完成后会发送一个回调消息
     */
    fun requestBuildSign() {
        cacheHandler.removeMessages(WORKER_MSG_RENDER_SIGN)
        cacheHandler.sendEmptyMessage(WORKER_MSG_RENDER_SIGN)
    }

    fun cancelAllRequests() {
        cacheHandler.removeCallbacksAndMessages(null)
        cancelFlag = true
    }

    fun requestRelease() {
        cancelAllRequests()
        cacheHandler.sendEmptyMessage(WORKER_MSG_RELEASE)
    }

    fun destroyCache(cache: DrawingCache) {
        if (cache == DrawingCache.EMPTY_DRAWING_CACHE) return
        cacheHandler.obtainMessage(WORKER_MSG_DESTROY, cache).sendToTarget()
    }

    fun releaseCache(cache: DrawingCache) {
        if (cache == DrawingCache.EMPTY_DRAWING_CACHE) return
        cacheHandler.obtainMessage(WORKER_MSG_RELEASE_ITEM, cache).sendToTarget()
    }

    /** 在缓存工作线程释放闲置位图，不取消正在渲染的任务。 */
    fun trimIdleCaches() {
        if (available && !isReleased) cacheHandler.sendEmptyMessage(WORKER_MSG_TRIM_IDLE)
    }

    fun clearMeasureCache() {
        cacheHandler.obtainMessage(WORKER_MSG_CLEAR_CACHE).sendToTarget()
    }

    fun getDanmakuSize(danmaku: DanmakuItemData): Size? =
        synchronized(measureSizeCache) {
            measureSizeCache[danmaku.danmakuId]
        }

    fun release() {
        if (available) {
            cancelAllRequests()
            try {
                cacheThread.quitSafely()
            } catch (e: Exception) {
                Log.w(DanmakuEngine.TAG, "CacheManager release failed", e)
            }
        }
        available = false
    }

    private class CacheInfo(
        val item: DanmakuItem,
        val displayer: DanmakuDisplayer,
        val config: DanmakuConfig,
    )

    private inner class CacheHandler(
        looper: Looper,
    ) : Handler(looper) {
        override fun handleMessage(msg: Message) {
            when (msg.what) {
                WORKER_MSG_BUILD_MEASURE -> {
                    val info = msg.obj as? CacheInfo ?: return
                    val config = info.config
                    val item = info.item
                    if (cancelFlag) {
                        Log.d(DanmakuEngine.TAG, "[CacheManager] cancel cache.")
                        cancelFlag = false
                        return
                    }

                    withTrace("CacheManager_checkMeasure") {
                        val drawState = item.drawState
                        // check measure
                        if (!drawState.isMeasured(config.measureGeneration)) {
                            val size = renderer.measure(item, info.displayer, config)
                            drawState.width = size.width.toFloat()
                            drawState.height = size.height.toFloat()
                            drawState.measureGeneration = config.measureGeneration
                            item.state = ItemState.Measured
                        }
                    }
                }
                WORKER_MSG_BUILD_CACHE -> {
                    val info = msg.obj as? CacheInfo ?: return

                    withTrace("CacheManager_buildCache") {
                        val config = info.config
                        val item = info.item
                        val drawState = item.drawState

                        withTrace("CacheManager_checkCache") {
                            // check drawingCache
                            if (drawState.drawingCache.get() == null ||
                                drawState.drawingCache == DrawingCache.EMPTY_DRAWING_CACHE ||
                                isSizeJustified(drawState)
                            ) {
                                if (drawState.drawingCache != DrawingCache.EMPTY_DRAWING_CACHE &&
                                    drawState.drawingCache.get() != null
                                ) {
                                    drawState.drawingCache.decreaseReference()
                                }
                                drawState.drawingCache =
                                    cachePool.acquire(drawState.width.toInt(), drawState.height.toInt())
                                        ?: DrawingCache().build(
                                            drawState.width.toInt(),
                                            drawState.height.toInt(),
                                            info.displayer.densityDpi,
                                            checkSize = true,
                                        )
                                drawState.drawingCache.erase()
                                drawState.drawingCache.increaseReference()
                                drawState.drawingCache.cacheManager = this@CacheManager
                            }
                        }

                        withTrace("CacheManager_drawCache") {
                            val holder = drawState.drawingCache.get()
                            if (holder == null) {
                                cachePool.release(drawState.drawingCache)
                                drawState.drawingCache = DrawingCache.EMPTY_DRAWING_CACHE
                                item.state = ItemState.Error
                                return
                            }
                            // draw cache
                            synchronized(drawState) {
                                try {
                                    renderer.draw(item, holder.canvas, info.displayer, config)
                                    item.state = ItemState.Rendered
                                    item.drawState.cacheGeneration = config.cacheGeneration
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                    item.state = ItemState.Error
                                }
                            }
                        }
                    }
                }
                WORKER_MSG_SEEK -> {
                    removeCallbacksAndMessages(null)
                }
                WORKER_MSG_TRIM_IDLE -> cachePool.clear()
                WORKER_MSG_CLEAR_CACHE -> {
                    synchronized(measureSizeCache) {
                        measureSizeCache.clear()
                    }
                }
                WORKER_MSG_DESTROY -> {
                    (msg.obj as? DrawingCache)?.destroy()
                }
                WORKER_MSG_RELEASE_ITEM -> {
                    (msg.obj as? DrawingCache)?.let { if (!cachePool.release(it)) it.destroy() }
                }
                WORKER_MSG_RENDER_SIGN -> {
                    callbackHandler.sendEmptyMessage(MSG_CACHE_RENDER)
                }
                WORKER_MSG_RELEASE -> {
                    cachePool.clear()
                    isReleased = true
                    cacheThread.quitSafely()
                }
            }
        }

        private fun isSizeJustified(drawState: DrawState): Boolean =
            drawState.drawingCache.width < drawState.width ||
                drawState.drawingCache.height < drawState.height ||
                drawState.drawingCache.width - drawState.width > 5 ||
                drawState.drawingCache.height - drawState.height > 5
    }

    companion object {
        const val THREAD_NAME = "AkDanmaku-Cache"

        private const val WORKER_MSG_RELEASE = -100

        private const val WORKER_MSG_RENDER_SIGN = -1
        private const val WORKER_MSG_BUILD_MEASURE = 0
        private const val WORKER_MSG_BUILD_CACHE = 1
        private const val WORKER_MSG_SEEK = 2
        private const val WORKER_MSG_CLEAR_CACHE = 3
        private const val WORKER_MSG_DESTROY = 4
        private const val WORKER_MSG_RELEASE_ITEM = 5
        private const val WORKER_MSG_TRIM_IDLE = 6

        const val MSG_CACHE_RENDER = -1
        const val MSG_CACHE_MEASURED = 0
        const val MSG_CACHE_BUILT = 1
        const val MSG_CACHE_FAILED = 2
    }
}
