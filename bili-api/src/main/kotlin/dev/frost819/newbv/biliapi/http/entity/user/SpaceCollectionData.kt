package dev.frost819.newbv.biliapi.http.entity.user

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `/x/polymer/web-space/seasons_series_list` 返回的作者目录。 */
@Serializable
data class WebSpaceCollections(
    @SerialName("items_lists") val itemsLists: Items,
) {
    /** 合集和系列共享分页，保持服务端各自次序。 */
    @Serializable
    data class Items(
        val page: SpaceCollectionPage,
        @SerialName("seasons_list") val seasons: List<Entry> = emptyList(),
        @SerialName("series_list") val series: List<Entry> = emptyList(),
    )

    /** 目录元信息与真实预览投稿，后者仅作为缺封面时的来源。 */
    @Serializable
    data class Entry(
        val meta: SpaceCollectionMeta,
        val archives: List<SpaceCollectionArchive> = emptyList(),
    )
}

/** 合集 / 系列真实元信息，两类 ID 不互相替代。 */
@Serializable
data class SpaceCollectionMeta(
    val mid: Long = 0L,
    @SerialName("season_id") val seasonId: Long = 0L,
    @SerialName("series_id") val seriesId: Long = 0L,
    val name: String = "",
    val cover: String = "",
    val total: Int,
)

/** 两种成员接口分别返回 page_num/page_size 或 num/size。 */
@Serializable
data class SpaceCollectionPage(
    @SerialName("page_num") val pageNumber: Int = 0,
    @SerialName("page_size") val pageSize: Int = 0,
    val total: Int,
    val num: Int = 0,
    val size: Int = 0,
)

/** 合集及系列成员接口的真实投稿列表。 */
@Serializable
data class WebSpaceCollectionVideos(
    val archives: List<SpaceCollectionArchive>,
    val page: SpaceCollectionPage,
)

/** 目录预览与成员共用的投稿字段；缺失统计保留未知状态。 */
@Serializable
data class SpaceCollectionArchive(
    val aid: Long,
    val title: String,
    val pic: String,
    val bvid: String = "",
    val duration: Int = 0,
    val pubdate: Long? = null,
    val ctime: Long? = null,
    val stat: Stat? = null,
    @SerialName("playback_position") val playbackPosition: Int = 0,
) {
    /** 服务端可省略的观看 / 弹幕数量。 */
    @Serializable
    data class Stat(
        val view: Long? = null,
        val danmaku: Int? = null,
    )
}
