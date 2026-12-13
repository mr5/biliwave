package dev.frost819.newbv.app.ui.screen.personal

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.navigation.PgcFeatureRoute
import dev.frost819.newbv.biliapi.entity.user.HistoryItem
import dev.frost819.newbv.biliapi.entity.user.HistoryItemType
import org.junit.jupiter.api.Test

class PersonalGridFocusTest {
    @Test
    fun `focus follows a moved card and only falls back when it disappears`() {
        val previous = listOf(null, "a", "b", "c")
        assertThat(personalFocusTarget("b", previous, listOf("b", "a", "c"))).isEqualTo("b")
        assertThat(personalFocusTarget("b", previous, listOf("a", "c"))).isEqualTo("c")
        assertThat(personalFocusTarget("c", previous, listOf("a", "b", null))).isEqualTo("b")
        assertThat(personalFocusTarget("b", previous, previous + "d")).isNull()
        assertThat(personalFocusTarget("external", previous, previous)).isNull()
    }

    @Test
    fun `app pgc history cannot open a video using its record id`() {
        val app = history()
        assertThat(app.historyTarget()).isEqualTo(HistoryTarget.MissingEpisode)
        assertThat(app.copy(epid = 0).historyTarget()).isEqualTo(HistoryTarget.MissingEpisode)
        val web = app.copy(epid = 42)
        assertThat(web.historyTarget()).isEqualTo(HistoryTarget.Feature(PgcFeatureRoute(epid = 42L)))
        assertThat(web.historyKey()).isNotEqualTo(app.historyKey())
        val archive = app.copy(type = HistoryItemType.Archive, cid = 12L)
        assertThat(archive.historyTarget()).isEqualTo(HistoryTarget.Video)
        assertThat(archive.copy(epid = 0, bvid = "fixture").historyTarget()).isEqualTo(HistoryTarget.Video)
    }

    private fun history() =
        HistoryItem(
            oid = 11L,
            bvid = "",
            cid = 0L,
            kid = 88L,
            epid = null,
            seasonId = null,
            title = "示例",
            cover = "",
            author = "",
            mid = null,
            duration = 30,
            progress = 0,
            type = HistoryItemType.Pgc,
        )
}
