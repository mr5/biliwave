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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 从 VideoShot 的 sprite sheet 中提取指定时间点的缩略图帧。
 *
 * 通过二分查找定位最近的帧索引，计算该帧在 sprite sheet 网格中的位置，
 * 仅解码当前帧，缺失或不可用的预览返回 null。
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
    val index = findClosestValueIndex(times, time.coerceIn(0, 65535).toUShort())
    val singleImgCount = (imageCountX.toLong() * imageCountY).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val imagesIndex = index / singleImgCount
    val imageIndex = index % singleImgCount

    val url = imageUrls.getOrNull(imagesIndex)
    if (url != null) {
        return cache.decodeFrame(index, null, imageIndex, imageCountX, imageCountY, url)
    }
    val image = images.getOrNull(imagesIndex) ?: return null
    return cache.decodeFrame(index, image, imageIndex, imageCountX, imageCountY)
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
 * 最多缓存 3 帧及最后一张压缩拼图，每帧最长边不超过 512 像素。
 */
class VideoShotImageCache {
    private val memoryCache = LruCache<Int, Bitmap>(3)
    private val regionLock = Mutex()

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
            BiliHttpApi.downloadPreview(url, MAX_SHEET_BYTES)?.also { lastSheet = url to it }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val MAX_SHEET_BYTES = 4 * 1024 * 1024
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
                    val bitmap = decodeRegion(bytes, cell, columns, rows)
                    if (bitmap != null) memoryCache.put(index, bitmap) else lastSheet = null
                    bitmap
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
            val decoder = BitmapRegionDecoder.newInstance(data, 0, data.size, false) ?: return null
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
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
    }
}

/**
 * 缩略图帧信息。
 *
 * @property spriteSheet 当前帧的位图
 * @property srcRect 目标帧在 sprite sheet 中的矩形区域
 */
data class SpriteFrame(
    val spriteSheet: ImageBitmap,
    val srcRect: IntRect,
)
