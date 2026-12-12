package dev.frost819.newbv.player

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 验证低内存缓冲策略的系统版本和堆大小边界。 */
class PlaybackMemoryBudgetTest {
    private val mib = 1024 * 1024

    @Test
    fun `small heaps reserve space for navigation images and playback resources`() {
        for (sdk in 21..23) {
            assertThat(PlaybackMemoryBudget.forDevice(sdk, 32L * mib)?.bufferBytes).isEqualTo(4 * mib)
            assertThat(PlaybackMemoryBudget.forDevice(sdk, 48L * mib)?.bufferBytes).isEqualTo(6 * mib)
            assertThat(PlaybackMemoryBudget.forDevice(sdk, 48L * mib)?.bitmapCacheBytes).isEqualTo(3 * mib)
            assertThat(PlaybackMemoryBudget.forDevice(sdk, 64L * mib)?.bufferBytes).isEqualTo(8 * mib)
            assertThat(PlaybackMemoryBudget.forDevice(sdk, 128L * mib)?.bufferBytes).isEqualTo(16 * mib)
        }
    }

    @Test
    fun `large heap grant does not increase prefetch or bitmap budgets`() {
        val cases =
            listOf(
                Triple(32, 4, 2),
                Triple(48, 6, 3),
                Triple(64, 8, 3),
                Triple(65, 12, 6),
                Triple(96, 12, 6),
                Triple(128, 16, 6),
                Triple(129, 24, 12),
                Triple(192, 24, 12),
                Triple(256, 32, 12),
            )
        for (sdk in 21..22) {
            for ((normal, buffer, cache) in cases) {
                for (max in listOf(normal, 512)) {
                    val actual = PlaybackMemoryBudget.forDevice(sdk, max.toLong() * mib, normal.toLong() * mib)
                    val budget = checkNotNull(actual)
                    assertThat(budget.bufferBytes).isEqualTo(buffer * mib)
                    assertThat(budget.bitmapCacheBytes).isEqualTo(cache * mib)
                }
            }
            assertThat(PlaybackMemoryBudget.forDevice(sdk, 48L * mib, 192L * mib)?.bufferBytes).isEqualTo(6 * mib)
        }
    }

    @Test
    fun `newer platforms and larger heaps keep the Media3 defaults`() {
        for (sdk in listOf(24, 28, 36)) {
            assertThat(PlaybackMemoryBudget.forDevice(sdk, 48L * mib)).isNull()
        }
        assertThat(PlaybackMemoryBudget.forDevice(22, 256L * mib + 1)).isNull()
        assertThat(PlaybackMemoryBudget.forDevice(23, 128L * mib + 1, 48L * mib)).isNull()
        assertThat(PlaybackMemoryBudget.forDevice(23, 128L * mib, 48L * mib)?.bitmapCacheBytes).isEqualTo(8 * mib)
        assertThat(PlaybackMemoryBudget.forDevice(23, 512L * mib)).isNull()
    }
}
