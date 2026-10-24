package dev.frost819.newbv.player

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 使用真实纳秒间隔验证输出帧率，不依赖 Media3、设备或 UI 刷新率。 */
class OutputFrameRateTrackerTest {
    private fun frames(
        tracker: OutputFrameRateTracker,
        fps: Int,
        intervals: Int,
        startNs: Long = 0L,
    ): Long {
        for (index in 0..intervals) tracker.onFrame(startNs + index * 1_000_000_000L / fps)
        return startNs + intervals * 1_000_000_000L / fps
    }

    @Test
    fun `steady 60fps reports 60 average and 60 low`() {
        val tracker = OutputFrameRateTracker()
        val now = frames(tracker, 60, 300)
        val stats = requireNotNull(tracker.snapshot(now))
        assertThat(stats.averageFps).isWithin(0.001).of(60.0)
        assertThat(stats.lowOnePercentFps).isWithin(0.001).of(60.0)
        assertThat(stats.intervalCount).isEqualTo(300)
    }

    @Test
    fun `steady 30fps reports video output rate instead of display refresh rate`() {
        val tracker = OutputFrameRateTracker()
        val now = frames(tracker, 30, 150)
        val stats = requireNotNull(tracker.snapshot(now))
        assertThat(stats.averageFps).isWithin(0.001).of(30.0)
        assertThat(stats.lowOnePercentFps).isWithin(0.001).of(30.0)
    }

    @Test
    fun `five fps remains measurable within the ten second window`() {
        val tracker = OutputFrameRateTracker()
        val now = frames(tracker, 5, 50)
        val stats = requireNotNull(tracker.snapshot(now))
        assertThat(stats.averageFps).isWithin(0.001).of(5.0)
        assertThat(stats.lowOnePercentFps).isWithin(0.001).of(5.0)
    }

    @Test
    fun `one percent low averages the slowest frame intervals before taking reciprocal`() {
        val tracker = OutputFrameRateTracker()
        var now = 0L
        tracker.onFrame(now)
        repeat(200) { index ->
            now +=
                when (index) {
                    50 -> 100_000_000L
                    150 -> 50_000_000L
                    else -> 16_666_667L
                }
            tracker.onFrame(now)
        }
        val stats = requireNotNull(tracker.snapshot(now))
        assertThat(stats.averageFps).isWithin(0.001).of(200 * 1_000_000_000.0 / now)
        assertThat(stats.lowOnePercentFps).isWithin(0.001).of(1_000_000_000.0 / 75_000_000)
        assertThat(stats.lowOnePercentFps).isLessThan(stats.averageFps)
    }

    @Test
    fun `buffering without an explicit reset remains visible as a slow output interval`() {
        val tracker = OutputFrameRateTracker()
        val beforeBuffering = frames(tracker, 60, 120)
        val afterBuffering = frames(tracker, 60, 120, beforeBuffering + 1_000_000_000L)
        val stats = requireNotNull(tracker.snapshot(afterBuffering))
        assertThat(stats.averageFps).isLessThan(50.0)
        assertThat(stats.lowOnePercentFps).isLessThan(5.0)
    }

    @Test
    fun `old 30fps samples leave the ten second window after output reaches 60fps`() {
        val tracker = OutputFrameRateTracker()
        val first = frames(tracker, 30, 150)
        val now = frames(tracker, 60, 660, first)
        val stats = requireNotNull(tracker.snapshot(now))
        assertThat(stats.intervalCount).isEqualTo(600)
        assertThat(stats.averageFps).isWithin(0.001).of(60.0)
        assertThat(stats.lowOnePercentFps).isWithin(0.001).of(60.0)
    }

    @Test
    fun `window expires even when no further output callbacks arrive`() {
        val tracker = OutputFrameRateTracker()
        val now = frames(tracker, 60, 120)
        assertThat(tracker.snapshot(now)).isNotNull()
        assertThat(tracker.snapshot(now + 11_000_000_000L)).isNull()
    }

    @Test
    fun `reset removes pause seek stream and decoder downtime from subsequent statistics`() {
        val tracker = OutputFrameRateTracker()
        frames(tracker, 60, 120)
        tracker.reset()
        assertThat(tracker.snapshot(60_000_000_000L)).isNull()
        tracker.onFrame(60_000_000_000L)
        assertThat(tracker.snapshot(60_000_000_000L)).isNull()
        val now = frames(tracker, 30, 90, 60_000_000_000L)
        val stats = requireNotNull(tracker.snapshot(now))
        assertThat(stats.averageFps).isWithin(0.001).of(30.0)
        assertThat(stats.lowOnePercentFps).isWithin(0.001).of(30.0)
        assertThat(stats.intervalCount).isEqualTo(90)
    }

    @Test
    fun `backward timestamp starts a new warmup window`() {
        val tracker = OutputFrameRateTracker()
        frames(tracker, 60, 120)
        tracker.onFrame(1_000_000_000L)
        assertThat(tracker.snapshot(1_000_000_000L)).isNull()
        val now = frames(tracker, 30, 60, 1_000_000_000L)
        assertThat(requireNotNull(tracker.snapshot(now)).averageFps).isWithin(0.001).of(30.0)
    }

    @Test
    fun `duplicate release timestamps do not inflate output frame count`() {
        val tracker = OutputFrameRateTracker()
        for (index in 0..120) {
            val now = index * 1_000_000_000L / 60
            tracker.onFrame(now)
            tracker.onFrame(now)
        }
        val stats = requireNotNull(tracker.snapshot(2_000_000_000L))
        assertThat(stats.intervalCount).isEqualTo(120)
        assertThat(stats.averageFps).isWithin(0.001).of(60.0)
    }

    @Test
    fun `warmup requires both enough intervals and a full second`() {
        val tracker = OutputFrameRateTracker()
        assertThat(tracker.snapshot(0L)).isNull()
        val slowNow = frames(tracker, 1, 2)
        assertThat(tracker.snapshot(slowNow)).isNull()
        tracker.reset()
        val fastNow = frames(tracker, 120, 60)
        assertThat(tracker.snapshot(fastNow)).isNull()
    }

    @Test
    fun `fixed capacity bounds memory even when output exceeds expected rate`() {
        val tracker = OutputFrameRateTracker(maxSamples = 64)
        val now = frames(tracker, 30, 300)
        val stats = requireNotNull(tracker.snapshot(now))
        assertThat(stats.intervalCount).isEqualTo(63)
        assertThat(stats.averageFps).isWithin(0.001).of(30.0)
    }

    @Test
    fun `frames scheduled in the future are not counted as already output`() {
        val tracker = OutputFrameRateTracker()
        val now = frames(tracker, 60, 120)
        tracker.onFrame(now + 1_000_000_000L)
        val stats = requireNotNull(tracker.snapshot(now))
        assertThat(stats.intervalCount).isEqualTo(120)
        assertThat(stats.averageFps).isWithin(0.001).of(60.0)
    }
}
