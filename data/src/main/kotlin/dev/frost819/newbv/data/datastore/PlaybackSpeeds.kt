package dev.frost819.newbv.data.datastore

/** 倍速偏好的合法范围、常用档位规范化与显示格式，兼容原有自定义快捷键。 */
object PlaybackSpeeds {
    /** 首次使用的六个常用档位，按实际速度排序，枚举持久化 code 保持不变。 */
    val defaults: List<Float> = PlaySpeed.entries.map { it.speed }.sorted()

    /** 与原自定义倍速快捷键相同的安全范围；NaN 和无穷值不可传给播放器。 */
    fun isValid(speed: Float): Boolean = speed.isFinite() && speed in 0.25f..4f

    /** 去除非法值和重复档位，并始终保留正常播放的 1 倍速。 */
    fun normalizeCommon(speeds: Iterable<Float>): List<Float> = (speeds.filter(::isValid) + 1f).distinct().sorted()

    /** 损坏的记忆值回退至 1 倍速，不把异常值传递给播放引擎。 */
    fun validLastSpeed(speed: Float): Float = speed.takeIf(::isValid) ?: 1f

    /** 使用不受系统小数分隔符影响的倍速标签。 */
    fun label(speed: Float): String = "${speed}x"
}
