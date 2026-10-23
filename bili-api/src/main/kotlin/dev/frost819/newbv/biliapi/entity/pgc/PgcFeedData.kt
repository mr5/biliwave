package dev.frost819.newbv.biliapi.entity.pgc

data class PgcFeedData(
    var hasNext: Boolean,
    var cursor: Int,
    var items: List<PgcItem> = emptyList(),
    var ranks: List<FeedRank> = emptyList(),
) {
    companion object {
        fun fromPgcFeedData(data: dev.frost819.newbv.biliapi.http.entity.pgc.PgcFeedData): PgcFeedData =
            PgcFeedData(
                hasNext = data.hasNext,
                cursor = data.coursor,
                items = data.items.map { PgcItem.fromFeedSubItem(it) },
                ranks = emptyList(),
            )

        fun fromPgcFeedData(data: dev.frost819.newbv.biliapi.http.entity.pgc.PgcFeedV3Data): PgcFeedData {
            val subItems = data.items.flatMap { it.subItems }
            val itemsList = subItems.filter { it.cardStyle == "v_card" }
            val ranksList = subItems.filter { it.cardStyle == "rank" }
            return PgcFeedData(
                hasNext = data.hasNext,
                cursor = data.coursor,
                items = itemsList.map { PgcItem.fromFeedSubItem(it) },
                ranks = ranksList.map { FeedRank.fromFeedSubItem(it) },
            )
        }
    }

    /**
     * Feed 实际返回的榜单分组。
     *
     * @property rankId 服务端榜单标识，用于跨页合并与更新；旧调用缺省为 0。
     */
    data class FeedRank(
        var cover: String,
        var title: String,
        var subTitle: String,
        var items: List<PgcItem>,
        var rankId: Int = 0,
    ) {
        companion object {
            fun fromFeedSubItem(
                feedSubItem: dev.frost819.newbv.biliapi.http.entity.pgc.PgcFeedV3Data.FeedItem.FeedSubItem,
            ): FeedRank =
                FeedRank(
                    rankId = feedSubItem.rankId,
                    cover = feedSubItem.cover,
                    title = feedSubItem.title,
                    subTitle = feedSubItem.subTitle,
                    items =
                        feedSubItem.subItems?.map { PgcItem.fromFeedSubItem(it) }
                            ?: emptyList(),
                )
        }
    }
}
