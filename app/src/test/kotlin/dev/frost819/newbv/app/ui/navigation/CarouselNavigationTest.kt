package dev.frost819.newbv.app.ui.navigation

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.CarouselData
import org.junit.jupiter.api.Test

/** 轮播目标的具体 EP、整季与普通视频身份边界。 */
class CarouselNavigationTest {
    private val banner = CarouselData.CarouselItem(cover = "", title = "服务端轮播")

    @Test
    fun `movie EP-only item ignores the minus-one season placeholder`() {
        val item = banner.copy(seasonId = -1, episodeId = 800003)
        assertThat(carouselDestination(item)).isEqualTo(CarouselDestination.Pgc(PgcFeatureRoute(epid = 800003)))
    }

    @Test
    fun `a specific episode remains specific even when its season is also supplied`() {
        val item = banner.copy(seasonId = 40002, episodeId = 800003)
        assertThat(carouselDestination(item)).isEqualTo(CarouselDestination.Pgc(PgcFeatureRoute(epid = 800003)))
    }

    @Test
    fun `positive season without a positive episode uses the season route`() {
        for (episode in listOf(null, 0, -1)) {
            assertThat(carouselDestination(banner.copy(seasonId = 40002, episodeId = episode)))
                .isEqualTo(CarouselDestination.Pgc(PgcFeatureRoute(seasonId = 40002)))
        }
    }

    @Test
    fun `UGC AV and BV survive without entering the PGC namespace`() {
        val item = banner.copy(avid = 170001, bvid = "BV17x411w7KC", seasonId = -1, episodeId = 0)
        assertThat(carouselDestination(item))
            .isEqualTo(CarouselDestination.Ugc(VideoDetailRoute(aid = 170001, bvid = "BV17x411w7KC")))
    }

    @Test
    fun `BV-only item normalizes an invalid AV to the existing detail resolver`() {
        for (aid in listOf(null, 0L, -1L)) {
            assertThat(carouselDestination(banner.copy(avid = aid, bvid = "BV17x411w7KC")))
                .isEqualTo(CarouselDestination.Ugc(VideoDetailRoute(aid = 0, bvid = "BV17x411w7KC")))
        }
    }

    @Test
    fun `invalid IDs and title-like IDs cannot fabricate a destination`() {
        val item = banner.copy(title = "ep800003 ss40002 BV17x411w7KC", avid = -1, seasonId = -1, episodeId = 0)
        assertThat(carouselDestination(item)).isNull()
        assertThat(carouselDestination(banner.copy(avid = 0, seasonId = 0, episodeId = -1, bvid = " "))).isNull()
    }

    @Test
    fun `UGC AV remains a Long and a valid PGC target takes precedence over unrelated AV metadata`() {
        assertThat(carouselDestination(banner.copy(avid = 3_000_000_000L)))
            .isEqualTo(CarouselDestination.Ugc(VideoDetailRoute(aid = 3_000_000_000L)))
        assertThat(carouselDestination(banner.copy(avid = 170001, episodeId = 800003)))
            .isEqualTo(CarouselDestination.Pgc(PgcFeatureRoute(epid = 800003)))
    }
}
