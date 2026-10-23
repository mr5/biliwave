package dev.frost819.newbv.app.ui.screen.detail

import java.util.Locale

/** 仅从真实粉丝数生成 UP 副标题；未知保留身份说明，零粉丝不会伪装成未知。 */
internal fun detailAuthorSubtitle(
    followerCount: Long?,
    locale: Locale = Locale.getDefault(),
): String =
    when {
        followerCount == null || followerCount < 0L -> "UP 主"
        followerCount < 10_000L -> "${followerCount}粉丝"
        else -> "${String.format(locale, "%.1f", followerCount / 10_000.0)}万粉丝"
    }
