package dev.frost819.newbv.app.ui.screen.pgc

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.navigation.PgcIndexRoute
import dev.frost819.newbv.app.ui.navigation.PgcRankRoute
import dev.frost819.newbv.app.ui.navigation.PgcTimelineRoute
import dev.frost819.newbv.biliapi.entity.pgc.PgcType
import dev.frost819.newbv.biliapi.entity.season.TimelineFilter
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test

/** 独立索引 / 排行路由保留六分区，损坏参数安全回退已有分区。 */
class PgcBrowseRoutesTest {
    @Test
    fun `index and rank typed routes round trip every region`() {
        PgcType.entries.forEach { type ->
            val index = PgcIndexRoute(type.name)
            val rank = PgcRankRoute(type.name)
            assertThat(Json.decodeFromString<PgcIndexRoute>(Json.encodeToString(index))).isEqualTo(index)
            assertThat(Json.decodeFromString<PgcRankRoute>(Json.encodeToString(rank))).isEqualTo(rank)
            assertThat(pgcTypeFromRoute(type.name)).isEqualTo(type)
        }
    }

    @Test
    fun `unknown route region falls back without inventing a category`() {
        assertThat(pgcTypeFromRoute("missing-region")).isEqualTo(PgcType.Anime)
        assertThat(pgcTypeFromRoute("")).isEqualTo(PgcType.Anime)
    }

    @Test
    fun `timeline typed route round trips known filter and invalid input safely resolves`() {
        TimelineFilter.entries.forEach { filter ->
            val route = PgcTimelineRoute(filter.name)
            assertThat(Json.decodeFromString<PgcTimelineRoute>(Json.encodeToString(route))).isEqualTo(route)
            assertThat(timelineFilterFromRoute(filter.name)).isEqualTo(filter)
        }
        assertThat(timelineFilterFromRoute("missing")).isEqualTo(TimelineFilter.Anime)
    }
}
