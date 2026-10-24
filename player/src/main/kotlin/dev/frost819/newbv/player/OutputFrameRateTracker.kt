package dev.frost819.newbv.player

import kotlin.math.ceil

/** 输出帧时间窗口汇总；1% Low 为最慢 1% 帧间隔的均值取倒数。 */
internal data class OutputFrameRateStats(
    val averageFps: Double,
    val lowOnePercentFps: Double,
    val intervalCount: Int,
)

/**
 * 使用视频输出的单调时钟时间戳计算最近十秒帧率，不代表显示面板的物理刷新率。
 *
 * 采集仅写入固定大小环形数组，保持 O(1)；窗口过滤和排序仅在读取诊断信息时执行。
 * 暂停、跳转、切流或解码器重建由调用方 [reset]；逆向时间跳变也会自动清空窗口。
 * 少于 3 个间隔或不足一秒时不提供结果，避免首帧或暖启动产生虚假的高帧率。
 */
internal class OutputFrameRateTracker(
    private val maxSamples: Int = 4096,
    private val windowNs: Long = 10_000_000_000L,
) {
    private val timestamps = LongArray(maxSamples)
    private var next = 0
    private var count = 0
    private var lastTimestamp: Long? = null

    init {
        require(maxSamples >= 2)
        require(windowNs > 0)
    }

    /** 记录即将输出的视频帧 releaseTimeNs，同时间戳的重复通知不形成新帧间隔。 */
    @Synchronized
    fun onFrame(releaseTimeNs: Long) {
        val previous = lastTimestamp
        if (previous != null && releaseTimeNs == previous) return
        if (previous != null && releaseTimeNs < previous) reset()
        timestamps[next] = releaseTimeNs
        next = (next + 1) % maxSamples
        count = (count + 1).coerceAtMost(maxSamples)
        lastTimestamp = releaseTimeNs
    }

    /** 清空上一播放阶段的所有样本。 */
    @Synchronized
    fun reset() {
        next = 0
        count = 0
        lastTimestamp = null
    }

    /** 按与 releaseTimeNs 相同的单调时钟读取窗口，样本不足时返回 null。 */
    fun snapshot(nowNs: Long): OutputFrameRateStats? {
        val samples =
            synchronized(this) {
                val start = (next - count + maxSamples) % maxSamples
                LongArray(count) { timestamps[(start + it) % maxSamples] }
            }.filter { it >= nowNs - windowNs && it <= nowNs }
        if (samples.size < 4) return null
        val elapsed = samples.last() - samples.first()
        if (elapsed < 1_000_000_000L) return null
        val intervals = LongArray(samples.size - 1) { samples[it + 1] - samples[it] }
        intervals.sortDescending()
        val lowCount = ceil(intervals.size * 0.01).toInt().coerceAtLeast(1)
        var slowTotal = 0.0
        for (index in 0 until lowCount) slowTotal += intervals[index]
        return OutputFrameRateStats(
            averageFps = intervals.size * 1_000_000_000.0 / elapsed,
            lowOnePercentFps = lowCount * 1_000_000_000.0 / slowTotal,
            intervalCount = intervals.size,
        )
    }
}
