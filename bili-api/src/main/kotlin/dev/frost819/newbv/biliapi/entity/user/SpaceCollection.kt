package dev.frost819.newbv.biliapi.entity.user

/** 服务端投稿分区，ID 来自作者空间 tlist，并非新分区枚举的序号。 */
data class SpaceCategory(
    val tid: Int,
    val name: String,
    val count: Int,
)

/** 作者公开关系统计；请求失败由调用者处理，不回退成零。 */
data class UserSpaceStats(
    val mid: Long,
    val following: Int,
    val follower: Int,
)

/** 空间合集和旧系列分别使用不同的 ID 命名空间及成员接口。 */
enum class SpaceCollectionKind { Season, Series }

/** 作者空间返回的真实合集 / 系列目录项，不与番剧季或收藏夹 ID 混用。 */
data class SpaceCollection(
    val mid: Long,
    val id: Long,
    val kind: SpaceCollectionKind,
    val title: String,
    val cover: String,
    val count: Int,
) {
    /** 同一作者内跨合集 / 系列命名空间稳定且唯一的 UI 标识。 */
    val key: String get() = "${kind.name}:$id"
}

/** 合集 / 系列目录的成功分页结果；失败由仓库抛出。 */
data class SpaceCollectionData(
    val items: List<SpaceCollection>,
    val nextPage: Int,
    val hasMore: Boolean,
)
