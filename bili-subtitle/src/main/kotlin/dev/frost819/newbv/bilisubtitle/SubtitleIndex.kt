package dev.frost819.newbv.bilisubtitle

import dev.frost819.newbv.bilisubtitle.entity.SubtitleItem

/** 按开始时间稳定排序。前缀最大结束时间允许二分定位仍未结束的最早字幕，包括重叠区间。 */
class SubtitleIndex(
    items: List<SubtitleItem>,
) {
    private val cues = items.sortedBy { it.from.totalMills }
    private val ends = LongArray(cues.size)

    init {
        var end = Long.MIN_VALUE
        cues.forEachIndexed { index, cue ->
            end = maxOf(end, cue.to.totalMills)
            ends[index] = end
        }
    }

    fun find(time: Long): SubtitleItem? {
        var low = 0
        var high = cues.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (ends[mid] <= time) low = mid + 1 else high = mid
        }
        return cues.getOrNull(low)?.takeIf { it.isShowing(time) }
    }
}
