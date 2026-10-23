package dev.frost819.newbv.app.ui.component

/** 同一标签的两次独立确认才触发刷新；不同标签、超时或离焦会重新开始计数。 */
internal class TabDoubleActivation<T>(
    private val timeoutMillis: Long,
) {
    private var previous: T? = null
    private var previousTime: Long? = null

    fun activate(
        item: T,
        nowMillis: Long,
    ): Boolean {
        val elapsed = previousTime?.let { nowMillis - it }
        if (previous == item && elapsed != null && elapsed in 0..timeoutMillis) {
            reset()
            return true
        }
        previous = item
        previousTime = nowMillis
        return false
    }

    fun reset() {
        previous = null
        previousTime = null
    }
}
