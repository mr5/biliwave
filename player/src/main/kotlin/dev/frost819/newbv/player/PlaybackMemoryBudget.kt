package dev.frost819.newbv.player

import android.app.ActivityManager
import android.os.Build
import android.util.Log

/**
 * 旧系统的播放内存预算。仅限制预取和空闲缓存，保留起播时间、清晰度和解码器选择。
 *
 * @property bufferBytes Media3 音视频合计预取目标。
 * @property bitmapCacheBytes 图片缓存和空闲弹幕位图池各自的上限。
 */
class PlaybackMemoryBudget private constructor(
    val bufferBytes: Int,
    val bitmapCacheBytes: Int,
) {
    companion object {
        private const val MIB = 1024 * 1024

        /** 当前进程的预算，返回 null 时沿用各组件原配置。 */
        @Volatile
        var current = forDevice(Build.VERSION.SDK_INT, Runtime.getRuntime().maxMemory())
            private set

        /** 在播放器和图片加载器创建前读取普通堆档位，避免大堆授权同步放大预取。 */
        fun initializeLegacy(manager: ActivityManager) {
            if (Build.VERSION.SDK_INT !in 21..22) return
            val normalMiB = manager.memoryClass.takeIf { it > 0 } ?: 48
            val maxBytes = Runtime.getRuntime().maxMemory()
            val budget = forDevice(Build.VERSION.SDK_INT, maxBytes, normalMiB.toLong() * MIB)
            current = budget
            Log.i(
                "BiliWaveMemory",
                "normalMiB=$normalMiB maxBytes=$maxBytes buffer=${budget?.bufferBytes} cache=${budget?.bitmapCacheBytes}",
            )
        }

        internal fun forDevice(
            sdk: Int,
            maxHeapBytes: Long,
            normalHeapBytes: Long = maxHeapBytes,
        ): PlaybackMemoryBudget? {
            if (sdk == 23 && maxHeapBytes <= 128L * MIB) {
                return PlaybackMemoryBudget((maxHeapBytes / 8).toInt(), (maxHeapBytes / 16).toInt())
            }
            if (sdk !in 21..22) return null
            val heap = minOf(normalHeapBytes, maxHeapBytes)
            val target = (heap / 8).toInt()
            return when {
                // 低于 48 MiB 继续按比例收缩，不强求 6 MiB 的缓冲。
                heap <= 64L * MIB -> PlaybackMemoryBudget(target, minOf(3 * MIB, (heap / 16).toInt()))
                heap <= 128L * MIB -> PlaybackMemoryBudget(maxOf(12 * MIB, target), 6 * MIB)
                heap <= 256L * MIB -> PlaybackMemoryBudget(maxOf(24 * MIB, target), 12 * MIB)
                else -> null
            }
        }
    }
}
