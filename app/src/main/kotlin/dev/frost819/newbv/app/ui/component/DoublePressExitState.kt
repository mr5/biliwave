package dev.frost819.newbv.app.ui.component

/** 仅使用单调时间的双返回状态，可在页面变化和回顶时显式失效。 */
internal class DoublePressExitState(
    private val intervalMs: Long,
) {
    private var firstPress: Long? = null
    private var context: Any? = Unit

    /** 在实际按键时检查最新页面身份，避免等待下一帧重组期间使用旧计时。 */
    fun updateContext(value: Any?) {
        if (context != value) reset()
        context = value
    }

    /** 返回是否应退出；窗口过期后的按键重新成为第一次返回。 */
    fun press(now: Long): Boolean {
        val previous = firstPress
        if (previous != null && now - previous in 0 until intervalMs) {
            reset()
            return true
        }
        firstPress = now
        return false
    }

    /** 清除旧页面或较低优先级流程留下的退出准备。 */
    fun reset() {
        firstPress = null
    }
}
