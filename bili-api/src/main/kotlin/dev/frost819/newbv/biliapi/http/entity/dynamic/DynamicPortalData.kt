package dev.frost819.newbv.biliapi.http.entity.dynamic

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

/** Web 动态 portal 返回的关注作者列表，其他个人信息无需解析。 */
@Serializable
data class DynamicPortalData(
    /** 最近更新的关注作者。 */
    @SerialName("up_list")
    val upList: List<DynamicPortalAuthor> = emptyList(),
)

/**
 * Web portal 作者信息，保留服务端原始更新标记。
 *
 * 协议示例：https://github.com/hbhyw/bilibili-API-collect-backup/blob/master/docs/dynamic/get_dynamic_detail.md
 * up_list 使用 uname，兼容 name 别名；has_update 为 JSON Boolean。
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class DynamicPortalAuthor(
    /** 作者 UID。 */
    val mid: Long,
    /** 作者昵称。 */
    @SerialName("uname")
    @JsonNames("name")
    val name: String,
    /** 作者头像 URL。 */
    val face: String,
    /** 是否有未读更新。 */
    @SerialName("has_update")
    val hasUpdate: Boolean = false,
)
