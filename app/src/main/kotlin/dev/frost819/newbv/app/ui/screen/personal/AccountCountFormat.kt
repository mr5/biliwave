package dev.frost819.newbv.app.ui.screen.personal

import java.text.NumberFormat
import java.util.Locale

/** 真实账户统计使用千位分隔整数；未提供数据时显示省略号，不以零代替失败。 */
internal fun formatAccountCount(value: Number?): String {
    if (value == null || !value.toDouble().isFinite() || value.toDouble() < 0) return "…"
    return NumberFormat.getIntegerInstance(Locale.US).format(value.toLong())
}
