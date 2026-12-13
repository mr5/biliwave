package dev.frost819.newbv.app.ui.component.player.menu

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.testutil.IsolatedPrefsFixture
import dev.frost819.newbv.app.ui.state.player.PlayerUiState
import dev.frost819.newbv.app.ui.state.player.SubtitleState
import dev.frost819.newbv.app.viewmodel.player.VideoPlayerMenuNavItem
import dev.frost819.newbv.app.viewmodel.player.VideoPlayerPictureMenuItem
import dev.frost819.newbv.biliapi.entity.video.Subtitle
import dev.frost819.newbv.biliapi.entity.video.SubtitleAiStatus
import dev.frost819.newbv.biliapi.entity.video.SubtitleAiType
import dev.frost819.newbv.biliapi.entity.video.SubtitleType
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.danmaku.config.DanmakuMaskStatus
import dev.frost819.newbv.danmaku.config.DanmakuState
import dev.frost819.newbv.danmaku.entity.DanmakuType
import dev.frost819.newbv.data.datastore.Audio
import dev.frost819.newbv.data.datastore.Prefs
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 真正播放器浮层的尺寸、分类直达、三层返回及基础能力可访问性。 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class MenuControllerPopupTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setMenu(
        state: PlayerUiState = PlayerUiState(),
        section: VideoPlayerMenuNavItem = VideoPlayerMenuNavItem.Danmaku,
        picture: VideoPlayerPictureMenuItem? = null,
        allSettings: Boolean = false,
        debug: Boolean = false,
        onDismiss: () -> Unit = {},
        onBold: (Boolean) -> Unit = {},
        onOverlap: (Boolean) -> Unit = {},
        onEnabled: (Boolean) -> Unit = {},
        onTypes: (List<dev.frost819.newbv.data.datastore.DanmakuType>) -> Unit = {},
        onMaskRetry: () -> Unit = {},
        onSize: (Float) -> Unit = {},
        onOpacity: (Float) -> Unit = {},
        onDanmakuSpeed: (Float) -> Unit = {},
        onArea: (Float) -> Unit = {},
        onRetry: () -> Unit = {},
        onSpeed: (Float) -> Unit = {},
        onPlaybackKey: (KeyEvent) -> Boolean = { false },
        show: () -> Boolean = { true },
        stateProvider: (() -> PlayerUiState)? = null,
        onCompatibleOutput: (Boolean) -> Unit = {},
    ) {
        composeRule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                MenuController(
                    show = show(),
                    uiState = stateProvider?.invoke() ?: state,
                    selectedMenu = section,
                    selectedPicture = picture,
                    showAllSettings = allSettings,
                    showDebug = debug,
                    onDismiss = onDismiss,
                    onAspectRatioChange = {},
                    onAudioChange = {},
                    onPlaySpeedChange = onSpeed,
                    onDanmakuSwitchChange = onTypes,
                    onDanmakuEnabledChange = onEnabled,
                    onDanmakuMaskRetry = onMaskRetry,
                    onDanmakuSizeChange = onSize,
                    onDanmakuOpacityChange = onOpacity,
                    onDanmakuSpeedFactorChange = onDanmakuSpeed,
                    onDanmakuAreaChange = onArea,
                    onDanmakuBoldChange = onBold,
                    onDanmakuAllowOverlapChange = onOverlap,
                    onSubtitleChange = {},
                    onSubtitleSizeChange = {},
                    onSubtitleBackgroundOpacityChange = {},
                    onSubtitleBottomPadding = {},
                    onRetry = onRetry,
                    onPlaybackKeyEvent = onPlaybackKey,
                    onCompatibleVideoOutputChange = onCompatibleOutput,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun unfocusedOptionsKeepTransparentCapsulesInsteadOfIndividualFilledBackgrounds() {
        setMenu()
        composeRule.onNodeWithText("启用弹幕").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        val row =
            composeRule
                .onNodeWithText("样式")
                .assertIsNotFocused()
                .fetchSemanticsNode()
                .boundsInRoot
        val panel = composeRule.onNodeWithTag("player_settings_popup")
        val bounds = panel.fetchSemanticsNode().boundsInRoot
        val pixels = panel.captureToImage().toPixelMap()
        val y = (row.center.y - bounds.top).toInt()
        val outside = pixels[(row.left - bounds.left - 4).toInt(), y]
        val inside = pixels[(row.left - bounds.left + 8).toInt(), y]
        for ((a, b) in listOf(outside.red to inside.red, outside.green to inside.green, outside.blue to inside.blue)) {
            assertThat(kotlin.math.abs(a - b)).isLessThan(0.02f)
        }
    }

    @Test
    fun danmaku_menu_contains_all_global_setting_groups_in_a_bounded_popup() {
        setMenu()
        listOf("启用弹幕", "样式", "屏蔽", "防遮挡", "显示范围", "大小精调", "弹幕滚动速度").forEach {
            composeRule.onNodeWithText(it).assertIsDisplayed()
        }
        val bounds = composeRule.onNodeWithTag("player_settings_popup").fetchSemanticsNode().boundsInRoot
        assertThat(bounds.width).isWithin(1f).of(440f)
        assertThat(bounds.height).isLessThan(720f)
    }

    @Test
    fun normal_danmaku_menu_adjusts_global_area_scale_and_speed_without_entering_other_settings() {
        var state by mutableStateOf(
            PlayerUiState(danmakuState = DanmakuState(area = 0.25f, scale = 1.63f, speedFactor = 1.5f)),
        )
        val areas = mutableListOf<Float>()
        val sizes = mutableListOf<Float>()
        val speeds = mutableListOf<Float>()
        setMenu(
            stateProvider = { state },
            onArea = {
                areas += it
                state = state.copy(danmakuState = state.danmakuState.copy(area = it))
            },
            onSize = {
                sizes += it
                state = state.copy(danmakuState = state.danmakuState.copy(scale = it))
            },
            onDanmakuSpeed = {
                speeds += it
                state =
                    state.copy(danmakuState = state.danmakuState.copy(speedFactor = it))
            },
        )
        val popup = composeRule.onNodeWithTag("player_settings_popup")
        val initialBounds = popup.fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithText("显示范围").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(isFocused() and hasText("25%")).fetchSemanticsNodes().isNotEmpty()
        }
        assertThat(popup.fetchSemanticsNode().boundsInRoot).isEqualTo(initialBounds)
        composeRule.onNodeWithText("大小精调").assertIsDisplayed()
        composeRule.onNodeWithTag("value_editor").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.runOnIdle { assertThat(areas.single()).isWithin(0.0001f).of(0.26f) }
        composeRule.onNodeWithTag("value_editor").performKeyInput { pressKey(Key.Back) }
        composeRule.onNodeWithText("显示范围").assertIsFocused()
        composeRule.onNodeWithText("大小精调").performClick()
        composeRule.onNodeWithTag("value_editor").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.runOnIdle { assertThat(sizes.single()).isWithin(0.0001f).of(1.64f) }
        composeRule.onNodeWithTag("value_editor").performKeyInput { pressKey(Key.Back) }
        composeRule.onNodeWithText("大小精调").assertIsFocused()
        composeRule.onNodeWithText("弹幕滚动速度").performClick()
        composeRule.onNodeWithTag("value_editor").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.runOnIdle { assertThat(speeds.single()).isWithin(0.0001f).of(1.6f) }
    }

    @Test
    fun subtitleOpacityKeepsItsFullLabelAndExitsEditingWhenFocusMoves() {
        setMenu(
            state = PlayerUiState(subtitleState = SubtitleState(opacity = 1f)),
            section = VideoPlayerMenuNavItem.ClosedCaption,
        )
        val label = "不透明度"
        composeRule.onNodeWithText(label).performClick()
        val editor = composeRule.onNodeWithTag("value_editor").assertIsFocused()
        for (text in listOf(label, "100%")) {
            val results = mutableListOf<TextLayoutResult>()
            composeRule
                .onNodeWithText(text, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            assertThat(results.single().hasVisualOverflow).isFalse()
        }
        editor.performKeyInput { pressKey(Key.DirectionDown) }
        editor.assertDoesNotExist()
        composeRule.onNodeWithText("底部间距").assertIsFocused()
    }

    @Test
    fun speed_popup_uses_saved_common_speeds_and_preserves_current_shortcut_speed() {
        val preferences = IsolatedPrefsFixture()
        try {
            Prefs.commonPlaySpeeds = listOf(1.5f)
            var selected = 0f
            setMenu(
                state = PlayerUiState(playSpeed = 0.75f),
                section = VideoPlayerMenuNavItem.PlaySpeed,
                onSpeed = { selected = it },
            )
            composeRule.onNodeWithText("0.75x").assertIsFocused()
            composeRule.onNodeWithText("1.5x").assertIsDisplayed()
            composeRule.onNodeWithText("1.0x").assertIsDisplayed()
            composeRule.onNodeWithText("2.0x").assertDoesNotExist()
            composeRule.onNodeWithText("0.75x").performKeyInput { pressKey(Key.DirectionUp) }
            composeRule.onNodeWithText("1.0x").assertIsFocused()
            composeRule.onNodeWithText("1.0x").performKeyInput { pressKey(Key.DirectionCenter) }
            composeRule.runOnIdle { assertThat(selected).isEqualTo(1f) }
            preferences.assertStored(stringPreferencesKey("common_play_speeds"), "1.0,1.5")
        } finally {
            preferences.close()
        }
    }

    @Test
    fun back_returns_from_font_size_to_style_to_danmaku_then_dismisses() {
        var dismissed = 0
        setMenu(onDismiss = { dismissed++ })
        composeRule.onNodeWithText("样式").performClick()
        composeRule.onNodeWithText("字体大小").performClick()
        listOf("极大", "大", "默认", "小", "极小").forEach {
            composeRule.onNodeWithText(it).assertIsDisplayed()
        }
        composeRule.onNodeWithText("默认").performKeyInput { pressKey(Key.Back) }
        composeRule.onNodeWithText("字体大小").assertIsFocused()
        composeRule.onNodeWithText("字体大小").performKeyInput { pressKey(Key.Back) }
        composeRule.onNodeWithText("样式").assertIsFocused()
        composeRule.onNodeWithText("样式").performKeyInput { pressKey(Key.Back) }
        composeRule.runOnIdle { assertThat(dismissed).isEqualTo(1) }
    }

    @Test
    fun style_toggles_call_the_real_bold_and_overlap_callbacks() {
        var bold = false
        var overlap = false
        setMenu(onBold = { bold = it }, onOverlap = { overlap = it })
        composeRule.onNodeWithText("样式").performClick()
        composeRule.onNodeWithText("粗体").performClick()
        composeRule.onNodeWithText("允许重叠").performClick()
        composeRule.runOnIdle {
            assertThat(bold).isTrue()
            assertThat(overlap).isTrue()
        }
    }

    @Test
    fun complete_settings_keep_one_full_danmaku_entry_and_picture_entries() {
        setMenu(allSettings = true)
        listOf("播放速度", "画质", "弹幕", "字幕").forEach {
            composeRule.onNodeWithText(it).assertIsDisplayed()
        }
        composeRule.onNodeWithText("高级弹幕").assertDoesNotExist()
        composeRule.onNodeWithText("弹幕").performClick()
        listOf("样式", "屏蔽", "防遮挡", "显示范围", "大小精调", "弹幕滚动速度").forEach {
            composeRule.onNodeWithText(it).assertIsDisplayed()
        }
        composeRule.onNodeWithText("大小精调").performKeyInput { pressKey(Key.Back) }
        composeRule.onNodeWithText("画质").performClick()
        listOf("分辨率", "编码", "宽高比", "音轨").forEach {
            composeRule.onNodeWithText(it).assertIsDisplayed()
        }
    }

    @Test
    fun audio_entry_displays_real_available_audio_without_inventing_languages() {
        setMenu(
            state = PlayerUiState(availableAudio = listOf(Audio.A192K, Audio.AHiRes)),
            picture = VideoPlayerPictureMenuItem.Audio,
        )
        composeRule.onNodeWithText("192K").assertIsDisplayed()
        composeRule.onNodeWithText("Hi-Res").assertIsDisplayed()
        composeRule.onNodeWithText("简体中文").assertDoesNotExist()
    }

    @Test
    fun empty_quality_list_explains_unavailability_and_can_close() {
        var dismissed = false
        setMenu(picture = VideoPlayerPictureMenuItem.Resolution, onDismiss = { dismissed = true })
        composeRule.onNodeWithText("暂无可用选项 · 返回").performClick()
        composeRule.runOnIdle { assertThat(dismissed).isTrue() }
    }

    @Test
    fun subtitle_list_scrolls_before_focusing_a_selected_track_beyond_the_first_screen() {
        val tracks =
            (1L..17L).map {
                Subtitle(
                    it,
                    "lang$it",
                    "语言$it",
                    "https://example.com/$it",
                    SubtitleType.CC,
                    SubtitleAiType.Normal,
                    SubtitleAiStatus.None,
                )
            }
        setMenu(
            state = PlayerUiState(subtitleList = tracks, subtitleId = 17),
            section = VideoPlayerMenuNavItem.ClosedCaption,
        )
        composeRule.onNodeWithText("轨道").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("语言17").assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun debug_retry_uses_the_actual_retry_callback() {
        var retried = false
        setMenu(debug = true, onRetry = { retried = true })
        composeRule.onNodeWithText("Retry").performClick()
        composeRule.runOnIdle { assertThat(retried).isTrue() }
    }

    @Test
    fun media_pause_is_forwarded_while_the_popup_has_focus() {
        var received: Key? = null
        setMenu(onPlaybackKey = {
            if (it.type == KeyEventType.KeyDown) received = it.key
            true
        })
        composeRule.onNodeWithText("启用弹幕").performKeyInput { pressKey(Key.MediaPause) }
        composeRule.runOnIdle { assertThat(received).isEqualTo(Key.MediaPause) }
    }

    @Test
    fun popup_reopening_restores_initial_focus_without_stealing_the_next_directional_move() {
        var visible by mutableStateOf(true)
        setMenu(show = { visible })

        repeat(3) {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodes(isFocused() and hasText("启用弹幕")).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("启用弹幕").performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.onNodeWithText("样式").assertIsFocused()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithText("样式").assertIsFocused()
            if (it < 2) {
                composeRule.runOnIdle { visible = false }
                composeRule.onNodeWithTag("player_settings_popup").assertDoesNotExist()
                composeRule.runOnIdle { visible = true }
            }
        }
    }

    @Test
    fun masterSwitchUsesIndependentCallbackWithoutReplacingRetainedTypeSelection() {
        var enabled: Boolean? = null
        var typeCalls = 0
        setMenu(
            state = PlayerUiState(danmakuState = DanmakuState(enabled = false, enabledTypes = listOf(DanmakuType.Top))),
            onEnabled = { enabled = it },
            onTypes = { typeCalls++ },
        )
        composeRule.onNodeWithText("启用弹幕").assertIsFocused()
        composeRule.onNodeWithText("启用弹幕").performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle {
            assertThat(enabled).isTrue()
            assertThat(typeCalls).isEqualTo(0)
        }
    }

    @Test
    fun failedServerMaskHasAnActualRetryActionAndKeepsTheCurrentEnableChoice() {
        var retries = 0
        setMenu(
            state =
                PlayerUiState(
                    danmakuState = DanmakuState(maskEnabled = true, maskStatus = DanmakuMaskStatus.Error),
                ),
            onMaskRetry = { retries++ },
        )
        composeRule.onNodeWithText("防遮挡").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasText("开启") and isFocused()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("开启").assertIsFocused()
        composeRule.onNodeWithText("蒙版获取失败").assertIsDisplayed()
        composeRule.onNodeWithText("开启").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("重试获取蒙版").assertIsFocused()
        composeRule.onNodeWithText("重试获取蒙版").performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(retries).isEqualTo(1) }
    }

    @Test
    fun compatible_output_is_optional_and_uses_current_state_for_both_toggle_directions() {
        var state by mutableStateOf(PlayerUiState())
        val selections = mutableListOf<Boolean>()
        setMenu(
            section = VideoPlayerMenuNavItem.Picture,
            stateProvider = { state },
            onCompatibleOutput = {
                selections += it
                state = state.copy(compatibleVideoOutput = it)
            },
        )
        composeRule.onNodeWithText("兼容画面输出").assertIsNotSelected().performClick()
        composeRule.onNodeWithText("兼容画面输出").assertIsSelected()
        composeRule.onNodeWithText("部分电视竖屏4K变形时使用").assertIsDisplayed()
        composeRule.onNodeWithText("兼容画面输出").performClick().assertIsNotSelected()
        assertThat(selections).containsExactly(true, false).inOrder()
    }
}
