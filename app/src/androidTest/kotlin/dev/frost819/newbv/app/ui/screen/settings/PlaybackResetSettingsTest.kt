package dev.frost819.newbv.app.ui.screen.settings

import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.entity.player.shortcut.PlayerCustomShortcut
import dev.frost819.newbv.app.entity.player.shortcut.PlayerCustomShortcutAction
import dev.frost819.newbv.app.entity.player.shortcut.PlayerCustomShortcutsCodec
import dev.frost819.newbv.app.testutil.IsolatedPrefsFixture
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import dev.frost819.newbv.app.ui.component.settings.displayName
import dev.frost819.newbv.app.ui.screen.settings.content.AudioVideoSettingsContent
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.data.datastore.ActionAfterPlay
import dev.frost819.newbv.data.datastore.Audio
import dev.frost819.newbv.data.datastore.NavigationStyle
import dev.frost819.newbv.data.datastore.PlaySpeed
import dev.frost819.newbv.data.datastore.PlaybackSettingsSnapshot
import dev.frost819.newbv.data.datastore.PlaybackSpeeds
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.Resolution
import dev.frost819.newbv.data.datastore.VideoCodec
import dev.frost819.newbv.player.WidevineConfig
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/** 真播放页滚动、取消/等待/失败与独立真实 DataStore 恢复，不改用户存储。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class PlaybackResetSettingsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var preferences: IsolatedPrefsFixture
    private lateinit var defaults: PlaybackSettingsSnapshot

    @Before fun setUp() {
        preferences = IsolatedPrefsFixture()
        defaults = Prefs.playbackSettingsSnapshot()
        Prefs.defaultQuality = Resolution.R720P
        Prefs.defaultVideoCodec = VideoCodec.HEVC
        Prefs.filterAbove60Fps = true
        Prefs.filterAbove30Fps = true
        Prefs.defaultAudio = Audio.A64K
        Prefs.defaultPlaySpeed = PlaySpeed.X2
        Prefs.commonPlaySpeeds = listOf(1f, 2f)
        Prefs.rememberPlaySpeed = true
        Prefs.lastPlaySpeed = 1.5f
        Prefs.actionAfterPlay = ActionAfterPlay.Exit
        Prefs.playerCustomShortcuts =
            PlayerCustomShortcutsCodec.serialize(
                listOf(PlayerCustomShortcut(KeyEvent.KEYCODE_MENU, PlayerCustomShortcutAction.ToggleDanmaku)),
            )
        Prefs.enableSoftwareVideoDecoder = true
        Prefs.enableFfmpegAudioRenderer = true
        Prefs.showPlayerDebugInfo = true
        Prefs.autoSelectCdn = false
        Prefs.widevineProvisioning = "bilibili"
        Prefs.showTabIcons = false
        Prefs.continuousEpisodes = false
        Prefs.defaultDanmakuScale = 1.25f
        Prefs.defaultSubtitleBold = true
        Prefs.uid = 77L
    }

    @After fun tearDown() {
        if (this::preferences.isInitialized) preferences.close()
    }

    private fun focus(text: String) {
        rule.waitUntil(5_000) {
            runCatching { rule.onNode(hasText(text) and isFocused()).isDisplayed() }.getOrDefault(false)
        }
        rule.onNode(hasText(text) and isFocused()).assertIsFocused().assertIsDisplayed()
    }

    private fun press(
        text: String,
        key: Key,
        count: Int = 1,
    ) {
        rule.onNode(hasText(text) and isFocused()).performKeyInput { repeat(count) { pressKey(key) } }
        rule.waitForIdle()
    }

    private fun openBottom(
        style: NavigationStyle,
        probe: suspend (WidevineConfig) -> Map<String, String> = { error("unexpected probe") },
        reset: suspend () -> Result<PlaybackSettingsSnapshot>,
    ) {
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                SettingsBrowser(navigationStyle = style) { category ->
                    if (category == SettingsMenuNavItem.AudioVideo) {
                        AudioVideoSettingsContent(probe = probe, resetSettings = reset)
                    } else {
                        SettingsColumn {}
                    }
                }
            }
        }
        if (style == NavigationStyle.Side) {
            rule.waitUntil(5_000) {
                runCatching {
                    rule.onNodeWithTag("settings_category_UI").assertIsFocused()
                    true
                }.getOrDefault(false)
            }
            rule.onNodeWithTag("settings_category_UI").performKeyInput { pressKey(Key.DirectionDown) }
            rule.waitForIdle()
            rule.onNodeWithTag("settings_category_AudioVideo").assertIsFocused().performKeyInput {
                pressKey(Key.DirectionCenter)
            }
            rule.waitForIdle()
            rule.onNodeWithTag("settings_category_AudioVideo").assertIsFocused().performKeyInput {
                pressKey(Key.DirectionRight)
            }
        } else {
            rule.waitUntil(5_000) {
                runCatching {
                    rule.onNodeWithTag("settings_category_AudioVideo").assertIsFocused()
                    true
                }.getOrDefault(false)
            }
            rule.onNodeWithTag("settings_category_AudioVideo").performKeyInput { pressKey(Key.DirectionCenter) }
        }
        focus("默认分辨率")
        press("默认分辨率", Key.DirectionDown, 13)
        focus("恢复播放默认设置")
        assertThat(rule.onNodeWithText("默认分辨率").isDisplayed()).isFalse()
    }

    private fun assertStored(snapshot: PlaybackSettingsSnapshot) {
        rule.waitForIdle()
        assertThat(Prefs.playbackSettingsSnapshot()).isEqualTo(snapshot)
        preferences.assertStored(intPreferencesKey("dq"), snapshot.defaultQuality.code)
        preferences.assertStored(intPreferencesKey("dvc"), snapshot.defaultVideoCodec.ordinal)
        preferences.assertStored(booleanPreferencesKey("filter_above_60_fps"), snapshot.filterAbove60Fps)
        preferences.assertStored(booleanPreferencesKey("filter_above_30_fps"), snapshot.filterAbove30Fps)
        preferences.assertStored(intPreferencesKey("da"), snapshot.defaultAudio.code)
        preferences.assertStored(intPreferencesKey("dps"), snapshot.defaultPlaySpeed.code)
        preferences.assertStored(
            stringPreferencesKey("common_play_speeds"),
            snapshot.commonPlaySpeeds.joinToString(","),
        )
        preferences.assertStored(booleanPreferencesKey("remember_play_speed"), snapshot.rememberPlaySpeed)
        preferences.assertStored(floatPreferencesKey("last_play_speed"), snapshot.lastPlaySpeed)
        preferences.assertStored(intPreferencesKey("action_after_play"), snapshot.actionAfterPlay.code)
        preferences.assertStored(stringPreferencesKey("player_custom_shortcuts"), snapshot.playerCustomShortcuts)
        preferences.assertStored(
            booleanPreferencesKey("enable_software_video_decoder"),
            snapshot.enableSoftwareVideoDecoder,
        )
        preferences.assertStored(
            booleanPreferencesKey("enable_ffmpeg_audio_renderer"),
            snapshot.enableFfmpegAudioRenderer,
        )
        preferences.assertStored(booleanPreferencesKey("show_player_debug_info"), snapshot.showPlayerDebugInfo)
        preferences.assertStored(booleanPreferencesKey("auto_select_cdn"), snapshot.autoSelectCdn)
        preferences.assertStored(stringPreferencesKey("widevine_provisioning"), snapshot.widevineProvisioning)
    }

    @Test
    fun widevinePriorityAndCustomAddressRequireExplicitSelection() {
        openBottom(NavigationStyle.Top) { Prefs.resetPlaybackSettingsToDefaults() }
        val title = "Widevine 设备认证"
        press("恢复播放默认设置", Key.DirectionUp, 2)
        focus(title)
        rule.onNodeWithText("优先 B 站 → Google 中国区 → Google 主站").assertIsDisplayed()
        press(title, Key.DirectionCenter)
        focus("优先 B 站")
        press("优先 B 站", Key.DirectionDown)
        press("优先 Google 主站", Key.DirectionCenter)
        focus(title)
        preferences.assertStored(stringPreferencesKey("widevine_provisioning"), "google")

        fun openCustom() {
            press(title, Key.DirectionCenter)
            focus("优先 Google 主站")
            press("优先 Google 主站", Key.DirectionDown)
            press("自定义地址", Key.DirectionCenter)
            rule.onNodeWithTag("widevine_url").assertIsFocused()
        }
        openCustom()
        rule.onNodeWithTag("widevine_url").performTextReplacement("http://example.org")
        rule.onNodeWithText("保存").assertIsNotEnabled()
        rule.onNodeWithTag("widevine_url").performKeyInput { pressKey(Key.DirectionDown) }
        focus("取消")
        press("取消", Key.DirectionCenter)
        focus(title)
        preferences.assertStored(stringPreferencesKey("widevine_provisioning"), "google")
        openCustom()
        val address = "https://example.org/widevine"
        rule.onNodeWithTag("widevine_url").performTextReplacement(address)
        rule.onNodeWithTag("widevine_url").performKeyInput { pressKey(Key.DirectionDown) }
        focus("保存")
        press("保存", Key.DirectionCenter)
        focus(title)
        preferences.assertStored(stringPreferencesKey("widevine_provisioning"), address)
        rule.onNodeWithText("仅使用 example.org 完成设备认证").assertIsDisplayed()
        press(title, Key.DirectionCenter)
        focus("自定义地址")
        press("自定义地址", Key.DirectionUp, 4)
        press("自动", Key.DirectionCenter)
        focus(title)
        preferences.assertStored(stringPreferencesKey("widevine_provisioning"), "auto")
        rule.onNodeWithText("自动 · Google 中国区 → B 站 → Google 主站").assertIsDisplayed()
    }

    @Test
    fun topPlaybackScrollsToTheLastRowCancelAndBackKeepEveryValueAndRestoreFocusWithoutATransaction() {
        var calls = 0
        val original = Prefs.playbackSettingsSnapshot()
        openBottom(NavigationStyle.Top) {
            calls++
            Prefs.resetPlaybackSettingsToDefaults()
        }
        press("恢复播放默认设置", Key.DirectionCenter)
        focus("取消")
        press("取消", Key.DirectionCenter)
        focus("恢复播放默认设置")
        press("恢复播放默认设置", Key.DirectionCenter)
        focus("取消")
        pressBack()
        focus("恢复播放默认设置")
        rule.runOnIdle { assertThat(calls).isEqualTo(0) }
        assertStored(original)
    }

    @Test
    fun sidePlaybackResetsAllPageValuesAndShortcutCountWithRealPersistenceAndKeepsOtherGroups() {
        var calls = 0
        openBottom(NavigationStyle.Side) {
            calls++
            Prefs.resetPlaybackSettingsToDefaults()
        }
        press("恢复播放默认设置", Key.DirectionCenter)
        focus("取消")
        press("取消", Key.DirectionDown)
        focus("恢复默认")
        press("恢复默认", Key.DirectionCenter)
        focus("恢复播放默认设置")
        assertStored(defaults)
        rule.runOnIdle { assertThat(calls).isEqualTo(1) }
        preferences.assertStored(booleanPreferencesKey("show_tab_icons"), false)
        preferences.assertStored(booleanPreferencesKey("continuous_episodes"), false)
        preferences.assertStored(floatPreferencesKey("dds2"), 1.25f)
        preferences.assertStored(booleanPreferencesKey("subtitle_bold"), true)
        preferences.assertStored(longPreferencesKey("uid"), 77L)
        press("恢复播放默认设置", Key.DirectionUp, 6)
        focus("自定义播放快捷键")
        rule.onNode(hasText("自定义播放快捷键") and hasText("0 个绑定")).assertIsDisplayed()
        press("自定义播放快捷键", Key.DirectionUp)
        focus("沿用上次播放倍速")
        press("沿用上次播放倍速", Key.DirectionUp)
        focus("常用倍速")
        rule
            .onNode(
                hasText("常用倍速") and
                    hasText(defaults.commonPlaySpeeds.joinToString(", ", transform = PlaybackSpeeds::label)),
            ).assertIsDisplayed()
        rule.onNodeWithText("沿用上次播放倍速").assertIsOff()
        rule.onNodeWithText("帧率上限").assertExists()
        rule.onNodeWithText("不限制；", substring = true).assertExists()
        press("常用倍速", Key.DirectionUp, 5)
        focus("默认分辨率")
        rule.onNode(hasText("默认分辨率") and hasText(defaults.defaultQuality.displayName)).assertIsDisplayed()
    }

    @Test
    fun diagnosticExplainsWhyThereMayBeNoProvisioningHistory() {
        openBottom(NavigationStyle.Top) { error("unexpected reset") }
        press("恢复播放默认设置", Key.DirectionUp)
        focus("设备认证诊断")
        press("设备认证诊断", Key.DirectionCenter)
        focus("检测连接")
        rule.onNodeWithText("暂无记录。已有证书时可能无需再次认证。").assertIsDisplayed()
        pressBack()
        focus("设备认证诊断")
    }

    @Test
    fun diagnosticOnlyProbesOnDemandAndReturnsFocusWithoutChangingSettingsOrHistory() {
        val history = "12-13 10:00 · www.googleapis.cn · 认证通过"
        Prefs.lastWidevineProvision = history
        var calls = 0
        val result = CompletableDeferred<Map<String, String>>()
        openBottom(NavigationStyle.Top, probe = {
            calls++
            assertThat(it).isEqualTo(WidevineConfig("bilibili"))
            result.await()
        }) { error("unexpected reset") }
        press("恢复播放默认设置", Key.DirectionUp)
        focus("设备认证诊断")
        press("设备认证诊断", Key.DirectionCenter)
        focus("检测连接")
        rule.onNodeWithText(history).assertIsDisplayed()
        rule.runOnIdle { assertThat(calls).isEqualTo(0) }
        press("检测连接", Key.DirectionCenter)
        focus("检测中…")
        press("检测中…", Key.DirectionCenter)
        rule.runOnIdle {
            assertThat(calls).isEqualTo(1)
            result.complete(
                mapOf(
                    "bvc-drm.bilivideo.com" to "HTTP 403 · 42 ms",
                    "www.googleapis.cn" to "HTTP 404 · 110 ms",
                    "www.googleapis.com" to "连接超时",
                ),
            )
        }
        focus("重新检测")
        rule.onNodeWithText("HTTP 403 · 42 ms").assertIsDisplayed()
        rule.onNodeWithText("连接超时").assertIsDisplayed()
        press("重新检测", Key.DirectionRight)
        focus("关闭")
        press("关闭", Key.DirectionCenter)
        focus("设备认证诊断")
        press("设备认证诊断", Key.DirectionCenter)
        focus("检测连接")
        pressBack()
        focus("设备认证诊断")
        assertThat(Prefs.lastWidevineProvision).isEqualTo(history)
        assertThat(Prefs.widevineProvisioning).isEqualTo("bilibili")
    }

    @Test
    fun confirmedPendingBlocksRepeatedInputsFailureKeepsValuesAndRetryUsesTheRealTransaction() {
        var calls = 0
        val gate = CompletableDeferred<Unit>()
        val original = Prefs.playbackSettingsSnapshot()
        openBottom(NavigationStyle.Top) {
            calls++
            if (calls == 1) {
                gate.await()
                Result.failure(IOException("fixture failure"))
            } else {
                Prefs.resetPlaybackSettingsToDefaults()
            }
        }
        press("恢复播放默认设置", Key.DirectionCenter)
        focus("取消")
        press("取消", Key.DirectionDown)
        focus("恢复默认")
        press("恢复默认", Key.DirectionCenter)
        rule.waitUntil(5_000) { calls == 1 }
        rule.onNodeWithTag("playback_reset_confirm").assertIsNotEnabled()
        rule.onNodeWithTag("playback_reset_cancel").assertIsNotEnabled()
        focus("正在恢复…")
        press("正在恢复…", Key.DirectionCenter, 2)
        pressBack()
        rule.onNodeWithTag("playback_reset_dialog").assertIsDisplayed()
        rule.runOnIdle {
            assertThat(calls).isEqualTo(1)
            assertThat(Prefs.playbackSettingsSnapshot()).isEqualTo(original)
            gate.complete(Unit)
        }
        focus("恢复默认")
        rule.onNodeWithTag("playback_reset_error").assertIsDisplayed()
        assertStored(original)
        press("恢复默认", Key.DirectionCenter)
        focus("恢复播放默认设置")
        rule.runOnIdle { assertThat(calls).isEqualTo(2) }
        assertStored(defaults)
    }
}
