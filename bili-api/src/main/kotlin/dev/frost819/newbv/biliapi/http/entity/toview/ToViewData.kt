package dev.frost819.newbv.biliapi.http.entity.toview

import kotlinx.serialization.Serializable

@Serializable
data class ToViewData(
    val list: List<ToViewItem>,
)

@Serializable
data class ToViewItem(
    var aid: Long,
    var bvid: String,
    var cid: Long,
    var owner: Owner,
    val title: String,
    val pic: String,
    val videos: Int,
    val progress: Int,
    val duration: Int,
) {
    @Serializable
    data class Owner(
        val name: String,
        val mid: Long,
        /** 同一次稍后再看响应中的 UP 主头像，兼容未提供此字段的服务端响应。 */
        val face: String? = null,
    )
}
