package dev.frost819.newbv.app.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntRect
import dev.frost819.newbv.biliapi.entity.video.VideoShot
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.player.PlaybackMemoryBudget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * 从 VideoShot 的 sprite sheet 中提取指定时间点的缩略图帧。
 *
 * 通过二分查找定位最近的帧索引，计算该帧在 sprite sheet 网格中的位置，
 * 小堆设备只解码当前帧，其他设备复用整张拼图。缺失或不可用的预览返回 null。
 *
 * @param time 目标时间（秒）
 * @param cache 图片解码 LRU 缓存
 * @return 缩略图帧信息
 */
suspend fun VideoShot.getSpriteFrame(
    time: Int,
    cache: VideoShotImageCache,
): SpriteFrame? {
    if (times.isEmpty() || imageCountX <= 0 || imageCountY <= 0) return null
    val index = findClosestValueIndex(times, time.toUShort())
    val singleImgCount = (imageCountX.toLong() * imageCountY).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val imagesIndex = index / singleImgCount
    val imageIndex = index % singleImgCount

    val url = imageUrls.getOrNull(imagesIndex)
    if (url != null) {
        return cache.decodeFrame(index, null, imageIndex, imageCountX, imageCountY, url)
    }
    val image = images.getOrNull(imagesIndex) ?: return null
    if (PlaybackMemoryBudget.current != null) {
        return cache.decodeFrame(index, image, imageIndex, imageCountX, imageCountY)
    }

    val spriteSheet = cache.getOrDecodeImage(imagesIndex, image).asImageBitmap()

    val cellWidth = spriteSheet.width / imageCountX
    val cellHeight = spriteSheet.height / imageCountY

    val left = (imageIndex % imageCountX) * cellWidth
    val top = (imageIndex / imageCountX) * cellHeight

    return SpriteFrame(
        spriteSheet = spriteSheet,
        srcRect = IntRect(left, top, left + cellWidth, top + cellHeight),
    )
}

/**
 * 二分查找最接近目标值的索引。
 */
private fun findClosestValueIndex(
    array: List<UShort>,
    target: UShort,
): Int {
    var left = 0
    var right = array.size - 1
    while (left < right) {
        val mid = left + (right - left) / 2
        if (array[mid] < target) {
            left = mid + 1
        } else {
            right = mid
        }
    }
    return left
}

/**
 * VideoShot 图片解码 LRU 缓存。
 *
 * 缓存最近解码的 3 张位图（小堆设备为单帧），避免重复解码。
 * 使用 [ConcurrentHashMap] 去重并发解码任务。
 * 位图使用 RGB_565 配置以节省内存（2 字节/像素）。
 */
class VideoShotImageCache {
    private val memoryCache = LruCache<Int, Bitmap>(3)
    private val regionLock = Mutex()
    private val activeTasks = ConcurrentHashMap<Int, Deferred<Bitmap>>()

    @Volatile
    private var lastSheet: Pair<String, ByteArray>? = null

    init {
        if (Build.VERSION.SDK_INT in 21..22) LegacyPlaybackCaches.track(this)
    }

    internal fun trim() {
        lastSheet = null
        memoryCache.evictAll()
    }

    // 只在 regionLock 内下载，快速拖动时允许取消旧请求，不让预览错误中断播放。
    private suspend fun fetchSheet(url: String): ByteArray? {
        lastSheet?.let { if (it.first == url) return it.second }
        lastSheet = null
        return try {
            BiliHttpApi.download(url).also { lastSheet = url to it }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        val bitmapOptions =
            BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.RGB_565
                inScaled = false
            }
    }

    // 连续拖动时串行解码，避免多个原生解码器同时持有压缩数据。缓存实例仅属于一个视频。
    internal suspend fun decodeFrame(
        index: Int,
        data: ByteArray?,
        cell: Int,
        columns: Int,
        rows: Int,
        url: String? = null,
    ): SpriteFrame? =
        withContext(Dispatchers.IO) {
            val frame =
                regionLock.withLock {
                    memoryCache.get(index)?.let { return@withLock it }
                    val bytes = data ?: url?.let { fetchSheet(it) } ?: return@withLock null
                    decodeRegion(bytes, cell, columns, rows)?.also { memoryCache.put(index, it) }
                } ?: return@withContext null
            SpriteFrame(frame.asImageBitmap(), IntRect(0, 0, frame.width, frame.height))
        }

    @Suppress("DEPRECATION")
    private fun decodeRegion(
        data: ByteArray,
        cell: Int,
        columns: Int,
        rows: Int,
    ): Bitmap? {
        try {
            val decoder = BitmapRegionDecoder.newInstance(data, 0, data.size, false)
            try {
                val width = decoder.width / columns
                val height = decoder.height / rows
                if (width == 0 || height == 0) return null
                val left = cell % columns * width
                val top = cell / columns * height
                val bounds = Rect(left, top, left + width, top + height)
                // 限制异常网格的单帧大小，防止退化成整张大图。
                val options =
                    BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.RGB_565
                        inSampleSize = 1
                        while (maxOf(width, height) / inSampleSize > 512) inSampleSize *= 2
                    }
                return decoder.decodeRegion(bounds, options)
            } finally {
                decoder.recycle()
            }
        } catch (_: IOException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        }
    }

    /**
     * 获取或解码指定索引的 sprite sheet 位图。
     *
     * 如果缓存命中则直接返回，否则异步解码并缓存。
     * 相同索引的并发请求会复用同一个解码任务。
     *
     * @param imagesIndex sprite sheet 索引
     * @param imageData 图片二进制数据
     * @return 解码后的位图
     */
    suspend fun getOrDecodeImage(
        imagesIndex: Int,
        imageData: ByteArray,
    ): Bitmap =
        coroutineScope {
            memoryCache.get(imagesIndex)?.let { return@coroutineScope it }

            val task =
                activeTasks.getOrPut(imagesIndex) {
                    async(Dispatchers.IO) {
                        val decoded =
                            BitmapFactory.decodeByteArray(
                                imageData,
                                0,
                                imageData.size,
                                bitmapOptions,
                            )
                        memoryCache.put(imagesIndex, decoded)
                        decoded
                    }
                }
            try {
                return@coroutineScope task.await()
            } finally {
                activeTasks.remove(imagesIndex)
            }
        }
}

/**
 * 缩略图帧信息。
 *
 * @property spriteSheet 完整的 sprite sheet 位图
 * @property srcRect 目标帧在 sprite sheet 中的矩形区域
 */
data class SpriteFrame(
    val spriteSheet: ImageBitmap,
    val srcRect: IntRect,
)
