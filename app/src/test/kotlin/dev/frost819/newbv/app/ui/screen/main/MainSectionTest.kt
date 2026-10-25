package dev.frost819.newbv.app.ui.screen.main

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.pgc.PgcType
import dev.frost819.newbv.data.datastore.HomeTopNavItem
import dev.frost819.newbv.data.datastore.LeftNaviItem
import dev.frost819.newbv.data.datastore.PersonalTopNavItem
import dev.frost819.newbv.data.datastore.TabConfiguration
import dev.frost819.newbv.data.datastore.TabIds
import org.junit.jupiter.api.Test

/** 启动页偏好与全局目的地的兼容性。 */
class MainSectionTest {
    @Test
    fun `pinned home tab rotates only the three home destinations`() {
        HomeTopNavItem.entries.forEach { firstTab ->
            val actual = MainSection.orderedForPreferences(firstTab)
            val firstIndex = HomeTopNavItem.entries.indexOf(firstTab)
            val expectedTabs = HomeTopNavItem.entries.drop(firstIndex) + HomeTopNavItem.entries.take(firstIndex)
            assertThat(actual.filter { it.page == LeftNaviItem.Home }.map { it.homeTab })
                .containsExactlyElementsIn(expectedTabs)
                .inOrder()
            assertThat(actual).containsExactlyElementsIn(MainSection.legacySections)
            MainSection.legacySections.forEachIndexed { index, section ->
                if (section.page != LeftNaviItem.Home) assertThat(actual[index]).isEqualTo(section)
            }
        }
    }

    @Test
    fun `every home preference opens the matching feed`() {
        HomeTopNavItem.entries.forEach { tab ->
            val section = MainSection.fromPreferences(LeftNaviItem.Home, tab)
            assertThat(section.page).isEqualTo(LeftNaviItem.Home)
            assertThat(section.homeTab).isEqualTo(tab)
        }
    }

    @Test
    fun `every other saved page remains reachable regardless of home preference`() {
        LeftNaviItem.entries.filter { it != LeftNaviItem.Home }.forEach { page ->
            HomeTopNavItem.entries.forEach { tab ->
                assertThat(MainSection.fromPreferences(page, tab).page).isEqualTo(page)
            }
        }
    }

    @Test
    fun `default configuration preserves exactly the old eight destinations for every pin`() {
        HomeTopNavItem.entries.forEach { pin ->
            assertThat(navigationSectionsForPreferences(TabConfiguration(), pin))
                .containsExactlyElementsIn(MainSection.orderedForPreferences(pin))
                .inOrder()
        }
    }

    @Test
    fun `all fifteen configured entries map to distinct real targets plus a fixed search`() {
        val visible = navigationSectionsForPreferences(TabConfiguration(hidden = emptySet()), HomeTopNavItem.Recommend)
        assertThat(visible.map { it.tabId }.dropLast(1)).containsExactlyElementsIn(TabIds.all)
        assertThat(visible).hasSize(16)
        assertThat(visible.last()).isEqualTo(MainSection.Search)
        assertThat(visible.distinct()).hasSize(16)
        assertThat(MainSection.Anime.pgcType).isEqualTo(PgcType.Anime)
        assertThat(MainSection.FindMovies.isIndexShortcut).isTrue()
        assertThat(MainSection.entries.filter { it.personalTab != null }.map { it.personalTab })
            .containsExactlyElementsIn(PersonalTopNavItem.entries)
        assertThat(MainSection.fromPreferences(LeftNaviItem.PGC, HomeTopNavItem.Popular)).isEqualTo(MainSection.Cinema)
        assertThat(
            MainSection.fromPreferences(LeftNaviItem.Personal, HomeTopNavItem.Recommend),
        ).isEqualTo(MainSection.Personal)
    }

    @Test
    fun `anime and cinema explicitly select different pgc feeds including the saved cinema startup`() {
        assertThat(MainSection.Anime.page).isEqualTo(LeftNaviItem.PGC)
        assertThat(MainSection.Cinema.page).isEqualTo(LeftNaviItem.PGC)
        assertThat(MainSection.Anime.pgcType).isEqualTo(PgcType.Anime)
        assertThat(MainSection.Cinema.pgcType).isEqualTo(PgcType.Movie)
        assertThat(MainSection.fromPreferences(LeftNaviItem.PGC, HomeTopNavItem.Recommend).pgcType)
            .isEqualTo(PgcType.Movie)
    }

    @Test
    fun `hiding all tabs keeps real search and no unknown placeholder destination`() {
        val hidden = TabConfiguration(hidden = TabIds.all.toSet())
        assertThat(
            navigationSectionsForPreferences(hidden, HomeTopNavItem.Dynamics),
        ).containsExactly(MainSection.Search)
        val one = hidden.withVisibility("history", true)
        assertThat(navigationSectionsForPreferences(one, HomeTopNavItem.Popular))
            .containsExactly(MainSection.History, MainSection.Search)
            .inOrder()
        assertThat(visibleMainSelection(MainSection.Popular, listOf(MainSection.History, MainSection.Search)))
            .isEqualTo(MainSection.History)
        assertThat(visibleMainSelection(MainSection.History, listOf(MainSection.History, MainSection.Search)))
            .isEqualTo(MainSection.History)
        assertThat(visibleMainSelection(MainSection.Personal, emptyList())).isEqualTo(MainSection.Search)
    }

    @Test
    fun `custom order can expose every shortcut and reorder without changing destination identity`() {
        val order = TabIds.content.reversed() + TabIds.personal.reversed()
        val visible = navigationSectionsForPreferences(TabConfiguration(order, emptySet()), HomeTopNavItem.Dynamics)
        assertThat(visible.map { it.tabId }).containsExactlyElementsIn(order + "search").inOrder()
        assertThat(MainSection.legacySections.map { it.ordinal }).containsExactly(0, 1, 2, 3, 4, 5, 6, 7).inOrder()
    }
}
