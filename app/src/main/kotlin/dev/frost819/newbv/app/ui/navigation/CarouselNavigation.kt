package dev.frost819.newbv.app.ui.navigation

import androidx.navigation.NavController
import dev.frost819.newbv.biliapi.entity.CarouselData

/** 轮播项中服务端实际提供的详情目标，PGC 与普通视频保留各自身份。 */
internal sealed interface CarouselDestination {
    /** 已验证为正值的具体 EP 或整季详情路由。 */
    data class Pgc(
        val route: PgcFeatureRoute,
    ) : CarouselDestination

    /** 有 AV 或 BV 身份的普通视频详情，交由详情页解析真实 CID。 */
    data class Ugc(
        val route: VideoDetailRoute,
    ) : CarouselDestination
}

/**
 * 只使用结构化 ID 选择轮播目标；具体 EP 优先于整季，负数占位值不进入路由。
 *
 * UGC 保留 AV / BV 路径，未知 CID 经详情加载，不从标题或封面 URL 猜测身份。
 */
internal fun carouselDestination(item: CarouselData.CarouselItem): CarouselDestination? {
    val episodeId = item.episodeId?.takeIf { it > 0 }?.toLong()
    val seasonId = item.seasonId?.takeIf { it > 0 }?.toLong()
    val aid = item.avid?.takeIf { it > 0L } ?: 0L
    val bvid = item.bvid?.takeIf { it.isNotBlank() }.orEmpty()
    return when {
        episodeId != null -> CarouselDestination.Pgc(PgcFeatureRoute(epid = episodeId))
        seasonId != null -> CarouselDestination.Pgc(PgcFeatureRoute(seasonId = seasonId))
        aid > 0L || bvid.isNotEmpty() -> CarouselDestination.Ugc(VideoDetailRoute(aid = aid, bvid = bvid))
        else -> null
    }
}

/** 导航到轮播项的真实详情；没有有效结构化身份时保留当前页面。 */
internal fun NavController.navigateFromCarousel(item: CarouselData.CarouselItem): Boolean =
    when (val destination = carouselDestination(item)) {
        is CarouselDestination.Pgc -> {
            navigate(destination.route)
            true
        }
        is CarouselDestination.Ugc -> {
            navigate(destination.route)
            true
        }
        null -> false
    }
