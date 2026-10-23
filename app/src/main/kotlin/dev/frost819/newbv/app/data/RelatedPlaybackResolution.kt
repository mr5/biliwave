package dev.frost819.newbv.app.data

import dev.frost819.newbv.app.entity.player.VideoListItem

/** 推荐解析后的完整播放身份与真实目录；解析过程不写共享状态，提交必须由播放器校验原会话。 */
internal data class RelatedPlaybackResolution(
    val target: VideoListItem,
    val queue: List<VideoListItem>,
    val pgcSubType: Int? = null,
)
