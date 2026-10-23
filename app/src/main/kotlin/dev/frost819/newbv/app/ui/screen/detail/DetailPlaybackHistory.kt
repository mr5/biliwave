package dev.frost819.newbv.app.ui.screen.detail

import dev.frost819.newbv.app.util.formatHourMinSec
import dev.frost819.newbv.biliapi.entity.video.VideoPage

/**
 * 单 P 视频封面下的真实观看历史；多 P 历史继续由分集列表显示。
 *
 * 仅接受 CID 匹配的历史，0 表示无进度，负值沿用历史模型的「已看完」语义。
 */
internal fun singlePartHistoryLabel(
    pages: List<VideoPage>,
    lastPlayedCid: Long,
    lastPlayedTime: Int,
): String? {
    val page = pages.singleOrNull() ?: return null
    if (page.cid == 0L || page.cid != lastPlayedCid || lastPlayedTime == 0) return null
    return if (lastPlayedTime < 0) {
        "已看完"
    } else {
        "上次看到 ${(lastPlayedTime * 1_000L).formatHourMinSec()}"
    }
}
