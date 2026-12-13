package dev.frost819.newbv.app.viewmodel.player

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class PlayerMenuItemsTest {
    @Test
    fun `all nav items have display names and icons`() {
        VideoPlayerMenuNavItem.entries.forEach { item ->
            assertThat(item.displayName).isNotEmpty()
            assertThat(item.icon).isNotNull()
        }
    }

    @Test
    fun `all picture menu items have display names`() {
        VideoPlayerPictureMenuItem.entries.forEach { item ->
            assertThat(item.displayName).isNotEmpty()
        }
    }

    @Test
    fun `MenuFocusState has three states`() {
        assertThat(MenuFocusState.entries).hasSize(3)
        assertThat(MenuFocusState.entries).containsExactly(
            MenuFocusState.MenuNav,
            MenuFocusState.Menu,
            MenuFocusState.Items,
        )
    }
}
