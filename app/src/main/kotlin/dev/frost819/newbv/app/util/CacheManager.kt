package dev.frost819.newbv.app.util

import android.content.Context
import coil3.SingletonImageLoader
import coil3.disk.DiskCache

/** 图片缓存只通过 Coil 访问。目录内可能同时存在快照、写入中的条目和索引。 */
class CacheManager(
    private val diskCache: () -> DiskCache?,
) {
    constructor(context: Context) : this({ SingletonImageLoader.get(context).diskCache })

    fun cacheSize(): Long = diskCache()?.size ?: 0L

    fun clearAll() {
        diskCache()?.clear()
    }

    companion object {
        const val IMAGE_CACHE_DIR = "image_cache"
        const val BYTES_PER_MB = 1024L * 1024L
        const val THRESHOLD_UNLIMITED = 0

        /** Coil 的容量在构造时指定，关闭自动清理时沿用原有的 1 TiB 上限。 */
        fun diskLimit(
            autoClean: Boolean,
            thresholdMb: Int,
        ): Long = if (autoClean && thresholdMb > 0) thresholdMb * BYTES_PER_MB else 1L shl 40
    }
}
