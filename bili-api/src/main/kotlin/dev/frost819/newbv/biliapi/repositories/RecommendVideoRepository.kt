package dev.frost819.newbv.biliapi.repositories

import bilibili.app.show.v1.PopularGrpcKt
import bilibili.app.show.v1.RankGrpcKt
import bilibili.app.show.v1.popularResultReq
import bilibili.app.show.v1.rankAllResultReq
import bilibili.app.show.v1.rankRegionResultReq
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.home.RecommendData
import dev.frost819.newbv.biliapi.entity.home.RecommendPage
import dev.frost819.newbv.biliapi.entity.rank.PopularSource
import dev.frost819.newbv.biliapi.entity.rank.PopularVideoData
import dev.frost819.newbv.biliapi.entity.rank.PopularVideoPage
import dev.frost819.newbv.biliapi.entity.ugc.UgcItem
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.biliapi.http.util.smartDate

class RecommendVideoRepository(
    private val authRepository: AuthRepository,
    private val channelRepository: ChannelRepository,
) {
    private val popularStub
        get() =
            runCatching {
                PopularGrpcKt.PopularCoroutineStub(channelRepository.requireDefaultChannel())
            }.getOrNull()

    /**
     * 加载实际热门来源，失败保留异常由页面真实反馈。
     *
     * 综合热门和排行榜沿 Web/App 选择；每周必看及入站必刷使用其独立 Web 服务，
     * 不是将其它来源的列表本地过滤，也不静默回退到综合热门。
     */
    suspend fun getPopularVideos(
        page: PopularVideoPage,
        preferApiType: ApiType,
        source: PopularSource = PopularSource.General,
    ): PopularVideoData =
        when (source) {
            PopularSource.General -> getGeneralPopularVideos(page, preferApiType)
            PopularSource.Weekly -> getWeeklyVideos()
            PopularSource.Precious ->
                finiteCollection(
                    BiliHttpApi
                        .getPopularPreciousVideos()
                        .getResponseData()
                        .list
                        .map { it.toUgcItem() },
                )
            is PopularSource.Ranking -> getRankingVideos(source, page, preferApiType)
        }

    private suspend fun getGeneralPopularVideos(
        page: PopularVideoPage,
        preferApiType: ApiType,
    ): PopularVideoData =
        when (preferApiType) {
            ApiType.Web -> {
                val response =
                    BiliHttpApi
                        .getPopularVideoData(
                            pageSize = page.nextWebPageSize,
                            pageNumber = page.nextWebPageNumber,
                        ).getResponseData()
                val list = response.list.map { UgcItem.fromVideoInfo(it) }
                val nextPage =
                    PopularVideoPage(
                        nextWebPageSize = page.nextWebPageSize,
                        nextWebPageNumber = page.nextWebPageNumber + 1,
                    )
                PopularVideoData(
                    list = list,
                    nextPage = nextPage,
                    noMore = response.noMore,
                )
            }

            ApiType.App -> {
                // 不主动回退 Web：App 通道未就绪时抛明确异常，
                // 由上层展示错误并允许重试，避免静默返回空列表造成"加载不完整"假象
                val stub =
                    popularStub
                        ?: throw IllegalStateException("App gRPC channel is not initialized")
                val reply =
                    stub.index(
                        popularResultReq {
                            idx = page.nextAppIndex
                            lastParam = page.nextAppParam
                            ver = page.nextAppVersion
                        },
                    )
                val list =
                    reply
                        .itemsList
                        ?.filter {
                            it.itemCase == bilibili.app.card.v1.Card.ItemCase.SMALL_COVER_V5 &&
                                it.smallCoverV5.base.goto
                                    .let { target -> target.isBlank() || target == "av" } &&
                                (
                                    it.smallCoverV5.base.param
                                        .toLongOrNull() ?: 0
                                ) > 0
                        }?.map { UgcItem.fromSmallCoverV5(it.smallCoverV5) }
                        ?: emptyList()
                // 游标属于原始响应，包括未显示的非视频卡，不能因过滤后为空而误报结束。
                val lastBase =
                    reply.itemsList.mapNotNull(::popularCardBase).lastOrNull {
                        it.idx > page.nextAppIndex
                    }
                val nextIndex = lastBase?.idx
                val nextPage =
                    PopularVideoPage(
                        nextAppIndex = nextIndex ?: -1L,
                        nextAppParam = lastBase?.param.orEmpty(),
                        nextAppVersion = reply.ver,
                    )
                PopularVideoData(
                    list = list,
                    nextPage = nextPage,
                    noMore = nextPage.nextAppIndex == -1L,
                )
            }
        }

    /** 每周必看独立Web服务提供期次；即使综合热门使用App，也不以App热门伪装周榜。 */
    private suspend fun getWeeklyVideos(): PopularVideoData {
        val series = BiliHttpApi.getPopularWeeklySeries().getResponseData()
        val latest = series.list.filter { it.number > 0 }.maxByOrNull { it.number }
        if (latest == null) {
            check(series.list.isEmpty()) { "Weekly issue response contains no valid issue number" }
            return finiteCollection(emptyList())
        }
        return finiteCollection(
            BiliHttpApi
                .getPopularWeeklyVideos(latest.number)
                .getResponseData()
                .list
                .map { it.toUgcItem() },
        )
    }

    private fun finiteCollection(items: List<UgcItem>): PopularVideoData =
        PopularVideoData(items, PopularVideoPage(), noMore = true)

    /** 真正调用全站 / 旧一级rid排行榜；App通道不可用时不暗中改用其它来源。 */
    private suspend fun getRankingVideos(
        source: PopularSource.Ranking,
        page: PopularVideoPage,
        preferApiType: ApiType,
    ): PopularVideoData {
        val rid = source.rid
        val webRid = source.webRid
        if (preferApiType == ApiType.Web) {
            return finiteCollection(
                BiliHttpApi
                    .getPopularRanking(webRid)
                    .getResponseData()
                    .list
                    .map { it.toUgcItem() },
            )
        }
        val stub = RankGrpcKt.RankCoroutineStub(channelRepository.requireDefaultChannel())
        val pageSize = 100
        val reply =
            if (rid == 0) {
                stub.rankAll(
                    rankAllResultReq {
                        order = "all"
                        pn = page.nextWebPageNumber
                        ps = pageSize
                    },
                )
            } else {
                stub.rankRegion(
                    rankRegionResultReq {
                        this.rid = rid
                        pn = page.nextWebPageNumber
                        ps = pageSize
                    },
                )
            }
        val items =
            reply.itemsList.filter { it.goto == "av" && (it.param.toLongOrNull() ?: 0) > 0 }.map { item ->
                UgcItem(
                    aid = requireNotNull(item.param.toLongOrNull()),
                    title = item.title,
                    cover = item.cover,
                    author = item.name,
                    authorMid = item.mid.takeIf { it > 0 },
                    authorAvatar = item.face.takeIf { it.isNotBlank() },
                    play = item.play,
                    danmaku = item.danmaku,
                    duration = item.duration.coerceIn(0, Int.MAX_VALUE.toLong()).toInt(),
                    pubTime =
                        item.pubDate
                            .takeIf { it > 0 }
                            ?.coerceAtMost(Int.MAX_VALUE.toLong())
                            ?.toInt()
                            ?.smartDate,
                )
            }
        return PopularVideoData(
            items,
            page.copy(nextWebPageNumber = page.nextWebPageNumber + 1),
            noMore = reply.itemsCount < pageSize,
        )
    }

    private fun popularCardBase(card: bilibili.app.card.v1.Card): bilibili.app.card.v1.Base? =
        when (card.itemCase) {
            bilibili.app.card.v1.Card.ItemCase.SMALL_COVER_V5 -> card.smallCoverV5.base
            bilibili.app.card.v1.Card.ItemCase.LARGE_COVER_V1 -> card.largeCoverV1.base
            bilibili.app.card.v1.Card.ItemCase.THREE_ITEM_ALL_V2 -> card.threeItemAllV2.base
            bilibili.app.card.v1.Card.ItemCase.THREE_ITEM_V1 -> card.threeItemV1.base
            bilibili.app.card.v1.Card.ItemCase.HOT_TOPIC -> card.hotTopic.base
            bilibili.app.card.v1.Card.ItemCase.THREE_ITEM_H_V5 -> card.threeItemHV5.base
            bilibili.app.card.v1.Card.ItemCase.MIDDLE_COVER_V3 -> card.middleCoverV3.base
            bilibili.app.card.v1.Card.ItemCase.LARGE_COVER_V4 -> card.largeCoverV4.base
            bilibili.app.card.v1.Card.ItemCase.POPULAR_TOP_ENTRANCE -> card.popularTopEntrance.base
            bilibili.app.card.v1.Card.ItemCase.RCMD_ONE_ITEM -> card.rcmdOneItem.base
            bilibili.app.card.v1.Card.ItemCase.SMALL_COVER_V5_AD -> card.smallCoverV5Ad.base
            else -> null
        }

    suspend fun getRecommendVideos(
        page: RecommendPage = RecommendPage(),
        preferApiType: ApiType,
    ): RecommendData {
        // App 接口的下一页游标必须基于原始列表（含被过滤掉的卡片）推进，
        // 否则整页卡片被过滤时会返回与上次相同的游标，导致重复请求同一页
        var appNextIdx: Int? = null
        val items =
            when (preferApiType) {
                ApiType.Web ->
                    BiliHttpApi
                        .getFeedRcmd(
                            idx = page.nextWebIdx,
                        ).getResponseData()
                        .item
                        .map { UgcItem.fromRcmdItem(it) }

                // 推荐流没有对应 RPC，与原版一致走 App HTTP feed/index；
                // 不能复用 Popular.Index，否则推荐和热门内容相同
                ApiType.App -> {
                    val rawItems =
                        BiliHttpApi
                            .getFeedIndex(
                                idx = page.nextAppIdx,
                                accessKey = authRepository.accessToken,
                            ).getResponseData()
                            .items
                    appNextIdx = rawItems.lastOrNull()?.idx?.plus(1)
                    rawItems
                        .filter { it.cardGoto == "av" }
                        .map { UgcItem.fromRcmdItem(it) }
                }
            }
        val nextPage =
            when (preferApiType) {
                ApiType.Web ->
                    RecommendPage(
                        nextWebIdx = page.nextWebIdx + 1,
                    )

                ApiType.App ->
                    RecommendPage(
                        nextAppIdx = appNextIdx ?: page.nextAppIdx,
                    )
            }
        return RecommendData(
            items = items,
            nextPage = nextPage,
        )
    }
}
