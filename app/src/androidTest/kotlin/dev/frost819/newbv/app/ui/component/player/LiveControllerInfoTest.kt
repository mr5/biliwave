package dev.frost819.newbv.app.ui.component.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.action.player.DanmakuSettingAction
import dev.frost819.newbv.app.ui.component.player.menu.LivePlayerMenuNavItem
import dev.frost819.newbv.danmaku.config.DanmakuState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.tv.material3.MaterialTheme as TvMaterialTheme

/** 核查真实样本的三圆入口、标题上方元数据、简介及遥控焦点链路。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class LiveControllerInfoTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setContent(
        areaName: String = "王者荣耀",
        directMenu: Boolean = true,
        onAction: (String) -> Unit = {},
    ) {
        composeRule.setContent {
            TvMaterialTheme {
                Box(Modifier.fillMaxSize().testTag("live_controller_host")) {
                    LiveControllerInfo(
                        show = true,
                        title = "测试直播标题",
                        areaName = areaName,
                        danmakuEnabled = true,
                        onShowSettings = { onAction("settings") },
                        onShowPlayerMenu = if (directMenu) ({ onAction("menu:$it") }) else null,
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.waitForIdle()
    }

    @Test
    fun displays_metadata_above_bottom_title_without_fake_seek() {
        setContent()
        val title = composeRule.onNodeWithText("测试直播标题").fetchSemanticsNode().boundsInRoot
        val area = composeRule.onNodeWithText("王者荣耀").fetchSemanticsNode().boundsInRoot
        val host = composeRule.onNodeWithTag("live_controller_host").fetchSemanticsNode().boundsInRoot
        assertThat(title.top).isGreaterThan(host.height / 2f)
        assertThat(area.bottom).isLessThan(title.top)
        composeRule.onNodeWithText("LIVE").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("播放进度").assertDoesNotExist()
    }

    @Test
    fun hides_missing_area_without_inventing_anchor_metadata() {
        setContent(areaName = "")
        composeRule.onNodeWithText("王者荣耀").assertDoesNotExist()
        composeRule.onNodeWithText("LIVE").assertIsDisplayed()
    }

    @Test
    fun remote_routes_from_introduction_to_three_circles_and_back() {
        val actions = mutableListOf<String>()
        setContent(onAction = { actions += it })
        composeRule
            .onNodeWithContentDescription("直播简介")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule
            .onNodeWithContentDescription("画质设置")
            .assertIsFocused()
            .assertWidthIsEqualTo(32.dp)
            .assertHeightIsEqualTo(32.dp)
            .performKeyInput {
                pressKey(Key.DirectionCenter)
                pressKey(Key.DirectionRight)
            }
        composeRule
            .onNodeWithContentDescription("线路设置")
            .assertIsFocused()
            .performKeyInput {
                pressKey(Key.DirectionCenter)
                pressKey(Key.DirectionDown)
            }
        composeRule.onNodeWithContentDescription("直播简介").assertIsFocused()
        assertThat(
            actions,
        ).containsExactly("menu:${LivePlayerMenuNavItem.Picture}", "menu:${LivePlayerMenuNavItem.Line}").inOrder()
        composeRule.onNodeWithContentDescription("播放/暂停").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("刷新").assertDoesNotExist()
    }

    @Test
    fun third_circle_opens_danmaku_settings_without_toggling_the_current_state() {
        val actions = mutableListOf<String>()
        setContent(onAction = { actions += it })
        composeRule
            .onNodeWithContentDescription("弹幕设置")
            .performClick()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "已开启"))
        assertThat(actions).containsExactly("menu:${LivePlayerMenuNavItem.Danmaku}")
    }

    @Test
    fun introduction_opens_the_room_information_category() {
        val actions = mutableListOf<String>()
        setContent(onAction = { actions += it })
        composeRule.onNodeWithText("简介").performClick()
        assertThat(actions).containsExactly("menu:${LivePlayerMenuNavItem.Information}")
    }

    @Test
    fun direct_categories_fall_back_to_existing_settings_callback() {
        val actions = mutableListOf<String>()
        setContent(directMenu = false, onAction = { actions += it })
        composeRule.onNodeWithContentDescription("画质设置").performClick()
        composeRule.onNodeWithContentDescription("线路设置").performClick()
        composeRule.onNodeWithContentDescription("弹幕设置").performClick()
        composeRule.onNodeWithText("简介").performClick()
        assertThat(actions).containsExactly("settings", "settings", "settings", "settings")
    }

    @Test
    fun live_root_remote_entry_opens_shared_panel_and_uses_its_master_switch() {
        val actions = mutableListOf<DanmakuSettingAction>()
        var quickToggles = 0
        composeRule.setContent {
            var danmaku by remember { mutableStateOf(DanmakuState()) }
            LivePlayerController(
                modifier = Modifier.fillMaxSize(),
                isPlaying = true,
                isBuffering = false,
                isError = false,
                errorMessage = null,
                title = "直播弹幕集成",
                areaName = "游戏",
                onlineCount = "100",
                clock = 12 to 30,
                danmakuEnabled = danmaku.enabled,
                danmakuState = danmaku,
                availableQualities = emptyList(),
                currentQuality = 0,
                availableLines = emptyList(),
                currentLine = 0,
                onBack = {},
                onPlayPause = {},
                onRefresh = {},
                onToggleDanmaku = { quickToggles++ },
                onQualityChange = {},
                onLineChange = {},
                onDanmakuSettingChange = {
                    actions += it
                    if (it is DanmakuSettingAction.SetEnabled) danmaku = danmaku.copy(enabled = it.enabled)
                },
                debugInfo = "",
            ) {}
        }
        composeRule.mainClock.advanceTimeBy(100)
        composeRule
            .onNodeWithContentDescription("直播简介")
            .assertIsFocused()
            .performKeyInput {
                pressKey(Key.DirectionUp)
                pressKey(Key.DirectionRight)
                pressKey(Key.DirectionRight)
            }
        composeRule
            .onNodeWithContentDescription("弹幕设置")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("player_settings_popup").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("player_settings_popup").assertIsDisplayed()
        composeRule.onNodeWithText("启用弹幕").performClick().assertIsNotSelected()
        assertThat(actions).containsExactly(DanmakuSettingAction.SetEnabled(false))
        assertThat(quickToggles).isEqualTo(0)
    }
}
