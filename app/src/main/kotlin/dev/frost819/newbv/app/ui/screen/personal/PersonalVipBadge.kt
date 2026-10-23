package dev.frost819.newbv.app.ui.screen.personal

/** 年度会员使用紧凑的显示文案，保留原账户资料与真实会员权益。 */
internal fun personalVipBadgeLabel(label: String): String =
    when (label) {
        "年度大会员" -> "大会员"
        else -> label
    }
