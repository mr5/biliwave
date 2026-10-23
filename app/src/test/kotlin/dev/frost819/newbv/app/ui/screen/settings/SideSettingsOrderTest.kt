package dev.frost819.newbv.app.ui.screen.settings

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** Side 重排不得删除、重复或改编码任何底座设置分类。 */
class SideSettingsOrderTest {
    @Test
    fun sideStartsWithAppearanceWhileKeepingEveryOriginalDestinationExactlyOnce() {
        assertThat(sideSettingsCategories.first()).isEqualTo(SettingsMenuNavItem.UI)
        assertThat(sideSettingsCategories).containsExactlyElementsIn(SettingsMenuNavItem.entries)
        assertThat(SettingsMenuNavItem.entries.first()).isEqualTo(SettingsMenuNavItem.AudioVideo)
    }
}
