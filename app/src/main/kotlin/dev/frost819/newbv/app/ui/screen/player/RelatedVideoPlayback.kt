package dev.frost819.newbv.app.ui.screen.player

import androidx.navigation.NavController
import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.component.videocard.isPgc
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard

/**
 * 播放器推荐只在 aid、cid 完整时原地切播，其余交给真实详情或播放器路由解析。
 *
 * BV-only 推荐先进入详情解析真实 aid；未知 cid 不能直接发起取流。
 * PGC 始终保留原 EP 路由，不转成普通分 P。
 */
internal fun NavController.playRelatedVideo(
    video: VideoCardData,
    onPlayVideo: (VideoListItem) -> Unit,
) {
    val cid = video.cid?.takeIf { it > 0L }
    if (video.isPgc || cid == null || video.avid <= 0L) {
        navigateFromVideoCard(video.copy(cid = cid), forceDetail = video.avid <= 0L)
    } else {
        onPlayVideo(
            VideoListItem(
                aid = video.avid,
                cid = cid,
                title = video.title,
                cover = video.cover,
            ),
        )
    }
}
