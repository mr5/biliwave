package dev.frost819.newbv.app.ui.component.player.menu

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.action.player.DanmakuSettingAction
import dev.frost819.newbv.biliapi.repositories.LivePlayLine
import dev.frost819.newbv.danmaku.config.DanmakuState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.tv.material3.MaterialTheme as TvMaterialTheme

/** 核查直播独立浮层的焦点、逐级返回、真实线路/画质及媒体键转发。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class LiveMenuControllerTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setContent(
        selectedMenu: LivePlayerMenuNavItem? = null,
        empty: Boolean = false,
        onAction: (String) -> Unit = {},
        selectedMenuProvider: (() -> LivePlayerMenuNavItem?)? = null,
    ) {
        composeRule.setContent {
            var state by remember { mutableStateOf(DanmakuState()) }
            var shown by remember { mutableStateOf(true) }
            TvMaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    LiveMenuController(
                        show = shown,
                        availableQualities = if (empty) emptyList() else listOf(10000 to "原画", 400 to "蓝光"),
                        currentQuality = 400,
                        onQualityChange = { onAction("quality:$it") },
                        availableLines =
                            listOf(
                                LivePlayLine(1, "https://example.test/1"),
                                LivePlayLine(2, "https://example.test/2"),
                            ),
                        currentLine = 2,
                        onLineChange = { onAction("line:$it") },
                        danmakuState = state,
                        onDanmakuSettingChange = {
                            if (it is DanmakuSettingAction.SetEnabled) state = state.copy(enabled = it.enabled)
                            if (it is DanmakuSettingAction.SetEnabledTypes) state = state.copy(enabledTypes = it.types)
                            onAction("danmaku:$it")
                        },
                        selectedMenu = selectedMenuProvider?.invoke() ?: selectedMenu,
                        title = "真实直播标题",
                        areaName = "真实分区",
                        onlineCount = "3.5万",
                        onPlayPause = { onAction("play") },
                        onRefresh = { onAction("refresh") },
                        onDismiss = {
                            shown = false
                            onAction("dismiss")
                        },
                        onPlaybackKeyEvent = {
                            if (it.type == KeyEventType.KeyDown) onAction("media")
                            true
                        },
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun activePopupBounds(label: String): Rect {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation

        fun containsLabel(node: AccessibilityNodeInfo): Boolean {
            if (node.text?.contains(label) == true) return true
            return (0 until node.childCount).any { index ->
                node.getChild(index)?.let { containsLabel(it) } == true
            }
        }
        var bounds: Rect? = null
        composeRule.waitUntil(5_000) {
            val root = automation.rootInActiveWindow
            if (root != null && containsLabel(root)) {
                bounds = Rect().also { root.getBoundsInScreen(it) }
            }
            bounds != null
        }
        return requireNotNull(bounds)
    }

    @Test
    fun unfocusedOptionsKeepTransparentCapsulesInsteadOfIndividualFilledBackgrounds() {
        setContent(selectedMenu = LivePlayerMenuNavItem.Picture)
        composeRule.onNodeWithText("蓝光").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        val row =
            composeRule
                .onNodeWithText("原画")
                .assertIsNotFocused()
                .fetchSemanticsNode()
                .boundsInRoot
        val panel = composeRule.onNodeWithTag("live_settings_popup")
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
    fun directDanmakuUsesTheLiveQualityPanelScreenAnchor() {
        val selected = mutableStateOf(LivePlayerMenuNavItem.Picture)
        setContent(selectedMenuProvider = { selected.value })
        val quality = activePopupBounds("蓝光")
        assertThat(quality.width()).isEqualTo(with(composeRule.density) { 220.dp.roundToPx() })
        composeRule.runOnIdle { selected.value = LivePlayerMenuNavItem.Danmaku }
        composeRule.onNodeWithTag("player_settings_popup").assertIsDisplayed()
        val danmaku = activePopupBounds("启用弹幕")
        assertThat(danmaku.right).isEqualTo(quality.right)
        assertThat(danmaku.bottom).isEqualTo(quality.bottom)
        assertThat(danmaku.width()).isEqualTo(quality.width())
    }

    @Test
    fun openingDanmakuFromAllSettingsKeepsTheLiveScreenAnchor() {
        setContent()
        val all = activePopupBounds("播放/暂停")
        composeRule.onNodeWithText("弹幕设置").performClick()
        composeRule.onNodeWithTag("player_settings_popup").assertIsDisplayed()
        val danmaku = activePopupBounds("启用弹幕")
        assertThat(danmaku.right).isEqualTo(all.right)
        assertThat(danmaku.bottom).isEqualTo(all.bottom)
    }

    private fun awaitFocus(label: String) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(label).fetchSemanticsNodes().any {
                SemanticsProperties.Focused in it.config && it.config[SemanticsProperties.Focused]
            }
        }
    }

    @Test
    fun quality_keeps_selected_focus_and_returns_to_same_category() {
        val actions = mutableListOf<String>()
        setContent(onAction = { actions += it })
        awaitFocus("清晰度")
        composeRule.onNodeWithText("清晰度").performKeyInput { pressKey(Key.DirectionRight) }
        awaitFocus("蓝光")
        composeRule
            .onNodeWithText("蓝光")
            .assertIsFocused()
            .assertIsSelected()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        assertThat(actions).contains("quality:400")
        composeRule.onNodeWithText("蓝光").performKeyInput { pressKey(Key.DirectionLeft) }
        awaitFocus("清晰度")
        composeRule.onNodeWithText("直播设置").assertIsDisplayed()
    }

    @Test
    fun direct_line_entry_forwards_media_and_dismisses_without_losing_callback() {
        val actions = mutableListOf<String>()
        setContent(selectedMenu = LivePlayerMenuNavItem.Line, onAction = { actions += it })
        awaitFocus("线路 2")
        composeRule.onNodeWithText("线路 2").assertIsSelected().performKeyInput { pressKey(Key.MediaPlayPause) }
        composeRule.onNodeWithText("线路 1").performClick()
        assertThat(actions).containsAtLeast("media", "line:1")
        composeRule.onNodeWithText("线路 2").performKeyInput { pressKey(Key.Back) }
        composeRule.onNodeWithTag("live_settings_popup").assertDoesNotExist()
        assertThat(actions).contains("dismiss")
    }

    @Test
    fun disabled_danmaku_keeps_the_selected_type_filters() {
        val actions = mutableListOf<String>()
        setContent(selectedMenu = LivePlayerMenuNavItem.Danmaku, onAction = { actions += it })
        awaitFocus("启用弹幕")
        composeRule.onNodeWithTag("player_settings_popup").assertIsDisplayed()
        composeRule.onNodeWithText("样式").assertIsDisplayed()
        composeRule.onNodeWithText("启用弹幕").performClick()
        composeRule.onNodeWithText("屏蔽").performClick()
        composeRule.onNodeWithText("顶部弹幕").assertIsSelected()
        composeRule.onNodeWithText("滚动弹幕").assertIsSelected()
        composeRule.onNodeWithText("底部弹幕").assertIsSelected()
        assertThat(actions).hasSize(1)
    }

    @Test
    fun empty_quality_list_offers_a_working_return_action() {
        val actions = mutableListOf<String>()
        setContent(selectedMenu = LivePlayerMenuNavItem.Picture, empty = true, onAction = { actions += it })
        awaitFocus("暂无可用选项 · 返回")
        composeRule.onNodeWithText("暂无可用选项 · 返回").performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithTag("live_settings_popup").assertDoesNotExist()
        assertThat(actions).containsExactly("dismiss")
    }

    @Test
    fun introduction_keeps_real_metadata_and_extra_controls_in_settings() {
        val actions = mutableListOf<String>()
        setContent(selectedMenu = LivePlayerMenuNavItem.Information, onAction = { actions += it })
        composeRule.onNodeWithText("真实直播标题").assertIsDisplayed()
        composeRule.onNodeWithText("真实分区").assertIsDisplayed()
        composeRule.onNodeWithText("人气 3.5万").assertIsDisplayed()
        composeRule.onNodeWithText("直播设置").performClick()
        composeRule.onNodeWithText("播放/暂停").performClick()
        assertThat(actions).containsAtLeast("play", "dismiss")
    }

    @Test
    fun shared_danmaku_uses_existing_video_popup_and_real_speed_action() {
        val actions = mutableListOf<String>()
        setContent(onAction = { actions += it })
        composeRule.onNodeWithText("高级弹幕").assertDoesNotExist()
        composeRule.onNodeWithText("弹幕设置").performClick()
        composeRule.onNodeWithTag("player_settings_popup").assertIsDisplayed()
        composeRule.onNodeWithText("大小精调").assertIsDisplayed()
        composeRule.onNodeWithText("弹幕滚动速度").performClick()
        composeRule.onNodeWithTag("value_editor").performKeyInput { pressKey(Key.DirectionRight) }
        assertThat(actions.any { "SetSpeedFactor" in it }).isTrue()
        composeRule.onNodeWithTag("value_editor").performKeyInput { pressKey(Key.Menu) }
        composeRule.onNodeWithText("大小精调").assertIsDisplayed()
        composeRule.onNodeWithText("播放速度").assertDoesNotExist()
    }

    @Test
    fun live_refresh_remains_available_from_full_settings() {
        val actions = mutableListOf<String>()
        setContent(onAction = { actions += it })
        composeRule.onNodeWithText("刷新").performClick()
        assertThat(actions).containsAtLeast("refresh", "dismiss")
    }
}
