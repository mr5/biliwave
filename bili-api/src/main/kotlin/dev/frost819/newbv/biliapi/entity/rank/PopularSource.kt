package dev.frost819.newbv.biliapi.entity.rank

/** Cheers 热门页实际区分的两个来源组，不与首页推荐或 PGC 排行混用。 */
enum class PopularSourceGroup { Popular, Ranking }

/**
 * 热门页真实来源；字符串 ID 与旧一级排行榜 rid 均不依赖新分区 tid 或枚举 ordinal。
 *
 * 每周必看取服务端最新一期，入站必刷与 Web 排行是有限集合，不伪造无限分页。
 */
sealed class PopularSource(
    val id: String,
    val label: String,
    val group: PopularSourceGroup,
    val rankRid: Int? = null,
) {
    /** 原有综合热门流，保留 Web / App 接口选择。 */
    data object General : PopularSource("general", "综合热门", PopularSourceGroup.Popular)

    /** 服务端发布的最新一期每周必看。 */
    data object Weekly : PopularSource("weekly", "每周必看", PopularSourceGroup.Popular)

    /** 服务端完整入站必刷集合。 */
    data object Precious : PopularSource("precious", "入站必刷", PopularSourceGroup.Popular)

    /** 旧一级分区排行榜；rid=0 为全站，不能传入 UgcTypeV2 的新 tid。 */
    data class Ranking(
        val rid: Int,
        val rankingLabel: String,
    ) : PopularSource("rank_$rid", rankingLabel, PopularSourceGroup.Ranking, rid) {
        /** Web ranking/v2 的现行分区身份；显式转换，不能将 App 旧 rid 和新 tid 直接混用。 */
        val webRid: Int
            get() = requireNotNull(webRankingIds[rid]) { "Unsupported legacy top-level ranking rid" }
    }

    companion object {
        /** 热门组的三个实测入口。 */
        val hotSources: List<PopularSource> by lazy { listOf(General, Weekly, Precious) }

        /** 当前已核验排行榜菜单；按 Cheers 实测顺序，身份仍使用 App 旧一级 rid。 */
        val rankingSources: List<PopularSource> by lazy {
            listOf(
                Ranking(0, "全部"),
                Ranking(1, "动画"),
                Ranking(4, "游戏"),
                Ranking(119, "鬼畜"),
                Ranking(3, "音乐"),
                Ranking(129, "舞蹈"),
                Ranking(181, "影视"),
                Ranking(5, "娱乐"),
                Ranking(36, "知识"),
                Ranking(188, "科技数码"),
                Ranking(211, "美食"),
                Ranking(223, "汽车"),
                Ranking(155, "时尚美妆"),
                Ranking(234, "体育运动"),
                Ranking(217, "动物"),
            )
        }

        // 独立的两套协议映射：Web现行表已核公开消费端，App RankRegion保持仓库proto旧rid。
        private val webRankingIds =
            mapOf(
                0 to 0,
                1 to 1005,
                4 to 1008,
                119 to 1007,
                3 to 1003,
                129 to 1004,
                181 to 1001,
                5 to 1002,
                36 to 1010,
                188 to 1012,
                211 to 1020,
                223 to 1013,
                155 to 1014,
                234 to 1018,
                217 to 1024,
            )

        /** 两组显示次序，名称来自真机而非服务端推荐流本地过滤。 */
        val all: List<PopularSource> by lazy { hotSources + rankingSources }

        /** 还原保存的稳定身份，未知值安全回到原综合热门。 */
        fun fromId(id: String): PopularSource = all.firstOrNull { it.id == id } ?: General
    }
}
