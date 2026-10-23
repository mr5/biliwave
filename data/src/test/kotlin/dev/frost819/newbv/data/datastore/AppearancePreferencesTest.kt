package dev.frost819.newbv.data.datastore

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 新外观编码与容错不修改底座启动 / 首页 / 个人页枚举。 */
class AppearancePreferencesTest {
    @Test
    fun `navigation codes round trip and unknown saved values fall back to existing top layout`() {
        assertThat(NavigationStyle.Top.code).isEqualTo(0)
        assertThat(NavigationStyle.Side.code).isEqualTo(1)
        NavigationStyle.entries.forEach { assertThat(NavigationStyle.fromCode(it.code)).isEqualTo(it) }
        assertThat(NavigationStyle.fromCode(-1)).isEqualTo(NavigationStyle.Top)
        assertThat(NavigationStyle.fromCode(999)).isEqualTo(NavigationStyle.Top)
    }

    @Test
    fun `new preference defaults retain top navigation icons and normal motion`() {
        assertThat(AppearancePreferences()).isEqualTo(AppearancePreferences(NavigationStyle.Top, true, false))
    }
}
