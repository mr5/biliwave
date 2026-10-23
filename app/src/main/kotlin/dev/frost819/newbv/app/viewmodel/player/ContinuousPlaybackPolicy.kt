package dev.frost819.newbv.app.viewmodel.player

import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.app.ui.state.player.PlaybackSource
import dev.frost819.newbv.app.ui.state.player.PlayerUiState

/** 自动切换的真实来源；手动上一集 / 下一集不受这些开关限制。 */
internal enum class ContinuousPlaybackKind {
    Episode,
    Collection,
    Recommendation,
}

/** 一个完整播放目标及其来源，不丢失 PGC / 课程 ID 或合集内分 P。 */
internal data class ContinuousPlaybackTarget(
    val video: VideoListItem,
    val kind: ContinuousPlaybackKind,
)

/** 自动连播开关的不可变快照；原 Pause / Exit 和单视频循环在调用方优先处理。 */
internal data class ContinuousPlaybackOptions(
    val episodes: Boolean,
    val collections: Boolean,
    val recommendations: Boolean,
) {
    fun allows(kind: ContinuousPlaybackKind): Boolean =
        when (kind) {
            ContinuousPlaybackKind.Episode -> episodes
            ContinuousPlaybackKind.Collection -> collections
            ContinuousPlaybackKind.Recommendation -> recommendations
        }
}

/** 当前资源完整身份；同 aid 分 P、PGC EP 与课程 EP 不互相视为同一播放会话。 */
internal data class PlaybackResourceIdentity(
    val aid: Long,
    val cid: Long,
    val epid: Int?,
    val seasonId: Int,
    val courseSeasonId: Long,
    val courseEpisodeId: Long,
    val source: PlaybackSource,
)

/** 获取包含真实来源与 EP 命名空间的会话身份，供异步连播提交前核对。 */
internal fun PlayerUiState.resourceIdentity(): PlaybackResourceIdentity =
    PlaybackResourceIdentity(
        aid,
        cid,
        epid,
        seasonId,
        courseSeasonId,
        courseEpisodeId,
        when {
            isCourse -> PlaybackSource.Course
            isPgc -> PlaybackSource.Pgc
            else -> PlaybackSource.Ugc
        },
    )

/**
 * 以 CID / EP 定位真实当前位置，再取紧邻后继；不跳过被关闭的分集去抢播后面的合集项。
 *
 * UGC 嵌套分 P 先展开，PGC / 课程仍携带各自原始身份；同 aid 平铺多 P 优先精确 CID。
 */
internal fun findNeighborPlayback(
    state: PlayerUiState,
    items: List<VideoListItem>,
    direction: Int,
    allowParentFallback: Boolean = true,
): ContinuousPlaybackTarget? {
    require(direction == -1 || direction == 1)
    val flattened =
        items
            .filter { it.matchesSource(state) }
            .flatMap { it.expandPages(state) }
            .distinctBy { listOf(it.aid, it.cid, it.epid, it.courseSeasonId, it.courseEpisodeId) }
    val index = findCurrentQueueIndex(state, flattened, allowParentFallback)
    if (index < 0) return null
    val current = flattened[index]
    val next = flattened.getOrNull(index + direction) ?: return null
    if (state.isPgc && current.seasonId != next.seasonId) return null
    val kind =
        if (!state.isCourse && !state.isPgc && next.aid != state.aid) {
            ContinuousPlaybackKind.Collection
        } else {
            ContinuousPlaybackKind.Episode
        }
    return ContinuousPlaybackTarget(next, kind)
}

private fun VideoListItem.matchesSource(state: PlayerUiState): Boolean =
    when {
        state.isCourse -> courseSeasonId == state.courseSeasonId && courseEpisodeId > 0L
        state.isPgc -> courseSeasonId == 0L && (epid ?: 0) > 0
        else -> courseSeasonId == 0L && (epid ?: 0) == 0
    }

private fun VideoListItem.expandPages(state: PlayerUiState): List<VideoListItem> {
    val pages = ugcPages.orEmpty().filter { it.cid > 0L }
    if (state.isCourse || state.isPgc || pages.isEmpty()) return listOf(this)
    return pages.map { page -> copy(cid = page.cid, title = page.title, ugcPages = null) }
}

private fun findCurrentQueueIndex(
    state: PlayerUiState,
    items: List<VideoListItem>,
    allowParentFallback: Boolean,
): Int {
    val exact =
        items.indexOfFirst { item ->
            when {
                state.isCourse -> item.courseEpisodeId == state.courseEpisodeId
                state.isPgc -> item.epid == state.epid
                else -> item.aid == state.aid && item.cid == state.cid
            }
        }
    if (exact >= 0) return exact
    if (!allowParentFallback || state.isCourse || state.isPgc) return -1
    // 仅手动导航保留“元数据尚未加载的唯一父项”回退；自动导航不猜当前分 P。
    val matches = items.withIndex().filter { it.value.aid == state.aid }
    return matches.singleOrNull()?.index ?: -1
}
