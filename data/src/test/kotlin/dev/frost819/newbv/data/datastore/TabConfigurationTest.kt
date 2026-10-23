package dev.frost819.newbv.data.datastore

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** Stable IDs and group boundaries must survive malformed storage and later additions. */
class TabConfigurationTest {
    @Test
    fun `all fifteen real global destinations are independently configurable`() {
        assertThat(TabIds.content)
            .containsExactly("recommend", "discover", "live", "popular", "anime", "cinema", "pgc_index", "dynamics")
            .inOrder()
        assertThat(TabIds.personal)
            .containsExactly(
                "history",
                "watch_later",
                "following_bangumi",
                "following_cinema",
                "favorites",
                "courses",
                "personal",
            ).inOrder()
        assertThat(TabIds.all).hasSize(15)
        assertThat(TabIds.all.distinct()).hasSize(15)
        assertThat(TabConfiguration().visibleIds())
            .containsExactly("recommend", "discover", "live", "popular", "cinema", "dynamics", "personal")
            .inOrder()
        assertThat(TabIds.defaultHidden).hasSize(8)
    }

    @Test
    fun `empty custom order preserves the supplied legacy home order and fills new destinations`() {
        val legacy = listOf("popular", "discover", "live", "dynamics", "recommend", "cinema", "personal", "search")
        val configuration = TabConfiguration()
        assertThat(configuration.normalized().order).isEmpty()
        assertThat(configuration.visibleIds(legacy))
            .containsExactly("popular", "discover", "live", "dynamics", "recommend", "cinema", "personal")
            .inOrder()
        assertThat(configuration.orderedIds(legacy)).containsExactlyElementsIn(TabIds.all)
    }

    @Test
    fun `normalization drops unknown duplicates adds missing entries and repairs cross group storage`() {
        val normalized =
            TabConfiguration(
                order = listOf("courses", "live", "search", "live", "anime", "history", "settings", "recommend"),
                hidden = setOf("courses", "settings", "unknown", "search"),
            ).normalized()
        assertThat(normalized.order.take(3)).containsExactly("live", "anime", "recommend").inOrder()
        assertThat(normalized.order.take(8)).containsExactlyElementsIn(TabIds.content)
        assertThat(normalized.order.drop(8).take(2)).containsExactly("courses", "history").inOrder()
        assertThat(normalized.order).containsExactlyElementsIn(TabIds.all)
        assertThat(normalized.hidden).containsExactly("courses")
        assertThat(normalized.normalized()).isEqualTo(normalized)
    }

    @Test
    fun `all destinations can be hidden without inventing a group fallback`() {
        val hidden =
            TabIds.all.fold(
                TabConfiguration(),
            ) { configuration, id -> configuration.withVisibility(id, false) }
        assertThat(hidden.hidden).containsExactlyElementsIn(TabIds.all)
        assertThat(hidden.visibleIds()).isEmpty()
        assertThat(TabConfiguration.decode(hidden.encode())).isEqualTo(hidden)
        val visible = hidden.withVisibility("pgc_index", true)
        assertThat(visible.visibleIds()).containsExactly("pgc_index")
        assertThat(visible.withVisibility("search", false)).isEqualTo(visible)
        assertThat(visible.withVisibility("account", true)).isEqualTo(visible)
        assertThat(visible.withVisibility("settings", true)).isEqualTo(visible)
    }

    @Test
    fun `moves include hidden destinations but never cross group or wrap boundaries`() {
        val initial = TabConfiguration()
        val changed = initial.moved(TabGroup.Content, "anime", -1)
        assertThat(changed.order.take(5)).containsExactly("recommend", "discover", "live", "anime", "popular").inOrder()
        assertThat(changed.hidden).isEqualTo(initial.hidden)
        val personal = changed.moved(TabGroup.Personal, "watch_later", -1)
        assertThat(personal.order.drop(8).take(2)).containsExactly("watch_later", "history").inOrder()
        assertThat(personal.moved(TabGroup.Content, "dynamics", 1)).isEqualTo(personal)
        assertThat(personal.moved(TabGroup.Personal, "watch_later", -1)).isEqualTo(personal)
        assertThat(personal.moved(TabGroup.Content, "personal", -1)).isEqualTo(personal)
        assertThat(personal.moved(TabGroup.Content, "live", 2)).isEqualTo(personal)
        assertThat(personal.moved(TabGroup.Personal, "unknown", 1)).isEqualTo(personal)
    }

    @Test
    fun `explicit home pin reorders only home slots without unhiding destinations`() {
        val order = listOf("live", "popular", "anime", "dynamics", "discover", "recommend") + TabIds.personal.reversed()
        val configuration = TabConfiguration(order = order, hidden = setOf("dynamics", "history")).normalized()
        val pinned = configuration.withHomePin(HomeTopNavItem.Recommend)
        val homeIds = setOf("recommend", "popular", "dynamics")
        val unchanged = configuration.order.filterNot { it in homeIds }
        assertThat(pinned.order.filter { it in homeIds }).containsExactly("recommend", "popular", "dynamics").inOrder()
        assertThat(pinned.order.filterNot { it in homeIds }).containsExactlyElementsIn(unchanged).inOrder()
        assertThat(pinned.hidden).isEqualTo(configuration.hidden)
        assertThat(TabConfiguration().withHomePin(HomeTopNavItem.Popular).order).isEmpty()
    }

    @Test
    fun `codec round trips custom values and safely handles malformed or future storage`() {
        val custom = TabConfiguration().moved(TabGroup.Content, "popular", -1).withVisibility("courses", true)
        assertThat(TabConfiguration.decode(custom.encode())).isEqualTo(custom)
        for (invalid in listOf("", "not json", "[]", "null", "{\"order\":23}", "{\"hidden\":23}")) {
            assertThat(TabConfiguration.decode(invalid)).isEqualTo(TabConfiguration())
        }
        assertThat(TabConfiguration.decode("{\"future\":true}")).isEqualTo(TabConfiguration())
        assertThat(TabConfiguration.decode("{\"order\":[\"unknown\"],\"hidden\":[\"search\"]}"))
            .isEqualTo(TabConfiguration(order = emptyList(), hidden = emptySet()))
        assertThat(TabConfiguration.decode("{}")).isEqualTo(TabConfiguration())
    }
}
