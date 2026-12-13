package dev.frost819.newbv.biliapi.entity.user

data class ToViewData(
    val data: List<ToViewItem>,
) {
    companion object {
        fun fromToViewResponse(data: dev.frost819.newbv.biliapi.http.entity.toview.ToViewData) =
            ToViewData(data.list.map { ToViewItem.fromToViewItem(it) })
    }
}

data class ToViewItem(
    val oid: Long,
    val bvid: String,
    val cid: Long,
    val kid: Int,
    val epid: Int?,
    val seasonId: Int?,
    val title: String,
    val cover: String,
    val author: String,
    val mid: Long?,
    val duration: Int,
    val progress: Int,
    val type: ToViewItemType,
    /** 响应已提供的 UP 主头像；缺失时保持 null。 */
    val authorAvatar: String? = null,
) {
    companion object {
        fun fromToViewItem(item: dev.frost819.newbv.biliapi.http.entity.toview.ToViewItem) =
            ToViewItem(
                oid = item.aid,
                bvid = item.bvid,
                cid = item.cid,
                kid = 0,
                epid = 0,
                seasonId = null,
                title = item.title,
                cover = item.pic,
                author = item.owner.name,
                authorAvatar = item.owner.face?.takeIf { it.isNotBlank() },
                mid = item.owner.mid,
                duration = item.duration,
                progress = item.progress,
                type = ToViewItemType.Archive,
            )
    }
}

enum class ToViewItemType {
    Unknown,
    Archive,
    Pgc,
}
