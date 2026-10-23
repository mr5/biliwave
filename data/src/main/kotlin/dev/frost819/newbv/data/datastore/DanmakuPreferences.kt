package dev.frost819.newbv.data.datastore

/** Shared, finite values accepted by the existing Android danmaku renderer. */
object DanmakuPreferences {
    /** Android font presets; these are not pixel-calibrated tvOS measurements. */
    val fontScales: List<Float> = listOf(4f, 2.5f, 1.75f, 1.25f, 0.75f)

    /** Preserve custom scales while rejecting non-finite persisted values. */
    fun scale(value: Float): Float = finite(value, 1.75f, 0.5f..4f)

    /** Opacity shared by global settings and the playback layer. */
    fun opacity(value: Float): Float = finite(value, 0.7f, 0f..1f)

    /** Existing renderer area, measured from the top of the screen. */
    fun area(value: Float): Float = finite(value, 0.5f, 0.1f..1f)

    /** Existing rolling speed control, independent of media playback speed. */
    fun speed(value: Float): Float = finite(value, 1f, 0.2f..5f)

    /** Canonicalize the legacy All marker without changing selected real types. */
    fun types(value: List<DanmakuType>): List<DanmakuType> {
        val real = DanmakuType.entries.filter { it != DanmakuType.All }
        return if (DanmakuType.All in value || value.containsAll(real)) DanmakuType.entries else value.distinct()
    }

    /** Change one filter without changing the independent master switch. */
    fun withType(
        value: List<DanmakuType>,
        type: DanmakuType,
        enabled: Boolean,
    ): List<DanmakuType> {
        if (type == DanmakuType.All) return if (enabled) DanmakuType.entries else emptyList()
        val selected = types(value).filter { it != DanmakuType.All }.toMutableSet()
        if (enabled) selected.add(type) else selected.remove(type)
        return types(selected.toList())
    }

    private fun finite(
        value: Float,
        fallback: Float,
        range: ClosedFloatingPointRange<Float>,
    ): Float = if (value.isFinite()) value.coerceIn(range) else fallback
}
