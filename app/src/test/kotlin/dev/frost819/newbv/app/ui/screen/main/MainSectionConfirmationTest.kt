package dev.frost819.newbv.app.ui.screen.main

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.data.datastore.HomeTopNavItem
import org.junit.jupiter.api.Test

/** 主导航重复确认刷新当前首页流，切页与其他目的地不触发额外请求。 */
class MainSectionConfirmationTest {
    @Test
    fun `confirming each current home destination refreshes exactly its own feed`() {
        mapOf(
            MainSection.Recommend to HomeTopNavItem.Recommend,
            MainSection.Popular to HomeTopNavItem.Popular,
            MainSection.Dynamics to HomeTopNavItem.Dynamics,
        ).forEach { (section, tab) ->
            val refreshed = mutableListOf<HomeTopNavItem>()
            var selected: MainSection? = null
            confirmMainSection(section, section, refreshed::add) { selected = it }
            assertThat(refreshed).containsExactly(tab)
            assertThat(selected).isEqualTo(section)
        }
    }

    @Test
    fun `switching destinations preserves cached data and still selects the requested page`() {
        MainSection.entries.forEach { current ->
            MainSection.entries.filter { it != current }.forEach { requested ->
                val refreshed = mutableListOf<HomeTopNavItem>()
                var selected: MainSection? = null
                confirmMainSection(current, requested, refreshed::add) { selected = it }
                assertThat(refreshed).isEmpty()
                assertThat(selected).isEqualTo(requested)
            }
        }
    }

    @Test
    fun `confirming a current non home page never refreshes a home feed`() {
        listOf(MainSection.Discover, MainSection.Live, MainSection.Cinema, MainSection.Personal, MainSection.Search)
            .forEach { section ->
                val refreshed = mutableListOf<HomeTopNavItem>()
                var selected: MainSection? = null
                confirmMainSection(section, section, refreshed::add) { selected = it }
                assertThat(refreshed).isEmpty()
                assertThat(selected).isEqualTo(section)
            }
    }
}
