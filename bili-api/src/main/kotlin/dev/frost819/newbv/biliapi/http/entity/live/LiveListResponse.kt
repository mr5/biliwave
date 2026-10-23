package dev.frost819.newbv.biliapi.http.entity.live

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 直播首页模块化列表响应。
 *
 * 端点: `GET /xlive/web-interface/v1/index/getList?platform=web`
 */
@Serializable
data class LiveListResponse(
    val modules: List<LiveModule> = emptyList(),
    @SerialName("area_entrance_v2")
    val areaEntranceV2: LiveAreaEntranceList = LiveAreaEntranceList(),
)

/** Ordered recommendation entrances supplied by the live homepage, separate from the complete area catalog. */
@Serializable
data class LiveAreaEntranceList(
    val list: List<LiveAreaEntrance> = emptyList(),
)

/** A recommended live area with its actual room-list routing identifiers. */
@Serializable
data class LiveAreaEntrance(
    val id: Int = 0,
    val title: String = "",
    @SerialName("area_v2_id")
    val areaId: Int = 0,
    @SerialName("area_v2_parent_id")
    val parentAreaId: Int = 0,
)

@Serializable
data class LiveModule(
    val id: Int,
    val title: String,
    val type: Int,
    val list: List<LiveRoomItem> = emptyList(),
    @SerialName("module_type")
    val moduleType: String = "",
    @SerialName("more_type")
    val moreType: Int = 0,
    @SerialName("more_text")
    val moreText: String = "",
    @SerialName("more_url")
    val moreUrl: String = "",
    @SerialName("more_data")
    val moreData: String = "",
    @SerialName("show_side")
    val showSide: Int = 0,
    @SerialName("slider_data")
    val sliderData: List<SliderItem> = emptyList(),
)

@Serializable
data class SliderItem(
    val id: Int = 0,
    val title: String = "",
    val image: String = "",
    val link: String = "",
    @SerialName("show_id")
    val showId: String = "",
)
