package dev.frost819.newbv.app.ui.screen.settings

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * [SettingsMenuNavItem] 枚举的单元测试。
 */
class SettingsMenuNavItemTest {
    @Test
    fun enum_keepsOriginalEightAndAppendsDanmakuSettings() {
        assertThat(SettingsMenuNavItem.entries).hasSize(9)
    }

    @Test
    fun enum_entriesInExpectedOrder() {
        assertThat(SettingsMenuNavItem.entries[0]).isEqualTo(SettingsMenuNavItem.AudioVideo)
        assertThat(SettingsMenuNavItem.entries[1]).isEqualTo(SettingsMenuNavItem.UI)
        assertThat(SettingsMenuNavItem.entries[2]).isEqualTo(SettingsMenuNavItem.Other)
        assertThat(SettingsMenuNavItem.entries[3]).isEqualTo(SettingsMenuNavItem.Storage)
        assertThat(SettingsMenuNavItem.entries[4]).isEqualTo(SettingsMenuNavItem.Info)
        assertThat(SettingsMenuNavItem.entries[5]).isEqualTo(SettingsMenuNavItem.About)
        assertThat(SettingsMenuNavItem.entries[6]).isEqualTo(SettingsMenuNavItem.Subtitle)
        assertThat(SettingsMenuNavItem.entries[7]).isEqualTo(SettingsMenuNavItem.Continuous)
        assertThat(SettingsMenuNavItem.entries[8]).isEqualTo(SettingsMenuNavItem.Danmaku)
    }

    @Test
    fun displayNames_allNonEmpty() {
        SettingsMenuNavItem.entries.forEach { item ->
            assertThat(item.displayName).isNotEmpty()
        }
    }

    @Test
    fun displayNames_knownValues() {
        assertThat(SettingsMenuNavItem.AudioVideo.displayName).isEqualTo("播放设置")
        assertThat(SettingsMenuNavItem.UI.displayName).isEqualTo("界面与导航")
        assertThat(SettingsMenuNavItem.Other.displayName).isEqualTo("接口与诊断")
        assertThat(SettingsMenuNavItem.Storage.displayName).isEqualTo("存储管理")
        assertThat(SettingsMenuNavItem.Info.displayName).isEqualTo("设备信息")
        assertThat(SettingsMenuNavItem.About.displayName).isEqualTo("关于")
        assertThat(SettingsMenuNavItem.Subtitle.displayName).isEqualTo("字幕设置")
        assertThat(SettingsMenuNavItem.Continuous.displayName).isEqualTo("连播设置")
        assertThat(SettingsMenuNavItem.Danmaku.displayName).isEqualTo("弹幕设置")
    }
}
