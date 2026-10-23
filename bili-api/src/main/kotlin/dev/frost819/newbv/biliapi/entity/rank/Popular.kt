package dev.frost819.newbv.biliapi.entity.rank

import dev.frost819.newbv.biliapi.entity.ugc.UgcItem

/** 当前热门来源的真实视频页及其后续游标，有限集合通过 [noMore] 明确结束。 */
data class PopularVideoData(
    val list: List<UgcItem>,
    val nextPage: PopularVideoPage,
    val noMore: Boolean,
)

/** Web 页码与 App 不透明分页游标；[nextAppIndex] 保留协议 int64 的完整范围。 */
data class PopularVideoPage(
    val nextWebPageSize: Int = 20,
    val nextWebPageNumber: Int = 1,
    val nextAppIndex: Long = 0L,
    val nextAppParam: String = "",
    val nextAppVersion: String = "",
)
