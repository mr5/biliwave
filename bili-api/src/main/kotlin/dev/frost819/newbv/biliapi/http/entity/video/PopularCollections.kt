package dev.frost819.newbv.biliapi.http.entity.video

import dev.frost819.newbv.biliapi.entity.ugc.UgcItem
import dev.frost819.newbv.biliapi.http.util.smartDate
import kotlinx.serialization.Serializable

/** 每周必看期次列表；number 来自服务端，不能以日历推算或写死。 */
@Serializable
data class PopularWeeklySeries(
    val list: List<Issue>,
) {
    /** 一期的服务端身份和说明。 */
    @Serializable
    data class Issue(
        val number: Int,
        val subject: String = "",
        val name: String = "",
    )
}

/** 每周必看、入站必刷、Web 排行共用的视频集合字段；保留额外服务端字段的兼容性。 */
@Serializable
data class PopularVideoCollection(
    val list: List<Archive>,
) {
    /** 列表视频的必要业务信息，避免把完整 view 响应的必填字段强加给排行榜。 */
    @Serializable
    data class Archive(
        val aid: Long,
        val title: String,
        val pic: String,
        val bvid: String = "",
        val duration: Int = 0,
        val pubdate: Int = 0,
        val owner: Owner = Owner(),
        val stat: Stat = Stat(),
    ) {
        /** 转为原有视频卡模型，未知统计保持缺省，不虚构0观看或作者身份。 */
        fun toUgcItem(): UgcItem {
            require(aid > 0 || bvid.isNotBlank()) { "Popular archive has no video identity" }
            return UgcItem(
                aid = aid,
                bvid = bvid,
                title = title,
                cover = pic,
                author = owner.name,
                authorMid = owner.mid.takeIf { it > 0 },
                authorAvatar = owner.face.takeIf { it.isNotBlank() },
                play =
                    stat.view
                        ?.takeIf { it >= 0 }
                        ?.coerceAtMost(Int.MAX_VALUE.toLong())
                        ?.toInt() ?: -1,
                danmaku = stat.danmaku ?: -1,
                duration = duration,
                pubTime = pubdate.takeIf { it > 0 }?.smartDate,
            )
        }
    }

    /** 创作者字段；缺失身份时不生成无效UP导航目标。 */
    @Serializable
    data class Owner(
        val mid: Long = 0,
        val name: String = "",
        val face: String = "",
    )

    /** 列表可能省略部分计数，不能将缺失值误报为零。 */
    @Serializable
    data class Stat(
        val view: Long? = null,
        val danmaku: Int? = null,
    )
}
